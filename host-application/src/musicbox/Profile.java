package musicbox;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;

/** Hồ sơ thành viên, đúng bố cục 77 byte của applet (xem smart_card.java). */
public final class Profile {
    public static final int ID_LEN = 8, MAX_NAME = 48, MAX_PHONE = 15;
    public static final int NAME_LEN_OFF = 8, NAME_OFF = 9, PHONE_LEN_OFF = 57, PHONE_OFF = 58, DATE_OFF = 73, SIZE = 77;

    public final String memberId, name, phone;
    public final LocalDate registered;

    public Profile(String memberId, String name, String phone, LocalDate registered) {
        this.memberId = memberId; this.name = name; this.phone = phone; this.registered = registered;
    }

    /** Kiểm tra dữ liệu trước khi gửi xuống thẻ; trả thông báo lỗi tiếng Việt hoặc null nếu hợp lệ. */
    public static String validate(String memberId, String name, String phone) {
        if (!memberId.matches("[A-Za-z0-9]{" + ID_LEN + "}")) return "Mã thẻ phải gồm đúng 8 chữ/số.";
        if (name.trim().isEmpty()) return "Họ tên không được để trống.";
        if (name.getBytes(StandardCharsets.UTF_8).length > MAX_NAME) return "Họ tên quá dài (tối đa 48 byte UTF-8, khoảng 25 ký tự có dấu).";
        if (!phone.matches("[0-9+]{1," + MAX_PHONE + "}")) return "Số điện thoại chỉ gồm chữ số (tối đa 15).";
        return null;
    }

    public byte[] toBytes() {
        byte[] b = new byte[SIZE];
        System.arraycopy(memberId.getBytes(StandardCharsets.US_ASCII), 0, b, 0, ID_LEN);
        System.arraycopy(updateBytes(name, phone), 0, b, NAME_LEN_OFF, DATE_OFF - NAME_LEN_OFF);
        b[DATE_OFF] = (byte) (registered.getYear() >> 8);
        b[DATE_OFF + 1] = (byte) registered.getYear();
        b[DATE_OFF + 2] = (byte) registered.getMonthValue();
        b[DATE_OFF + 3] = (byte) registered.getDayOfMonth();
        return b;
    }

    /** Đoạn dữ liệu của lệnh UPDATE_INFO: độ dài tên + tên(48) + độ dài SĐT + SĐT(15) = 65 byte. */
    public static byte[] updateBytes(String name, String phone) {
        byte[] n = name.getBytes(StandardCharsets.UTF_8), p = phone.getBytes(StandardCharsets.US_ASCII);
        byte[] b = new byte[DATE_OFF - NAME_LEN_OFF];
        b[0] = (byte) n.length;
        System.arraycopy(n, 0, b, 1, n.length);
        b[PHONE_LEN_OFF - NAME_LEN_OFF] = (byte) p.length;
        System.arraycopy(p, 0, b, PHONE_OFF - NAME_LEN_OFF, p.length);
        return b;
    }

    public static Profile fromBytes(byte[] b) {
        if (b.length != SIZE) throw new IllegalArgumentException("Hồ sơ phải dài " + SIZE + " byte, nhận " + b.length);
        String id = new String(b, 0, ID_LEN, StandardCharsets.US_ASCII);
        String name = new String(Arrays.copyOfRange(b, NAME_OFF, NAME_OFF + (b[NAME_LEN_OFF] & 0xFF)), StandardCharsets.UTF_8);
        String phone = new String(Arrays.copyOfRange(b, PHONE_OFF, PHONE_OFF + (b[PHONE_LEN_OFF] & 0xFF)), StandardCharsets.US_ASCII);
        int year = ((b[DATE_OFF] & 0xFF) << 8) | (b[DATE_OFF + 1] & 0xFF);
        return new Profile(id, name, phone, LocalDate.of(year, b[DATE_OFF + 2], b[DATE_OFF + 3]));
    }
}
