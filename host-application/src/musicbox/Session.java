package musicbox;

import java.security.PrivateKey;
import java.util.EnumSet;
import java.util.Set;

/** Người đang đăng nhập và quyền của họ. Quản trị giữ thêm khóa riêng của két (đã mở bằng mật khẩu lúc đăng nhập). */
public final class Session {
    public enum Role {
        ADMIN("Quản trị"), STAFF("Nhân viên");
        public final String label;
        Role(String l) { label = l; }
    }

    public enum Perm {
        ISSUE_CARD("phát hành thẻ"), VERIFY_CARD("kiểm tra thẻ thật (RSA)"), CARD_PROFILE("đọc/sửa hồ sơ trên thẻ"),
        TECH_VIEW("xem dữ liệu mã hóa trên thẻ"), UNLOCK_CARD("mở khóa thẻ"), MANAGE_USERS("quản lý tài khoản"),
        WALLET("nạp tiền và thanh toán"), ROOM_SESSION("mở/đóng phiên hát"), REPORT_LOST("báo mất thẻ"),
        CARD_ADMIN("thu hồi, khôi phục và chuyển số dư thẻ"), MANAGE_ROOMS("quản lý phòng"), REPORTS("xem báo cáo và nhật ký");
        public final String label;
        Perm(String l) { label = l; }
    }

    private static final Set<Perm> STAFF_PERMS = EnumSet.of(Perm.ISSUE_CARD, Perm.VERIFY_CARD, Perm.CARD_PROFILE,
            Perm.WALLET, Perm.ROOM_SESSION, Perm.REPORT_LOST);

    public final String username;
    public final Role role;
    private final PrivateKey vaultKey;   // chỉ quản trị mới có
    private final byte[] masterKey;      // khóa nạp tiền gốc; null với tài khoản tạo từ bản cũ

    public Session(String username, Role role, PrivateKey vaultKey, byte[] masterKey) {
        this.username = username; this.role = role; this.vaultKey = vaultKey; this.masterKey = masterKey;
    }

    public boolean can(Perm p) { return role == Role.ADMIN || STAFF_PERMS.contains(p); }

    /** Kiểm quyền ở tầng nghiệp vụ (không chỉ ẩn nút): ném SecurityException nếu không đủ quyền. */
    public void require(Perm p) {
        if (!can(p)) throw new SecurityException("Tài khoản " + username + " (" + role.label + ") không có quyền " + p.label + ".");
    }

    byte[] masterKey() {
        if (masterKey == null) throw new IllegalStateException("Tài khoản này chưa có khóa nạp tiền. Quản trị hãy đặt lại mật khẩu cho tài khoản ở trang “Tài khoản”.");
        return masterKey;
    }

    /** Khóa nạp tiền của một thẻ (ghi xuống thẻ lúc phát hành, dùng để ký lệnh nạp). */
    public byte[] topupKey(String cardId) { return Vault.topupKey(masterKey(), cardId); }

    /** Khóa riêng của két để mở PUK; chỉ quản trị. */
    public PrivateKey vaultKey() { require(Perm.UNLOCK_CARD); return vaultKey; }
}
