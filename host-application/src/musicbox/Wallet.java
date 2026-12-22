package musicbox;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Ví trên thẻ và cách mã hóa số tiền, thời gian, bản ghi giao dịch thành byte (đúng bố cục của applet). */
public final class Wallet {
    public static final int TOPUP = 1, PAY = 2, TRANSFER = 3;
    public static final long MIN_TXN = 1_000, MAX_TXN = 5_000_000, MAX_BALANCE = 10_000_000;

    public final long balance;
    /** Số thứ tự giao dịch gần nhất; lệnh kế tiếp phải gửi counter + 1. */
    public final int counter;
    public final int points;

    Wallet(byte[] b) { balance = read(b, 0, 4); counter = (int) read(b, 4, 2); points = (int) read(b, 6, 2); }

    public Tier tier() { return Tier.of(points); }

    /** Một dòng nhật ký 16 byte trên thẻ: số thứ tự(2) | loại(1) | số tiền(4) | số dư sau(4) | thời gian(5). */
    public static final class Entry {
        public final int counter, type;
        public final long amount, balanceAfter;
        public final LocalDateTime at;
        final byte[] raw;
        Entry(byte[] r) {
            raw = r; counter = (int) read(r, 0, 2); type = r[2]; amount = read(r, 3, 4); balanceAfter = read(r, 7, 4);
            at = LocalDateTime.of(2000 + r[11], r[12], r[13], r[14], r[15]);
        }
        public byte[] raw() { return raw.clone(); }
    }

    static List<Entry> entries(byte[] b) {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i + 16 <= b.length; i += 16) out.add(new Entry(Arrays.copyOfRange(b, i, i + 16)));
        return out;
    }

    /** Phần được ký của lệnh nạp: loại(1) | số thứ tự(2) | số tiền(4) | thời gian(5) | điểm(2). */
    static byte[] topupBody(int type, int counter, long amount, LocalDateTime at, int points) {
        return ApduCommands.join(number(type, 1), number(counter, 2), number(amount, 4), time(at), number(points, 2));
    }

    static byte[] time(LocalDateTime t) {
        return new byte[] {(byte) (t.getYear() % 100), (byte) t.getMonthValue(), (byte) t.getDayOfMonth(), (byte) t.getHour(), (byte) t.getMinute()};
    }

    /** Số không âm, big-endian, đúng len byte. */
    static byte[] number(long v, int len) {
        if (v < 0 || v >> (8 * len) != 0) throw new IllegalArgumentException("Số " + v + " không hợp lệ.");
        byte[] b = new byte[len];
        for (int i = len - 1; i >= 0; i--) { b[i] = (byte) v; v >>= 8; }
        return b;
    }

    static long read(byte[] b, int off, int len) {
        long v = 0;
        for (int i = 0; i < len; i++) v = v << 8 | (b[off + i] & 0xFF);
        return v;
    }

    public static String typeName(int type) { return type == TOPUP ? "Nạp tiền" : type == PAY ? "Thanh toán" : "Chuyển từ thẻ cũ"; }

    /** 60000 -> "60.000đ". */
    public static String vnd(long v) { return String.format("%,d", v).replace(',', '.').replace('\u00a0', '.') + "đ"; }
}
