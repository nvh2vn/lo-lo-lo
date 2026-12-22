package musicbox;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Tạo bảng còn thiếu từ db/schema.sql và nâng cấp database của bản cũ (mã thẻ 8 ký tự) mà không xóa dữ liệu. */
public final class Schema {
    private Schema() { }

    /** true nếu database do bản cũ tạo (mã thẻ CHAR(8)): cần hỏi người dùng trước khi gọi apply. */
    public static boolean needsUpgrade(Db db) throws IOException {
        try (Connection c = db.open(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(
                "SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cards' AND COLUMN_NAME = 'card_id'")) {
            return rs.next() && rs.getInt(1) < Profile.ID_LEN;
        } catch (SQLException e) { throw Db.io(e); }
    }

    public static void apply(Db db) throws IOException {
        boolean old = needsUpgrade(db);
        try (Connection c = db.open(); Statement s = c.createStatement()) {
            if (old) {
                s.execute("SET FOREIGN_KEY_CHECKS = 0");    // cột đang có khóa ngoại: nới cả hai đầu rồi bật lại
                for (String t : new String[] {"cards", "members", "card_puk", "member_photos"})
                    if (exists(s, t)) s.execute("ALTER TABLE " + t + " MODIFY card_id CHAR(15) NOT NULL");
                s.execute("ALTER TABLE cards ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE', ADD COLUMN status_reason VARCHAR(200) NULL,"
                        + " ADD COLUMN status_by VARCHAR(30) NULL, ADD COLUMN status_at DATETIME NULL");
                s.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
            for (String sql : statements()) s.execute(sql);
        } catch (SQLException e) { throw Db.io(e); }
    }

    private static boolean exists(Statement s, String table) throws SQLException {
        try (ResultSet rs = s.executeQuery("SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '" + table + "'")) { return rs.next(); }
    }

    /** Các lệnh trong schema.sql, bỏ phần chọn database (dùng database trong db.properties). */
    private static List<String> statements() throws IOException {
        Path f = Paths.get("..", "db", "schema.sql");
        if (!Files.exists(f)) f = Paths.get("db", "schema.sql");
        List<String> out = new ArrayList<>(); StringBuilder cur = new StringBuilder();
        for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
            if (line.startsWith("--") || line.trim().isEmpty()) continue;
            cur.append(line).append('\n');
            if (!line.trim().endsWith(";")) continue;
            String sql = cur.toString().trim(); cur.setLength(0);
            if (sql.startsWith("CREATE TABLE") || sql.startsWith("INSERT")) out.add(sql.substring(0, sql.length() - 1));
        }
        return out;
    }
}
