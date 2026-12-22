package musicbox;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;

/** Hồ sơ thành viên, đúng bố cục của applet: 69 byte, mã thẻ để riêng (xem smart_card.java). */
public final class Profile {
    public static final int ID_LEN = 15, MAX_NAME = 48, MAX_PHONE = 15;
    public static final int NAME_LEN_OFF = 0, NAME_OFF = 1, PHONE_LEN_OFF = 49, PHONE_OFF = 50, DATE_OFF = 65, SIZE = 69;

    public final String memberId, name, phone;
    public final LocalDate registered;

    public Profile(String memberId, String name, String phone, LocalDate registered) {
        this.memberId = memberId; this.name = name; this.phone = phone; this.registered = registered;
    }

    /** Đơn vị cấp thẻ: 2 chữ hoa + 2 số. Cơ sở khác chạy với -Dmusicbox.unit=HN02. */
    public static final String UNIT = System.getProperty("musicbox.unit", "HN01");
    /** Số thứ tự lớn nhất trong một ngày của một đơn vị. */
    public static final int MAX_SERIAL = 9999;

    /**
     * Mã thẻ 15 ký tự = đơn vị cấp (HN01) + ngày cấp YYMMDD + thứ tự cấp trong ngày (4 số) + số kiểm tra Luhn.
     * Số kiểm tra giúp bắt lỗi gõ nhầm; applet kiểm lại đúng quy tắc này (checkCardId).
     */
    public static String makeCardId(String unit, LocalDate day, int serial) {
        if (!unit.matches("[A-Z]{2}[0-9]{2}")) throw new IllegalArgumentException("Mã đơn vị phải gồm 2 chữ hoa + 2 số, ví dụ HN01.");
        if (serial < 1 || serial > MAX_SERIAL) throw new IllegalArgumentException("Hết số thứ tự mã thẻ trong ngày (tối đa " + MAX_SERIAL + ").");
        String digits = idPrefix("", day) + String.format("%04d", serial);
        return unit + digits + luhn(digits);
    }

    /** Phần đầu mã thẻ của một đơn vị trong một ngày: HN01261222. */
    public static String idPrefix(String unit, LocalDate day) {
        return unit + String.format("%02d%02d%02d", day.getYear() % 100, day.getMonthValue(), day.getDayOfMonth());
    }

    private static int luhn(String digits) {
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {         // i = 0 là chữ số cuối; số kiểm tra sẽ đứng sau nó
            int d = digits.charAt(digits.length() - 1 - i) - '0';
            if (i % 2 == 0) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
        }
        return (10 - sum % 10) % 10;
    }

    public static boolean isValidCardId(String id) {
        if (id == null || !id.matches("[A-Z]{2}[0-9]{13}") || serialPart(id) == 0) return false;
        int month = Integer.parseInt(id.substring(6, 8)), day = Integer.parseInt(id.substring(8, 10));
        return month >= 1 && month <= 12 && day >= 1 && day <= 31 && luhn(id.substring(4, 14)) == id.charAt(14) - '0';
    }

    private static int serialPart(String id) { return Integer.parseInt(id.substring(10, 14)); }

    /** Số thứ tự trong mã thẻ hợp lệ, hoặc 0 nếu mã không đúng quy tắc. */
    public static int serialOf(String id) { return isValidCardId(id) ? serialPart(id) : 0; }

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
        if (!isValidCardId(memberId)) return "Mã thẻ không đúng quy tắc: đơn vị cấp + ngày cấp + thứ tự + số kiểm tra (ví dụ " + makeCardId("HN01", LocalDate.of(2026, 12, 22), 1) + ").";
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

    /** Khối hồ sơ 69 byte (không gồm mã thẻ). */
    public byte[] toBytes() {
        byte[] b = new byte[SIZE];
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

    /** Phản hồi GET_INFO: mã thẻ (15) + hồ sơ (69). */
    public static Profile fromBytes(byte[] all) {
        if (all.length != ID_LEN + SIZE) throw new IllegalArgumentException("Hồ sơ phải dài " + (ID_LEN + SIZE) + " byte, nhận " + all.length);
        String id = new String(all, 0, ID_LEN, StandardCharsets.US_ASCII);
        byte[] b = Arrays.copyOfRange(all, ID_LEN, all.length);
        String name = new String(Arrays.copyOfRange(b, NAME_OFF, NAME_OFF + (b[NAME_LEN_OFF] & 0xFF)), StandardCharsets.UTF_8);
        String phone = new String(Arrays.copyOfRange(b, PHONE_OFF, PHONE_OFF + (b[PHONE_LEN_OFF] & 0xFF)), StandardCharsets.US_ASCII);
        int year = ((b[DATE_OFF] & 0xFF) << 8) | (b[DATE_OFF + 1] & 0xFF);
        return new Profile(id, name, phone, LocalDate.of(year, b[DATE_OFF + 2], b[DATE_OFF + 3]));
    }
}
