import java.time.LocalDateTime;
import java.util.Arrays;
import musicbox.*;

/** Quy tắc tính tiền, hạng, CSV và kênh mã hóa phía máy; không cần thẻ hay database. Chạy: scripts/test-rule.bat */
public class RuleTest {
    static int n = 0;
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("FAIL: " + what); n++; System.out.println("  ok  " + what); }

    static void fee(int seconds, Tier t, long minutes, long total) {
        LocalDateTime in = LocalDateTime.of(2026, 12, 22, 23, 30);   // qua nửa đêm khi đủ dài
        Fee f = new Fee(60_000, in, in.plusSeconds(seconds), t);
        check(f.minutes == minutes && f.total == total && f.gross - f.discount == f.total, seconds / 60.0 + " phút, hạng " + t.label + " -> " + f.minutes + " phút, " + Wallet.vnd(f.total));
    }

    public static void main(String[] a) {
        fee(0, Tier.MEMBER, 30, 30_000); fee(30 * 60, Tier.MEMBER, 30, 30_000); fee(31 * 60, Tier.MEMBER, 31, 31_000);
        fee(60 * 60, Tier.MEMBER, 60, 60_000); fee(61 * 60, Tier.MEMBER, 61, 61_000); fee(60 * 60 + 1, Tier.MEMBER, 61, 61_000);
        fee(60 * 60, Tier.SILVER, 60, 57_000); fee(60 * 60, Tier.GOLD, 60, 54_000); fee(60 * 60, Tier.PLATINUM, 60, 51_000);
        fee(31 * 60, Tier.SILVER, 31, 30_000);   // 31.000 - 5% = 29.450 -> tròn lên 30.000
        fee(25 * 3600, Tier.MEMBER, 1500, 1_500_000);
        LocalDateTime t = LocalDateTime.of(2026, 12, 22, 20, 0);
        check(new Fee(120_000, t, t.plusMinutes(31), Tier.MEMBER).total == 62_000, "phòng VIP 31 phút: 62.000đ");
        check(new Fee(50_000, t, t.plusMinutes(31), Tier.MEMBER).total == 26_000, "giá lẻ: 25.834đ tròn lên 26.000đ");
        try { new Fee(60_000, t, t.minusMinutes(1), Tier.MEMBER); throw new AssertionError("FAIL: giờ ra trước giờ vào"); } catch (IllegalArgumentException e) { check(true, "giờ ra trước giờ vào bị từ chối"); }
        check(Tier.of(99) == Tier.MEMBER && Tier.of(100) == Tier.SILVER && Tier.of(499) == Tier.SILVER && Tier.of(500) == Tier.GOLD && Tier.of(999) == Tier.GOLD && Tier.of(1000) == Tier.PLATINUM, "hạng đúng ở các mốc 99/100, 499/500, 999/1000");
        check(!Tier.SILVER.vipAllowed() && Tier.GOLD.vipAllowed() && Tier.PLATINUM.vipAllowed(), "phòng VIP từ hạng Vàng");
        check(Wallet.vnd(1_234_567).equals("1.234.567đ") && Wallet.vnd(0).equals("0đ"), "hiển thị số tiền");
        String csv = ShopService.csv(new String[] {"a", "b"}, Arrays.asList(new Object[] {"=1+1", 5}, new Object[] {"x\"y", -3L}));
        check(csv.equals("\ufeffa,b\r\n\"'=1+1\",\"5\"\r\n\"x\"\"y\",\"-3\"\r\n"), "CSV: chặn công thức, thoát dấu nháy");
        System.out.println(n + " kiểm tra đạt");
    }
}
