package musicbox;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Nối thẳng tới simulator thẻ (jcvm_Default.exe) qua cổng TCP, không cần mở JCIDE hay đầu đọc ảo.
 * Mỗi simulator chạy một cổng = một thẻ, nên cắm được nhiều thẻ cùng lúc.
 * Khung tin: [loại][độ dài 2 byte][dữ liệu][XOR]; loại F0 = cấp nguồn, 80 = byte T=0.
 */
public final class SocketTransport implements CardTransport {
    public static final String PREFIX = "Thẻ giả lập, cổng ";
    public static final int FIRST_PORT = 9101, MAX_CARDS = 8;
    private static final int POWER_UP = 0xF0, DATA = 0x80;

    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;
    private byte[] pending = new byte[0];
    private int pos;

    public SocketTransport(int port) throws IOException {
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 2000);
            socket.setSoTimeout(120_000);   // sinh khóa RSA trên thẻ có thể lâu
            socket.setTcpNoDelay(true);
            in = new DataInputStream(socket.getInputStream()); out = socket.getOutputStream();
            frame(POWER_UP, new byte[0], 0, 0);
            skipAtr();
        } catch (IOException e) { socket.close(); throw new IOException("Không nối được thẻ giả lập ở cổng " + port + ". Hãy chạy scripts\\sim.bat trước.", e); }
    }

    /** Các cổng đang có simulator (chỉ dò dải cổng của scripts\sim.bat). */
    public static List<String> available() {
        List<String> r = new ArrayList<>();
        for (int i = 0; i < MAX_CARDS; i++) if (listening(FIRST_PORT + i)) r.add(PREFIX + (FIRST_PORT + i));
        return r;
    }

    /** Thử chiếm cổng: chiếm được nghĩa là chưa có simulator (không nối vào thẻ nên không làm phiền phiên đang mở). */
    static boolean listening(int port) {
        try (java.net.ServerSocket s = new java.net.ServerSocket()) {
            s.setReuseAddress(false); s.bind(new InetSocketAddress("0.0.0.0", port)); return false;
        } catch (IOException e) { return true; }
    }

    @Override public synchronized byte[] transmit(byte[] c) throws IOException {
        byte[] data = c.length > 5 ? Arrays.copyOfRange(c, 5, 5 + (c[4] & 0xFF)) : new byte[0];
        byte[] h = {c[0], c[1], c[2], c[3], c.length > 4 ? c[4] : 0};
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        int sw = exchange(h, data, body);
        if ((sw >> 8) == 0x6C) { h[4] = (byte) sw; body.reset(); sw = exchange(h, data, body); }
        while ((sw >> 8) == 0x61) sw = exchange(new byte[] {(byte) (c[0] & 0x80), (byte) 0xC0, 0, 0, (byte) sw}, new byte[0], body);
        body.write(sw >> 8); body.write(sw);
        return body.toByteArray();
    }

    /** Một lượt T=0: gửi tiêu đề 5 byte, thẻ trả byte thủ tục (INS) rồi mới gửi/nhận dữ liệu, cuối cùng là SW1 SW2. */
    private int exchange(byte[] h, byte[] data, ByteArrayOutputStream body) throws IOException {
        frame(DATA, h, 0, 5);
        int sent = 0, want = data.length > 0 ? 0 : (h[4] == 0 ? 256 : h[4] & 0xFF), ins = h[1] & 0xFF;
        while (true) {
            int b = next();
            if (b == 0x60) continue;                       // thẻ xin thêm thời gian
            if (b == ins || b == (ins ^ 0xFF)) {
                boolean all = b == ins;
                if (data.length > 0) { int n = all ? data.length - sent : 1; frame(DATA, data, sent, n); sent += n; }
                else { int n = all ? want : 1; for (int i = 0; i < n; i++) body.write(next()); want -= n; }
            } else if ((b & 0xF0) == 0x60 || (b & 0xF0) == 0x90) return b << 8 | next();
            else throw new IOException(String.format("Thẻ giả lập trả byte thủ tục lạ: %02X", b));
        }
    }

    /** Đọc bỏ ATR (ISO 7816-3): TS, T0, các byte TA..TD theo cờ, byte lịch sử, TCK nếu có giao thức khác T=0. */
    private void skipAtr() throws IOException {
        next();
        int t = next(), history = t & 0x0F; boolean tck = false;
        for (int flags = t >> 4; flags != 0;) {
            for (int i = 0; i < 3; i++) if ((flags >> i & 1) == 1) next();
            if ((flags & 8) == 0) break;
            int td = next(); tck |= (td & 0x0F) != 0; flags = td >> 4;
        }
        for (int i = 0; i < history + (tck ? 1 : 0); i++) next();
    }

    private int next() throws IOException {
        while (pos >= pending.length) receive();
        return pending[pos++] & 0xFF;
    }

    private void frame(int type, byte[] b, int off, int len) throws IOException {
        byte[] f = new byte[len + 4];
        f[0] = (byte) type; f[1] = (byte) (len >> 8); f[2] = (byte) len;
        System.arraycopy(b, off, f, 3, len);
        for (int i = 0; i < len + 3; i++) f[len + 3] ^= f[i];
        out.write(f); out.flush();
    }

    private void receive() throws IOException {
        in.readUnsignedByte();
        byte[] b = new byte[in.readUnsignedShort()];
        in.readFully(b); in.readUnsignedByte();
        pending = b; pos = 0;
    }

    /** Chỉ đóng kết nối: lần nối sau cấp nguồn lại (reset). Không gửi E0 vì simulator sẽ thoát và mất dữ liệu thẻ. */
    @Override public void close() {
        try { socket.close(); } catch (IOException ignored) { }
    }
}
