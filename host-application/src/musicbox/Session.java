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
        TECH_VIEW("xem dữ liệu mã hóa trên thẻ"), UNLOCK_CARD("mở khóa thẻ"), MANAGE_USERS("quản lý tài khoản");
        public final String label;
        Perm(String l) { label = l; }
    }

    private static final Set<Perm> STAFF_PERMS = EnumSet.of(Perm.ISSUE_CARD, Perm.VERIFY_CARD, Perm.CARD_PROFILE);

    public final String username;
    public final Role role;
    private final PrivateKey vaultKey;   // chỉ quản trị mới có

    public Session(String username, Role role, PrivateKey vaultKey) { this.username = username; this.role = role; this.vaultKey = vaultKey; }

    public boolean can(Perm p) { return role == Role.ADMIN || STAFF_PERMS.contains(p); }

    /** Kiểm quyền ở tầng nghiệp vụ (không chỉ ẩn nút): ném SecurityException nếu không đủ quyền. */
    public void require(Perm p) {
        if (!can(p)) throw new SecurityException("Tài khoản " + username + " (" + role.label + ") không có quyền " + p.label + ".");
    }

    /** Khóa riêng của két để mở PUK; chỉ quản trị. */
    public PrivateKey vaultKey() { require(Perm.UNLOCK_CARD); return vaultKey; }
}
