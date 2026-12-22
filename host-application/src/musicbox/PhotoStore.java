package musicbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Ảnh thành viên (JPEG đã thu nhỏ) theo mã thẻ. Lưu ở bảng member_photos (database) hoặc thư mục data/photos (chế độ file).
 * Ảnh dùng để quản trị đối chiếu người đến mở khóa thẻ; ảnh KHÔNG nằm trên thẻ.
 */
public final class PhotoStore {
    private final Db db;
    private final Path dir;

    public PhotoStore(Db db) { this.db = db; this.dir = null; }
    public PhotoStore(Path dir) { this.db = null; this.dir = dir; }

    public void ensureSchema() throws IOException {
        if (db == null) return;
        try (Connection c = db.open(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS member_photos (card_id CHAR(8) NOT NULL PRIMARY KEY, photo MEDIUMBLOB NOT NULL,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (SQLException e) { throw Db.io(e); }
    }

    public void save(String cardId, byte[] jpeg) throws IOException {
        if (!Profile.isValidCardId(cardId)) throw new IllegalArgumentException("Mã thẻ không hợp lệ.");
        if (db == null) { Files.createDirectories(dir); Files.write(dir.resolve(cardId + ".jpg"), jpeg); return; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO member_photos (card_id, photo) VALUES (?, ?) ON DUPLICATE KEY UPDATE photo = VALUES(photo)")) {
            ps.setString(1, cardId); ps.setBytes(2, jpeg); ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    /** Ảnh JPEG của thẻ, hoặc null nếu chưa có. */
    public byte[] find(String cardId) throws IOException {
        if (!Profile.isValidCardId(cardId)) return null;
        if (db == null) { Path f = dir.resolve(cardId + ".jpg"); return Files.exists(f) ? Files.readAllBytes(f) : null; }
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("SELECT photo FROM member_photos WHERE card_id = ?")) {
            ps.setString(1, cardId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getBytes(1) : null; }
        } catch (SQLException e) { throw Db.io(e); }
    }
}
