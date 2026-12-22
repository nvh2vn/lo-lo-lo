import java.time.LocalDate;
import musicbox.Profile;

/** Kiểm tra quy tắc mã thẻ và SĐT, không cần thẻ. Chạy: scripts/test-profile.bat */
public class ProfileTest {
    static int n = 0;
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("FAIL: " + what); n++; System.out.println("  ok  " + what); }

    public static void main(String[] a) {
        LocalDate day = LocalDate.of(2026, 12, 22);
        String id = Profile.makeCardId("HN01", day, 18);
        check(id.length() == 15 && id.startsWith("HN012612220018") && Profile.isValidCardId(id), "mã thẻ = đơn vị + ngày cấp + thứ tự + số kiểm tra (" + id + ")");
        boolean allValid = true;
        for (int i = 1; i <= Profile.MAX_SERIAL; i++) { String x = Profile.makeCardId("SG02", day, i); allValid &= Profile.isValidCardId(x) && Profile.serialOf(x) == i; }
        check(allValid, "9999 mã sinh ra đều qua kiểm tra Luhn");
        boolean full = false; try { Profile.makeCardId("HN01", day, 10_000); } catch (IllegalArgumentException e) { full = true; }
        check(full, "hết 9999 số trong ngày thì báo lỗi");
        check(!Profile.isValidCardId("MB000018") && !Profile.isValidCardId(id.toLowerCase()) && !Profile.isValidCardId(id.substring(1)) && !Profile.isValidCardId(null), "mã sai quy tắc bị từ chối");
        boolean typo = true; // đổi 1 chữ số bất kỳ (trừ mã đơn vị) phải bị bắt
        for (int i = 4; i < 15; i++) for (char c = '0'; c <= '9'; c++) if (c != id.charAt(i)) {
            char[] x = id.toCharArray(); x[i] = c; typo &= !Profile.isValidCardId(new String(x));
        }
        check(typo, "gõ nhầm 1 chữ số luôn bị bắt");
        check("0912345678".equals(Profile.normalizePhone("0912345678")), "SĐT 0912345678 hợp lệ");
        check("0912345678".equals(Profile.normalizePhone("+84 912.345-678")) && "0912345678".equals(Profile.normalizePhone("84912345678")), "+84 và 84 được chuẩn hóa về 0");
        for (String bad : new String[] {"+", "+++", "5", "1234567890123", "0212345678", "0112345678", "091234567", "09123456789", "09a2345678", "", "  "})
            check(Profile.normalizePhone(bad) == null, "SĐT sai bị từ chối: '" + bad + "'");
        check(Profile.validate(id, "Nguyễn Văn A", "0912345678") == null, "hồ sơ đúng qua validate");
        check(Profile.validate(id, "Nguyễn Văn A", "+++") != null && Profile.validate(id.substring(0, 14) + (id.charAt(14) == '0' ? 1 : 0), "A", "0912345678") != null, "validate bắt SĐT sai và mã sai");
        System.out.println(n + " kiểm tra đạt");
    }
}
