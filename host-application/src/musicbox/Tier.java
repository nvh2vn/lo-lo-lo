package musicbox;

/** Hạng thành viên tính từ điểm trên thẻ. 10.000đ thanh toán = 1 điểm (thẻ tự cộng); nạp tiền không được điểm. */
public enum Tier {
    MEMBER("Thành viên", 0, 0), SILVER("Bạc", 100, 5), GOLD("Vàng", 500, 10), PLATINUM("Bạch kim", 1000, 15);

    public final String label;
    public final int minPoints, discountPercent;
    Tier(String l, int p, int d) { label = l; minPoints = p; discountPercent = d; }

    public static Tier of(int points) {
        Tier t = MEMBER;
        for (Tier x : values()) if (points >= x.minPoints) t = x;
        return t;
    }

    /** Phòng VIP chỉ dành cho hạng Vàng trở lên. */
    public boolean vipAllowed() { return this.ordinal() >= GOLD.ordinal(); }
}
