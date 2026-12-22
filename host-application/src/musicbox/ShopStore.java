package musicbox;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Câu lệnh SQL của phần nghiệp vụ: trạng thái thẻ, giao dịch, phòng, phiên hát, bài hát, nhật ký, báo cáo. Quy tắc nằm ở ShopService. */
public final class ShopStore {
    public enum CardStatus {
        ACTIVE("Đang dùng"), LOST("Báo mất"), REVOKED("Đã thu hồi");
        public final String label;
        CardStatus(String l) { label = l; }
    }

    public static final class Room {
        public final int id, rate; public final String name; public final boolean vip, active;
        Room(int id, String name, boolean vip, int rate, boolean active) { this.id = id; this.name = name; this.vip = vip; this.rate = rate; this.active = active; }
    }

    public static final class SingSession {
        public final int id, roomId, rate; public final String room, cardId, member; public final LocalDateTime start, end;
        SingSession(int id, int roomId, String room, String cardId, String member, LocalDateTime start, LocalDateTime end, int rate) {
            this.id = id; this.roomId = roomId; this.room = room; this.cardId = cardId; this.member = member; this.start = start; this.end = end; this.rate = rate;
        }
    }

    static final class Txn {
        int id, counter, type, points; Integer sessionId; long amount; String cardId, refCard, username; LocalDateTime at;
    }

    private interface Reader<T> { T read(ResultSet rs) throws SQLException; }

    private final Db db;
    public ShopStore(Db db) { this.db = db; }

    // ---------- Hàm chung ----------
    private static void bind(PreparedStatement ps, Object... args) throws SQLException {
        for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i] instanceof LocalDateTime ? Timestamp.valueOf((LocalDateTime) args[i]) : args[i]);
    }

    private static int exec(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) { bind(ps, args); return ps.executeUpdate(); }
    }

    private int exec(String sql, Object... args) throws IOException {
        try (Connection c = db.open()) { return exec(c, sql, args); } catch (SQLException e) { throw Db.io(e); }
    }

    private <T> List<T> query(String sql, Reader<T> r, Object... args) throws IOException {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args); List<T> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(r.read(rs)); }
            return out;
        } catch (SQLException e) { throw Db.io(e); }
    }

    private static <T> T first(List<T> l) { return l.isEmpty() ? null : l.get(0); }

    private static LocalDateTime time(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col); return t == null ? null : t.toLocalDateTime();
    }

    // ---------- Trạng thái thẻ ----------
    /** {trạng thái, lý do} hoặc null nếu thẻ không có trong database. */
    String[] cardStatus(String cardId) throws IOException {
        return first(query("SELECT status, status_reason FROM cards WHERE card_id = ?", rs -> new String[] {rs.getString(1), rs.getString(2)}, cardId));
    }

    void setCardStatus(String cardId, CardStatus st, String reason, String by, LocalDateTime at) throws IOException {
        exec("UPDATE cards SET status = ?, status_reason = ?, status_by = ?, status_at = ? WHERE card_id = ?", st.name(), reason, by, at, cardId);
    }

    /** Danh sách khách: mã thẻ, họ tên, SĐT, trạng thái, số dư gần nhất, điểm gần nhất, ngày đăng ký. Tìm theo mã, tên hoặc SĐT. */
    public List<Object[]> members(String keyword) throws IOException {
        String k = "%" + keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return query("SELECT c.card_id, m.full_name, m.phone, c.status, t.balance_after, t.points_after, m.registered_on FROM cards c"
                + " LEFT JOIN members m ON m.card_id = c.card_id"
                + " LEFT JOIN transactions t ON t.id = (SELECT x.id FROM transactions x WHERE x.card_id = c.card_id AND x.status = 'DONE' ORDER BY x.counter DESC LIMIT 1)"
                + " WHERE c.card_id LIKE ? OR m.full_name LIKE ? OR m.phone LIKE ? ORDER BY c.issued_at DESC, c.card_id DESC LIMIT 200",
                rs -> new Object[] {rs.getString(1), rs.getString(2), rs.getString(3), CardStatus.valueOf(rs.getString(4)).label, Wallet.vnd(rs.getLong(5)),
                        Tier.of(rs.getInt(6)).label + " (" + rs.getInt(6) + ")", rs.getString(7)}, k, k, k);
    }

    // ---------- Giao dịch ----------
    /** Ghi PENDING trước khi gửi lệnh cho thẻ. */
    int insertPending(Txn t) throws IOException {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO transactions (card_id, counter, type, amount, session_id, ref_card, username, at, status) VALUES (?,?,?,?,?,?,?,?,'PENDING')", java.sql.Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, t.cardId, t.counter, t.type, t.amount, t.sessionId, t.refCard, t.username, t.at); ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getInt(1); }
        } catch (SQLIntegrityConstraintViolationException e) {
            throw new IllegalStateException(t.refCard != null ? "Số dư của thẻ " + t.refCard + " đã được chuyển một lần rồi." : "Giao dịch số " + t.counter + " của thẻ này đã có trong database.");
        } catch (SQLException e) { throw Db.io(e); }
    }

    /** Thẻ từ chối hoặc chưa hề thực hiện: bỏ dòng chờ để số thứ tự này dùng lại được. */
    void dropPending(int id) throws IOException { exec("DELETE FROM transactions WHERE id = ? AND status = 'PENDING'", id); }

    /** Thẻ đã thực hiện: chốt giao dịch cùng hệ quả của nó (đóng phiên hát, chuyển phiên sang thẻ mới) trong một giao dịch database. */
    void complete(Txn t, long balance, int points) throws IOException {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                exec(c, "UPDATE transactions SET status = 'DONE', balance_after = ?, points_after = ? WHERE id = ?", balance, points, t.id);
                if (t.sessionId != null) exec(c, "UPDATE sing_sessions SET status = 'CLOSED', closed_by = ? WHERE id = ? AND status = 'OPEN'", t.username, t.sessionId);
                if (t.refCard != null) exec(c, "UPDATE sing_sessions SET card_id = ? WHERE card_id = ? AND status = 'OPEN'", t.cardId, t.refCard);
                c.commit();
            } catch (SQLException e) { c.rollback(); throw e; }
        } catch (SQLException e) { throw Db.io(e); }
    }

    void saveReceipt(int id, String base64) throws IOException { exec("UPDATE transactions SET receipt = ? WHERE id = ?", base64, id); }

    List<Txn> pending(String cardId) throws IOException {
        return query("SELECT * FROM transactions WHERE card_id = ? AND status = 'PENDING' ORDER BY counter", ShopStore::txn, cardId);
    }

    private static Txn txn(ResultSet rs) throws SQLException {
        Txn t = new Txn(); t.id = rs.getInt("id"); t.cardId = rs.getString("card_id"); t.counter = rs.getInt("counter"); t.type = rs.getInt("type"); t.amount = rs.getLong("amount");
        int s = rs.getInt("session_id"); t.sessionId = rs.wasNull() ? null : s; t.refCard = rs.getString("ref_card"); t.username = rs.getString("username"); t.at = time(rs, "at");
        return t;
    }

    /** {số dư, điểm} sau giao dịch hoàn tất gần nhất của thẻ (chưa có giao dịch thì 0, 0). */
    long[] lastBalance(String cardId) throws IOException {
        long[] r = first(query("SELECT balance_after, points_after FROM transactions WHERE card_id = ? AND status = 'DONE' ORDER BY counter DESC LIMIT 1",
                rs -> new long[] {rs.getLong(1), rs.getLong(2)}, cardId));
        return r == null ? new long[2] : r;
    }

    boolean transferred(String oldCard) throws IOException { return !query("SELECT 1 FROM transactions WHERE ref_card = ?", rs -> 1, oldCard).isEmpty(); }

    /** Giao dịch của một thẻ trong database, mới nhất trước: số thứ tự, thời gian, loại, số tiền, số dư sau, nhân viên, trạng thái, biên nhận. */
    public List<Object[]> transactions(String cardId) throws IOException {
        return query("SELECT * FROM transactions WHERE card_id = ? ORDER BY counter DESC LIMIT 100", rs -> new Object[] {rs.getInt("counter"), stamp(time(rs, "at")),
                Wallet.typeName(rs.getInt("type")), Wallet.vnd(rs.getLong("amount")), rs.getObject("balance_after") == null ? "–" : Wallet.vnd(rs.getLong("balance_after")),
                rs.getString("username"), "DONE".equals(rs.getString("status")) ? "Xong" : "Chờ đối soát", rs.getString("receipt") == null ? "" : "Có"}, cardId);
    }

    static String stamp(LocalDateTime t) { return t == null ? "" : t.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")); }

    // ---------- Phòng ----------
    public List<Room> rooms() throws IOException {
        return query("SELECT id, name, vip, rate, active FROM rooms ORDER BY vip, name", rs -> new Room(rs.getInt(1), rs.getString(2), rs.getBoolean(3), rs.getInt(4), rs.getBoolean(5)));
    }

    Room room(int id) throws IOException { for (Room r : rooms()) if (r.id == id) return r; return null; }

    void saveRoom(Integer id, String name, boolean vip, int rate, boolean active) throws IOException {
        try (Connection c = db.open()) {
            if (id == null) exec(c, "INSERT INTO rooms (name, vip, rate, active) VALUES (?,?,?,?)", name, vip, rate, active);
            else exec(c, "UPDATE rooms SET name = ?, vip = ?, rate = ?, active = ? WHERE id = ?", name, vip, rate, active, id);
        } catch (SQLIntegrityConstraintViolationException e) { throw new IllegalStateException("Đã có phòng tên “" + name + "”."); }
        catch (SQLException e) { throw Db.io(e); }
    }

    // ---------- Phiên hát ----------
    private static final String OPEN_SQL = "SELECT s.*, r.name AS room, m.full_name FROM sing_sessions s JOIN rooms r ON r.id = s.room_id LEFT JOIN members m ON m.card_id = s.card_id WHERE s.status = 'OPEN'";

    private static SingSession session(ResultSet rs) throws SQLException {
        return new SingSession(rs.getInt("id"), rs.getInt("room_id"), rs.getString("room"), rs.getString("card_id"), rs.getString("full_name"), time(rs, "start_at"), time(rs, "end_at"), rs.getInt("rate"));
    }

    public List<SingSession> openSessions() throws IOException { return query(OPEN_SQL + " ORDER BY s.start_at", ShopStore::session); }
    public SingSession openSession(int id) throws IOException { return first(query(OPEN_SQL + " AND s.id = ?", ShopStore::session, id)); }
    public SingSession openSessionOf(String cardId) throws IOException { return first(query(OPEN_SQL + " AND s.card_id = ?", ShopStore::session, cardId)); }

    void insertSession(int roomId, String cardId, LocalDateTime start, int rate, String by) throws IOException {
        try (Connection c = db.open()) {
            exec(c, "INSERT INTO sing_sessions (room_id, card_id, start_at, rate, opened_by) VALUES (?,?,?,?,?)", roomId, cardId, start, rate, by);
        } catch (SQLIntegrityConstraintViolationException e) {   // ràng buộc UNIQUE trên open_room / open_card
            throw new IllegalStateException(e.getMessage().contains("uq_open_card") ? "Thẻ này đang có một phiên hát chưa thanh toán." : "Phòng đang có khách.");
        } catch (SQLException e) { throw Db.io(e); }
    }

    void setSessionEnd(int id, LocalDateTime end) throws IOException { exec("UPDATE sing_sessions SET end_at = ? WHERE id = ? AND status = 'OPEN'", end, id); }

    void setSessionBill(int id, Fee f) throws IOException { exec("UPDATE sing_sessions SET gross = ?, discount = ?, paid = ? WHERE id = ? AND status = 'OPEN'", f.gross, f.discount, f.total, id); }

    // ---------- Bài hát ----------
    /** {mã bài, tên, tác giả/ca sĩ}. */
    public List<Object[]> songs(String keyword) throws IOException {
        String k = "%" + keyword.trim() + "%";
        return query("SELECT id, title, artist FROM songs WHERE title LIKE ? OR artist LIKE ? ORDER BY title", rs -> new Object[] {rs.getInt(1), rs.getString(2), rs.getString(3)}, k, k);
    }

    void addSong(String title, String artist) throws IOException { exec("INSERT INTO songs (id, title, artist) SELECT COALESCE(MAX(id), 0) + 1, ?, ? FROM songs", title, artist); }

    // ---------- Nhật ký thao tác ----------
    void audit(LocalDateTime at, String user, String action, String cardId, String detail) throws IOException {
        exec("INSERT INTO audit_log (at, username, action, card_id, detail) VALUES (?,?,?,?,?)", at, user, action, cardId, detail);
    }

    List<Object[]> auditLog() throws IOException {
        return query("SELECT at, username, action, card_id, detail FROM audit_log ORDER BY id DESC LIMIT 200",
                rs -> new Object[] {stamp(time(rs, "at")), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)});
    }

    // ---------- Báo cáo ----------
    /** Doanh thu = tiền thanh toán đã hoàn tất, nhóm theo ngày / tháng / phòng: {nhóm, số lượt, doanh thu}. */
    List<Object[]> revenue(String by, LocalDate from, LocalDate to) throws IOException {
        String group = by.equals("room") ? "COALESCE(r.name, '(không gắn phòng)')" : by.equals("month") ? "DATE_FORMAT(t.at, '%Y-%m')" : "DATE_FORMAT(t.at, '%Y-%m-%d')";
        return query("SELECT " + group + " AS g, COUNT(*), SUM(t.amount) FROM transactions t LEFT JOIN sing_sessions s ON s.id = t.session_id LEFT JOIN rooms r ON r.id = s.room_id"
                + " WHERE t.status = 'DONE' AND t.type = 2 AND t.at >= ? AND t.at < ? GROUP BY g ORDER BY g",
                rs -> new Object[] {rs.getString(1), rs.getInt(2), rs.getLong(3)}, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
    }

    /** Tổng tiền theo loại giao dịch trong khoảng ngày. */
    long total(int type, LocalDate from, LocalDate to) throws IOException {
        return first(query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE status = 'DONE' AND type = ? AND at >= ? AND at < ?", rs -> rs.getLong(1), type, from.atStartOfDay(), to.plusDays(1).atStartOfDay()));
    }
}
