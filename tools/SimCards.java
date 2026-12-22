import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import musicbox.SocketTransport;

/**
 * Bật n thẻ giả lập và cài applet vào từng thẻ (GlobalPlatform SCP02 với khóa thử nghiệm mặc định 40..4F của simulator).
 * Dùng: SimCards <file.cap> <số thẻ> [cổng đầu] [LớpTest tham-số...]. Có lớp test thì chạy test trên các thẻ vừa bật rồi tắt thẻ.
 * Không có lớp test: giữ cửa sổ mở, đóng nó là tắt các thẻ và mất dữ liệu trên thẻ.
 */
public class SimCards {
    static final byte[] KEY = hex("404142434445464748494A4B4C4D4E4F"), PKG = hex("1234567890"), APPLET = hex("123456789000");
    static final String[] ORDER = {"Header", "Directory", "Import", "Applet", "Class", "Method", "StaticField", "Export", "ConstantPool", "RefLocation"};

    public static void main(String[] a) throws Exception {
        String exe = System.getenv().getOrDefault("JCVM_EXE", "C:\\JavaCardKit\\SDK\\Tools\\JCIDE\\simulators\\jcvm_Default.exe");
        int n = Integer.parseInt(a[1]), first = a.length > 2 ? Integer.parseInt(a[2]) : SocketTransport.FIRST_PORT;
        List<Process> ps = Collections.synchronizedList(new ArrayList<>());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { for (Process p : ps) p.destroyForcibly(); }));
        List<Thread> ts = new ArrayList<>(); List<String> bad = Collections.synchronizedList(new ArrayList<>());
        byte[] cap = capBytes(Paths.get(a[0]));
        for (int i = 0; i < n; i++) {
            int port = first + i;
            Thread t = new Thread(() -> {
                try {
                    ps.add(new ProcessBuilder(exe, "-pa", "" + port, "-pcl", "" + (port + 100)).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start());
                    install(port, cap); System.out.println("The gia lap san sang o cong " + port);
                } catch (Exception e) { bad.add("Cong " + port + ": " + e); }
            });
            t.start(); ts.add(t);
        }
        for (Thread t : ts) t.join();
        if (!bad.isEmpty()) { System.out.println(bad); System.exit(1); }
        System.out.println(a.length > 3 ? "READY" : "READY. Dong cua so nay de tat the.");
        if (a.length > 3) {
            int code = 0;
            try { Class.forName(a[3]).getMethod("main", String[].class).invoke(null, (Object) Arrays.copyOfRange(a, 4, a.length)); }
            catch (java.lang.reflect.InvocationTargetException e) { e.getCause().printStackTrace(); code = 1; }
            System.exit(code);
        }
        for (Process p : ps) p.waitFor();
    }

    static void install(int port, byte[] cap) throws Exception {
        SocketTransport t = null;
        for (int i = 0; t == null; i++) try { t = new SocketTransport(port); } catch (IOException e) { if (i > 40) throw e; Thread.sleep(100); }
        try {
            ok(t, "00A4040000");
            byte[] hc = new byte[8]; new java.security.SecureRandom().nextBytes(hc);
            byte[] r = ok(t, cat(hex("8050000008"), hc));
            byte[] seq = Arrays.copyOfRange(r, 12, 14), cc = Arrays.copyOfRange(r, 14, 20);
            byte[] enc = tdes(KEY, cat(hex("0182"), seq, new byte[12])), mac = tdes(KEY, cat(hex("0101"), seq, new byte[12]));
            byte[] host = last(tdes(enc, cat(seq, cc, hc, hex("8000000000000000"))));
            if (!Arrays.equals(Arrays.copyOfRange(r, 20, 28), last(tdes(enc, cat(hc, seq, cc, hex("8000000000000000")))))) throw new IOException("Sai khoa GlobalPlatform");
            byte[] head = cat(hex("8482000010"), host);
            ok(t, cat(head, retail(mac, cat(head, hex("800000")))));
            ok(t, cmd(0xE6, 0x02, 0, cat(lv(PKG), new byte[4])));
            for (int off = 0, k = 0; off < cap.length; k++) {
                int len = Math.min(200, cap.length - off);
                ok(t, cmd(0xE8, off + len == cap.length ? 0x80 : 0, k, Arrays.copyOfRange(cap, off, off + len))); off += len;
            }
            ok(t, cmd(0xE6, 0x0C, 0, cat(lv(PKG), lv(APPLET), lv(APPLET), hex("0100"), hex("02C900"), hex("00"))));
        } finally { t.close(); }
    }

    static byte[] capBytes(Path f) throws IOException {
        Map<String, byte[]> m = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(Files.newInputStream(f))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null;) m.put(e.getName().replaceAll(".*/|\\.cap$", ""), z.readAllBytes());
        }
        byte[] b = new byte[0]; for (String s : ORDER) if (m.containsKey(s)) b = cat(b, m.get(s));
        int n = b.length;
        return cat(new byte[] {(byte) 0xC4, (byte) 0x82, (byte) (n >> 8), (byte) n}, b);
    }
    static byte[] cmd(int ins, int p1, int p2, byte[] d) { return cat(new byte[] {(byte) 0x80, (byte) ins, (byte) p1, (byte) p2, (byte) d.length}, d); }
    static byte[] ok(SocketTransport t, String h) throws IOException { return ok(t, hex(h)); }
    static byte[] ok(SocketTransport t, byte[] c) throws IOException {
        byte[] r = t.transmit(c); int n = r.length;
        if (r[n - 2] != (byte) 0x90 || r[n - 1] != 0) throw new IOException(String.format("Lenh %02X%02X loi %02X%02X", c[0], c[1], r[n - 2], r[n - 1]));
        return Arrays.copyOf(r, n - 2);
    }
    static byte[] lv(byte[] b) { return cat(new byte[] {(byte) b.length}, b); }
    static byte[] last(byte[] b) { return Arrays.copyOfRange(b, b.length - 8, b.length); }
    static byte[] tdes(byte[] k, byte[] d) throws Exception {
        Cipher c = Cipher.getInstance("DESede/CBC/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cat(k, Arrays.copyOf(k, 8)), "DESede"), new IvParameterSpec(new byte[8])); return c.doFinal(d);
    }
    /** MAC kiểu "retail": DES CBC cho các khối đầu, 3DES cho khối cuối. */
    static byte[] retail(byte[] k, byte[] d) throws Exception {
        Cipher c = Cipher.getInstance("DES/CBC/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Arrays.copyOf(k, 8), "DES"), new IvParameterSpec(new byte[8]));
        byte[] x = last(c.doFinal(d, 0, d.length - 8)), y = new byte[8];
        for (int i = 0; i < 8; i++) y[i] = (byte) (x[i] ^ d[d.length - 8 + i]);
        return tdes(k, y);
    }
    static byte[] cat(byte[]... p) { ByteArrayOutputStream o = new ByteArrayOutputStream(); for (byte[] b : p) o.write(b, 0, b.length); return o.toByteArray(); }
    static byte[] hex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }
}
