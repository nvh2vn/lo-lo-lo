package musicbox;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** Đăng nhập, tạo tài khoản và khóa tạm khi nhập sai mật khẩu nhiều lần. */
public final class AuthService {
    private static final int MAX_FAILS = 5;
    private static final long LOCK_MS = 30_000;
    public static final int MIN_PASSWORD = 8;

    private final UserStore store;
    private final Map<String, int[]> fails = new HashMap<>();       // username -> [số lần sai]
    private final Map<String, Long> lockedUntil = new HashMap<>();

    public AuthService(UserStore store) { this.store = store; }

    public boolean needsFirstAdmin() throws IOException { return store.count() == 0; }

    /** Nhập lại mật khẩu trước thao tác nhạy cảm (mở khóa thẻ). */
    public boolean confirmPassword(Session s, String password) throws IOException {
        UserStore.User u = store.find(s.username);
        return u != null && u.active && Vault.checkPassword(password, u.salt, u.hash);
    }

    /** Tạo quản trị đầu tiên và két (cặp RSA); chỉ chạy được khi chưa có tài khoản nào. */
    public Session createFirstAdmin(String username, String password) throws IOException {
        if (!needsFirstAdmin()) throw new IllegalStateException("Đã có tài khoản, không tạo quản trị đầu tiên nữa.");
        checkNew(username, password);
        KeyPair vault = Vault.newVaultKeys();
        store.setVaultPublic(Vault.encodePublic(vault.getPublic()));
        byte[] master = Vault.newMasterKey();
        store.setSealedMaster(Vault.seal(vault.getPublic(), Base64.getEncoder().encodeToString(master)));
        store.insert(account(username, password, Session.Role.ADMIN, vault.getPrivate(), master, true));
        return new Session(username, Session.Role.ADMIN, vault.getPrivate(), master);
    }

    /** Quản trị tạo tài khoản mới. Quản trị nhận khóa riêng của két, nhân viên nhận khóa nạp tiền; đều bọc bằng mật khẩu của họ. */
    public void createUser(Session by, String username, String password, Session.Role role) throws IOException {
        by.require(Session.Perm.MANAGE_USERS);
        checkNew(username, password);
        store.insert(account(username, password, role, by.vaultKey(), by.masterKey(), true));
    }

    /** Tự đổi mật khẩu: phải nhập đúng mật khẩu cũ; khóa của tài khoản được bọc lại bằng mật khẩu mới. */
    public void changePassword(Session s, String oldPassword, String newPassword) throws IOException {
        if (!confirmPassword(s, oldPassword)) throw new IllegalArgumentException("Mật khẩu hiện tại không đúng.");
        if (newPassword.equals(oldPassword)) throw new IllegalArgumentException("Mật khẩu mới phải khác mật khẩu hiện tại.");
        checkNew(s.username, newPassword);
        store.updatePassword(account(s.username, newPassword, s.role, s.role == Session.Role.ADMIN ? s.vaultKey() : null, s.masterKey(), true));
    }

    /** Quản trị đặt lại mật khẩu cho tài khoản khác (quên mật khẩu, hoặc tài khoản cũ chưa có khóa nạp tiền). */
    public void resetPassword(Session by, String username, String newPassword) throws IOException {
        by.require(Session.Perm.MANAGE_USERS);
        if (username.equals(by.username)) throw new IllegalStateException("Dùng “Đổi mật khẩu” cho tài khoản của chính mình.");
        UserStore.User u = store.find(username);
        if (u == null) throw new IllegalStateException("Không có tài khoản " + username + ".");
        checkNew(username, newPassword);
        store.updatePassword(account(username, newPassword, u.role, by.vaultKey(), by.masterKey(), u.active));
    }

    public void setActive(Session by, String username, boolean active) throws IOException {
        by.require(Session.Perm.MANAGE_USERS);
        if (!active) {
            if (username.equals(by.username)) throw new IllegalStateException("Không thể tự khóa tài khoản đang đăng nhập.");
            UserStore.User target = store.find(username);
            if (target != null && target.role == Session.Role.ADMIN) {
                int otherAdmins = 0;
                for (UserStore.User u : store.list()) if (u.role == Session.Role.ADMIN && u.active && !u.username.equals(username)) otherAdmins++;
                if (otherAdmins == 0) throw new IllegalStateException("Phải còn ít nhất một quản trị đang hoạt động.");
            }
        }
        store.setActive(username, active);
    }

    /** Trả Session, hoặc ném IllegalArgumentException với thông báo chung (không lộ tài khoản có tồn tại hay không). */
    public Session login(String username, String password) throws IOException {
        synchronized (this) {
            Long until = lockedUntil.get(username);
            if (until != null && until > System.currentTimeMillis())
                throw new IllegalStateException("Nhập sai quá nhiều lần. Thử lại sau " + ((until - System.currentTimeMillis()) / 1000 + 1) + " giây.");
        }
        UserStore.User u = store.find(username);
        boolean ok = u != null && u.active && Vault.checkPassword(password, u.salt, u.hash);
        if (!ok) {
            synchronized (this) {
                int[] f = fails.computeIfAbsent(username, k -> new int[1]);
                if (++f[0] >= MAX_FAILS) { lockedUntil.put(username, System.currentTimeMillis() + LOCK_MS); f[0] = 0; }
            }
            throw new IllegalArgumentException("Sai tên đăng nhập, mật khẩu, hoặc tài khoản đã bị khóa.");
        }
        synchronized (this) { fails.remove(username); lockedUntil.remove(username); }
        try {
            if (u.role == Session.Role.STAFF)
                return new Session(u.username, u.role, null, u.wrappedKey == null ? null : Vault.unwrap(u.wrappedKey, password));
            PrivateKey vaultKey = Vault.unwrapPrivate(u.wrappedKey, password);
            return new Session(u.username, u.role, vaultKey, openMaster(vaultKey));
        } catch (GeneralSecurityException | RuntimeException e) { throw new IllegalStateException("Không mở được khóa của tài khoản này.", e); }
    }

    /** Khóa nạp tiền gốc trong két. Hệ thống cũ chưa có thì quản trị đăng nhập đầu tiên tạo ra. */
    private byte[] openMaster(PrivateKey vaultKey) throws IOException, GeneralSecurityException {
        String sealed = store.sealedMaster();
        if (sealed != null) return Base64.getDecoder().decode(Vault.open(vaultKey, sealed));
        byte[] master = Vault.newMasterKey();
        store.setSealedMaster(Vault.seal(Vault.decodePublic(store.vaultPublic()), Base64.getEncoder().encodeToString(master)));
        return master;
    }

    private static UserStore.User account(String username, String password, Session.Role role, PrivateKey vaultKey, byte[] master, boolean active) {
        String salt = Vault.newSalt();
        String wrapped = role == Session.Role.ADMIN ? Vault.wrapPrivate(vaultKey, password) : Vault.wrap(master, password);
        return new UserStore.User(username, role, salt, Vault.hashPassword(password, salt), wrapped, active);
    }

    private static void checkNew(String username, String password) {
        if (!UserStore.validUsername(username)) throw new IllegalArgumentException("Tên đăng nhập 3–30 ký tự: chữ thường, số, dấu . hoặc _.");
        if (password == null || password.length() < MIN_PASSWORD) throw new IllegalArgumentException("Mật khẩu tối thiểu " + MIN_PASSWORD + " ký tự.");
    }
}
