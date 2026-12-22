import musicbox.Profile;

/** Kiểm tra quy tắc mã thẻ và SĐT, không cần thẻ. Chạy: scripts/test-profile.bat */
public class ProfileTest {
    static int n = 0;
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("FAIL: " + what); n++; System.out.println("  ok  " + what); }

    public static void main(String[] a) {
        check(Profile.makeCardId(1).equals("MB000018") && Profile.isValidCardId("MB000018"), "mã thẻ sinh ra hợp lệ (MB000018)");
        boolean allValid = true;
        for (int i = 0; i <= Profile.MAX_SERIAL; i++) allValid &= Profile.isValidCardId(Profile.makeCardId(i));
        check(allValid, "100000 mã sinh ra đều qua kiểm tra Luhn");
        check(!Profile.isValidCardId("MB000001") && !Profile.isValidCardId("ABCD1234") && !Profile.isValidCardId("mb000018") && !Profile.isValidCardId("MB00001"), "mã sai quy tắc bị từ chối");
        boolean typo = true; // đổi 1 chữ số bất kỳ phải bị bắt
        String id = "MB000182";
        for (int i = 2; i < 8; i++) for (char c = '0'; c <= '9'; c++) if (c != id.charAt(i)) {
            char[] x = id.toCharArray(); x[i] = c; typo &= !Profile.isValidCardId(new String(x));
        }
        check(typo, "gõ nhầm 1 chữ số luôn bị bắt");
        check("0912345678".equals(Profile.normalizePhone("0912345678")), "SĐT 0912345678 hợp lệ");
        check("0912345678".equals(Profile.normalizePhone("+84 912.345-678")) && "0912345678".equals(Profile.normalizePhone("84912345678")), "+84 và 84 được chuẩn hóa về 0");
        for (String bad : new String[] {"+", "+++", "5", "1234567890123", "0212345678", "0112345678", "091234567", "09123456789", "09a2345678", "", "  "})
            check(Profile.normalizePhone(bad) == null, "SĐT sai bị từ chối: '" + bad + "'");
        check(Profile.validate("MB000018", "Nguyễn Văn A", "0912345678") == null, "hồ sơ đúng qua validate");
        check(Profile.validate("MB000018", "Nguyễn Văn A", "+++") != null && Profile.validate("MB000019", "A", "0912345678") != null, "validate bắt SĐT sai và mã sai");
        System.out.println(n + " kiểm tra đạt");
    }
}
