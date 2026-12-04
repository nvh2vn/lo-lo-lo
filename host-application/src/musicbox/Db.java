package musicbox;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * Kết nối database (MySQL qua JDBC). Cấu hình đọc từ file db.properties (url, user, password).
 * Không có file cấu hình thì ứng dụng chạy chế độ file cục bộ như trước. Có file mà không kết nối được thì báo lỗi rõ ràng,
 * không âm thầm chuyển sang file để tránh dữ liệu tin cậy bị chia đôi.
 */
public final class Db {
    private final String url, user, password;

    private Db(Properties p) {
        this.url = req(p, "url"); this.user = req(p, "user"); this.password = p.getProperty("password", "");
    }

    private static String req(Properties p, String k) {
        String v = p.getProperty(k);
        if (v == null || v.trim().isEmpty()) throw new IllegalStateException("db.properties thiếu khóa \"" + k + "\".");
        return v.trim();
    }

    /** Trả null nếu không có file cấu hình (chế độ file cục bộ). */
    public static Db load(Path file) throws IOException {
        if (!Files.exists(file)) return null;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) { p.load(in); }
        return new Db(p);
    }

    public Connection open() throws SQLException { return DriverManager.getConnection(url, user, password); }

    /** Kiểm tra kết nối và có đủ bảng; ném IllegalStateException với hướng dẫn tiếng Việt nếu chưa sẵn sàng. */
    public void check() {
        try (Connection c = open(); Statement s = c.createStatement()) {
            s.executeQuery("SELECT 1 FROM cards LIMIT 1").close();
            s.executeQuery("SELECT 1 FROM members LIMIT 1").close();
        } catch (SQLException e) {
            throw new IllegalStateException("Không dùng được database (" + describe() + "): " + e.getMessage()
                    + "\nHãy chạy \"docker compose up -d\" trong thư mục dự án và chờ container báo healthy,"
                    + " hoặc xóa host-application\\db.properties để dùng file cục bộ.", e);
        }
    }

    /** Mô tả ngắn, không có mật khẩu: dùng hiển thị trên giao diện. */
    public String describe() {
        String u = url.startsWith("jdbc:") ? url.substring(5) : url;
        int q = u.indexOf('?');
        return q >= 0 ? u.substring(0, q) : u;
    }

    static IOException io(SQLException e) { return new IOException("Lỗi database: " + e.getMessage(), e); }
}
