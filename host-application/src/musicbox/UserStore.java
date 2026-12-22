package musicbox;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;

/**
 * Tài khoản đăng nhập, khóa công khai của két quản trị và PUK đã niêm phong của từng thẻ.
 * Hai nơi lưu cùng giao diện (như TrustStore): database (bảng users, app_settings, card_puk) hoặc một file .properties.
 * Không lưu mật khẩu rõ, không lưu PIN, không lưu PUK rõ.
 */
public final class UserStore {
    public static final class User {
        public final String username, salt, hash, wrappedKey;   // wrappedKey: khóa riêng của két bọc bằng mật khẩu (null với nhân viên)
        public final Session.Role role;
        public final boolean active;
        User(String u, Session.Role r, String s, String h, String w, boolean a) { username = u; role = r; salt = s; hash = h; wrappedKey = w; active = a; }
    }

    private static final String VAULT_KEY = "vault.public";
    private final Path file;
    private final Db db;
    private final Properties props = new Properties();

    public UserStore(Path file) throws IOException {
        this.file = file; this.db = null;
        if (Files.exists(file)) try (InputStream in = Files.newInputStream(file)) { props.load(in); }
    }

    public UserStore(Db db) { this.file = null; this.db = db; }

    /** Tạo bảng nếu chưa có (database cũ chạy từ trước khi có phân quyền vẫn dùng được). */
    public void ensureSchema() throws IOException {
        if (db == null) return;
        try (Connection c = db.open(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS users (username VARCHAR(30) NOT NULL PRIMARY KEY, role VARCHAR(10) NOT NULL,"
                    + " pw_salt VARCHAR(64) NOT NULL, pw_hash VARCHAR(64) NOT NULL, wrapped_key TEXT NULL,"
                    + " active TINYINT(1) NOT NULL DEFAULT 1, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            s.execute("CREATE TABLE IF NOT EXISTS app_settings (k VARCHAR(50) NOT NULL PRIMARY KEY, v TEXT NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            s.execute("CREATE TABLE IF NOT EXISTS card_puk (card_id CHAR(8) NOT NULL PRIMARY KEY, sealed TEXT NOT NULL,"
                    + " created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (SQLException e) { throw Db.io(e); }
    }

    public static boolean validUsername(String u) { return u != null && u.matches("[a-z0-9_.]{3,30}"); }

    // ---------- Tài khoản ----------
    public int count() throws IOException { return list().size(); }

    public List<User> list() throws IOException {
        List<User> out = new ArrayList<>();
        if (db == null) {
            for (String k : new TreeSet<>(props.stringPropertyNames())) if (k.startsWith("user.")) out.add(parse(k.substring(5), props.getProperty(k)));
            return out;
        }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "SELECT username, role, pw_salt, pw_hash, wrapped_key, active FROM users ORDER BY username"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new User(rs.getString(1), Session.Role.valueOf(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBoolean(6)));
        } catch (SQLException e) { throw Db.io(e); }
        return out;
    }

    public User find(String username) throws IOException {
        for (User u : list()) if (u.username.equals(username)) return u;
        return null;
    }

    public void insert(User u) throws IOException {
        if (find(u.username) != null) throw new IllegalStateException("Tài khoản " + u.username + " đã tồn tại.");
        if (db == null) { props.setProperty("user." + u.username, format(u)); save(); return; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO users (username, role, pw_salt, pw_hash, wrapped_key, active) VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, u.username); ps.setString(2, u.role.name()); ps.setString(3, u.salt); ps.setString(4, u.hash);
            ps.setString(5, u.wrappedKey); ps.setBoolean(6, u.active); ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    public void setActive(String username, boolean active) throws IOException {
        User u = find(username);
        if (u == null) throw new IllegalStateException("Không có tài khoản " + username + ".");
        if (db == null) { props.setProperty("user." + username, format(new User(u.username, u.role, u.salt, u.hash, u.wrappedKey, active))); save(); return; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("UPDATE users SET active = ? WHERE username = ?")) {
            ps.setBoolean(1, active); ps.setString(2, username); ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    // ---------- Khóa công khai của két ----------
    public String vaultPublic() throws IOException { return setting(VAULT_KEY); }

    public void setVaultPublic(String b64) throws IOException { putSetting(VAULT_KEY, b64); }

    // ---------- PUK đã niêm phong ----------
    public String sealedPuk(String cardId) throws IOException { return setting("puk." + cardId); }

    public void putSealedPuk(String cardId, String sealed) throws IOException {
        if (db == null) { putSetting("puk." + cardId, sealed); return; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO card_puk (card_id, sealed) VALUES (?, ?) ON DUPLICATE KEY UPDATE sealed = VALUES(sealed)")) {
            ps.setString(1, cardId); ps.setString(2, sealed); ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    public void deleteSealedPuk(String cardId) throws IOException {
        if (db == null) { props.remove("puk." + cardId); save(); return; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("DELETE FROM card_puk WHERE card_id = ?")) {
            ps.setString(1, cardId); ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    // ---------- Nội bộ ----------
    private String setting(String k) throws IOException {
        if (db == null) return props.getProperty(k);
        String sql = k.startsWith("puk.") ? "SELECT sealed FROM card_puk WHERE card_id = ?" : "SELECT v FROM app_settings WHERE k = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, k.startsWith("puk.") ? k.substring(4) : k);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getString(1) : null; }
        } catch (SQLException e) { throw Db.io(e); }
    }

    private void putSetting(String k, String v) throws IOException {
        if (db == null) { props.setProperty(k, v); save(); return; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO app_settings (k, v) VALUES (?, ?) ON DUPLICATE KEY UPDATE v = VALUES(v)")) {
            ps.setString(1, k); ps.setString(2, v); ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    private static String format(User u) {
        return u.role.name() + "|" + u.salt + "|" + u.hash + "|" + (u.wrappedKey == null ? "" : u.wrappedKey) + "|" + (u.active ? "1" : "0");
    }

    private static User parse(String name, String v) {
        String[] p = v.split("\\|", -1);
        return new User(name, Session.Role.valueOf(p[0]), p[1], p[2], p[3].isEmpty() ? null : p[3], "1".equals(p[4]));
    }

    private void save() throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) { props.store(out, "Tai khoan, khoa cong khai cua ket, PUK da niem phong (khong luu mat khau ro)"); }
    }

    public String where() { return db != null ? "Database " + db.describe() : "File " + file; }
}
