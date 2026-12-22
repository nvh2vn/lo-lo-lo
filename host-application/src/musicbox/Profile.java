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

    /** Số thứ tự lớn nhất của mã thẻ: 5 chữ số. */
    public static final int MAX_SERIAL = 99999;

    /**
     * Mã thẻ = "MB" + số thứ tự 5 chữ số + 1 chữ số kiểm tra Luhn (tổng 8 ký tự), ví dụ MB000018.
     * Chữ số kiểm tra giúp bắt lỗi gõ nhầm; applet kiểm lại đúng quy tắc này (checkCardId).
     */
    public static String makeCardId(int serial) {
        if (serial < 0 || serial > MAX_SERIAL) throw new IllegalArgumentException("Hết số thứ tự mã thẻ (tối đa " + MAX_SERIAL + ").");
        String body = String.format("%05d", serial);
        int sum = 0;
        for (int i = 0; i < 5; i++) {                       // i = 0 là chữ số cuối của phần thân; chữ số kiểm tra sẽ chiếm vị trí 0
            int d = body.charAt(4 - i) - '0';
            if (i % 2 == 0) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
        }
        return "MB" + body + (10 - sum % 10) % 10;
    }

    public static boolean isValidCardId(String id) {
        return id != null && id.matches("MB[0-9]{6}") && makeCardId(Integer.parseInt(id.substring(2, 7))).equals(id);
    }

    /** Số thứ tự trong mã thẻ hợp lệ, hoặc -1 nếu mã không đúng quy tắc. */
    public static int serialOf(String id) { return isValidCardId(id) ? Integer.parseInt(id.substring(2, 7)) : -1; }

    /**
     * Chuẩn hóa số điện thoại Việt Nam về dạng 10 số bắt đầu bằng 0 (bỏ khoảng trắng . - ( ), đổi +84 / 84 thành 0).
     * Đầu số hợp lệ: 03x 05x 07x 08x 09x. Trả null nếu không hợp lệ.
     */
    public static String normalizePhone(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("[\\s.\\-()]", "");
        if (s.startsWith("+84")) s = "0" + s.substring(3);
        else if (s.startsWith("84") && s.length() == 11) s = "0" + s.substring(2);
        return s.matches("0[35789][0-9]{8}") ? s : null;
    }

    /** Kiểm tra dữ liệu trước khi gửi xuống thẻ; trả thông báo lỗi tiếng Việt hoặc null nếu hợp lệ. */
    public static String validate(String memberId, String name, String phone) {
        if (!isValidCardId(memberId)) return "Mã thẻ phải có dạng MB + 5 chữ số thứ tự + 1 chữ số kiểm tra (ví dụ " + makeCardId(18) + ").";
        return validateInfo(name, phone);
    }

    /** Chỉ kiểm họ tên + SĐT (dùng khi sửa hồ sơ, không có mã thẻ). */
    public static String validateInfo(String name, String phone) {
        if (name.trim().isEmpty()) return "Họ tên không được để trống.";
        if (name.getBytes(StandardCharsets.UTF_8).length > MAX_NAME) return "Họ tên quá dài (tối đa 48 byte UTF-8, khoảng 25 ký tự có dấu).";
        if (normalizePhone(phone) == null) return "Số điện thoại không hợp lệ: cần 10 số, đầu 03/05/07/08/09 (hoặc +84...), ví dụ 0912345678.";
        return null;
    }

    /**
     * Kiểm PIN mới trước khi gửi (applet kiểm lại): trả lý do bị từ chối hoặc null nếu dùng được.
     * Từ chối: không đủ 6 chữ số, trùng PIN mặc định, trùng PIN cũ, 6 số giống nhau, dãy liên tiếp tăng/giảm.
     */
    public static String weakPinReason(String oldPin, String newPin) {
        if (!newPin.matches("[0-9]{6}")) return "PIN phải gồm đúng 6 chữ số.";
        if (newPin.equals(ApduCommands.DEFAULT_PIN)) return "PIN mới không được là PIN mặc định.";
        if (newPin.equals(oldPin)) return "PIN mới phải khác PIN hiện tại.";
        boolean same = true, up = true, down = true;
        for (int i = 1; i < 6; i++) {
            int diff = newPin.charAt(i) - newPin.charAt(i - 1);
            same &= diff == 0; up &= diff == 1; down &= diff == -1;
        }
        if (same || up || down) return "PIN quá dễ đoán (số giống nhau hoặc dãy liên tiếp như 123456, 654321).";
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
