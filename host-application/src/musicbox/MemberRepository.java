package musicbox;

import java.io.IOException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

/** Danh bạ khách trong database. Chỉ lưu họ tên, SĐT, ngày đăng ký theo mã thẻ; không lưu PIN hay khóa bí mật. */
public final class MemberRepository {
    private final Db db;

    public MemberRepository(Db db) { this.db = db; }

    /** Thêm hoặc cập nhật khách theo mã thẻ. Thẻ phải đã có trong bảng cards (khóa ngoại). */
    public void save(String cardId, String name, String phone, LocalDate registered) throws IOException {
        String sql = "INSERT INTO members (card_id, full_name, phone, registered_on) VALUES (?,?,?,?) AS n "
                + "ON DUPLICATE KEY UPDATE full_name = n.full_name, phone = n.phone";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, cardId); ps.setString(2, name); ps.setString(3, phone); ps.setDate(4, Date.valueOf(registered));
            ps.executeUpdate();
        } catch (SQLException e) { throw Db.io(e); }
    }

    /** Hồ sơ lưu trong database, hoặc null nếu chưa có. */
    public Profile find(String cardId) throws IOException {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "SELECT full_name, phone, registered_on FROM members WHERE card_id = ?")) {
            ps.setString(1, cardId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Profile(cardId, rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate()) : null;
            }
        } catch (SQLException e) { throw Db.io(e); }
    }

    public int count() throws IOException {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM members"); ResultSet rs = ps.executeQuery()) {
            rs.next(); return rs.getInt(1);
        } catch (SQLException e) { throw Db.io(e); }
    }
}
