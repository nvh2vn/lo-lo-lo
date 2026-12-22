package musicbox;

import java.time.Duration;
import java.time.LocalDateTime;

/** Tiền giờ hát: tính theo phút (lẻ giây thì tròn lên một phút), tối thiểu 30 phút, tiền tròn lên 1.000đ, rồi trừ ưu đãi hạng. */
public final class Fee {
    public static final int MIN_MINUTES = 30;
    public final long minutes, gross, discount, total;

    public Fee(long ratePerHour, LocalDateTime in, LocalDateTime out, Tier tier) {
        if (out.isBefore(in)) throw new IllegalArgumentException("Giờ ra không được trước giờ vào.");
        long used = (Duration.between(in, out).getSeconds() + 59) / 60;
        minutes = Math.max(MIN_MINUTES, used);
        gross = up1000((ratePerHour * minutes + 59) / 60);
        total = up1000((gross * (100 - tier.discountPercent) + 99) / 100);
        discount = gross - total;
    }

    private static long up1000(long v) { return (v + 999) / 1000 * 1000; }
}
