package musicbox;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Properties;

/**
 * Danh sách khóa công khai tin cậy: mã thẻ -> khóa RSA (X.509, Base64).
 * Hai nơi lưu, cùng quy tắc: file .properties (mặc định, dùng cho test) hoặc bảng cards trong database.
 * Khóa chỉ được đăng ký trong phiên phát hành; sau đó không nhận khóa mới cho cùng mã thẻ.
 */
public final class TrustStore {
    private final Path file;
    private final Db db;
    private final Properties props = new Properties();

    public TrustStore(Path file) throws IOException {
        this.file = file; this.db = null;
        if (Files.exists(file)) try (InputStream in = Files.newInputStream(file)) { props.load(in); }
    }

    public TrustStore(Db db) { this.file = null; this.db = db; }

    private String stored(String cardId) throws IOException {
        if (db == null) return props.getProperty(cardId);
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("SELECT public_key FROM cards WHERE card_id = ?")) {
            ps.setString(1, cardId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getString(1) : null; }
        } catch (SQLException e) { throw Db.io(e); }
    }

    public PublicKey get(String cardId) throws IOException {
        String b64 = stored(cardId);
        if (b64 == null) return null;
        try { return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(b64))); }
        catch (GeneralSecurityException e) { throw new IOException("Khóa tin cậy bị hỏng: " + e.getMessage(), e); }
    }

    /** Đăng ký khóa cho mã thẻ. Mã đã có khóa khác thì từ chối (không thay khóa lặng lẽ). */
    public void register(String cardId, PublicKey key) throws IOException {
        String old = stored(cardId);
        String now = Base64.getEncoder().encodeToString(key.getEncoded());
        if (old != null && !old.equals(now)) throw new IllegalStateException("Mã thẻ " + cardId + " đã đăng ký một khóa công khai khác.");
        if (db != null) {
            if (old != null) return;
            try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("INSERT INTO cards (card_id, public_key) VALUES (?, ?)")) {
                ps.setString(1, cardId); ps.setString(2, now); ps.executeUpdate();
            } catch (SQLException e) { throw Db.io(e); }
            return;
        }
        props.setProperty(cardId, now);
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) { props.store(out, "Khoa cong khai tin cay (ma the -> RSA X.509 Base64)"); }
    }

    /** Mã thẻ kế tiếp của đơn vị trong ngày: số thứ tự lớn nhất đã đăng ký + 1. */
    public String nextCardId(String unit, java.time.LocalDate day) throws IOException {
        int max = 0; String prefix = Profile.idPrefix(unit, day);
        if (db == null) {
            for (String id : props.stringPropertyNames()) if (id.startsWith(prefix)) max = Math.max(max, Profile.serialOf(id));
        } else {
            try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("SELECT card_id FROM cards WHERE card_id LIKE ?")) {
                ps.setString(1, prefix + "%");
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) max = Math.max(max, Profile.serialOf(rs.getString(1))); }
            } catch (SQLException e) { throw Db.io(e); }
        }
        return Profile.makeCardId(unit, day, max + 1);
    }

    public boolean has(String cardId) throws IOException { return stored(cardId) != null; }

    /** Mô tả nơi lưu, hiển thị trên giao diện. */
    public String where() { return db != null ? "Database " + db.describe() : "File " + file; }
}
