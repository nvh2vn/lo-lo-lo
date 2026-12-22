import java.io.IOException;
import java.nio.file.*;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;
import musicbox.*;

/**
 * Test nghiệp vụ đầu cuối: 3 thẻ giả lập + MySQL. Nạp tiền, phiên hát, thanh toán, mất kết nối, thẻ mất, báo cáo, nhiều thẻ cùng lúc.
 * XÓA SẠCH database đang trỏ tới nên chỉ chạy khi tên database có chữ "test" (hoặc có tham số thứ hai "--wipe").
 * Chạy: scripts/test-db.bat (tự bật MySQL tạm và thẻ giả lập)
 */
public class ShopTest {
    static int n = 0, port = Integer.getInteger("port", 9101);
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("FAIL: " + what); n++; System.out.println("  ok  " + what); }
    interface Call { void run() throws Exception; }

    static void refuse(Class<? extends Exception> c, String part, String what, Call x) throws Exception {
        try { x.run(); } catch (Exception e) {
            if (!c.isInstance(e) || !e.getMessage().contains(part)) throw new AssertionError("FAIL: " + what + " -> " + e, e);
            check(true, what); return;
        }
        throw new AssertionError("FAIL: " + what + " (không bị từ chối)");
    }

    /** Giả lập rút thẻ đúng lúc gửi một lệnh trong kênh: mất trước khi thẻ nhận, hoặc sau khi thẻ đã ghi. */
    static final class Flaky implements CardTransport {
        final CardTransport t; int ins = -1; boolean before;
        Flaky(CardTransport t) { this.t = t; }
        public byte[] transmit(byte[] c) throws IOException {
            boolean hit = (c[1] & 0xFF) == ins; if (hit) ins = -1;
            if (hit && before) throw new IOException("rút thẻ");
            byte[] r = t.transmit(c);
            if (hit) throw new IOException("rút thẻ");
            return r;
        }
        public void close() { t.close(); }
    }

    static Db db; static TrustStore trust; static UserStore users; static ShopService shop; static Session admin, staff;

    static String issue(CardService s, String name, String phone) throws Exception {
        String id = trust.nextCardId("HN01", LocalDate.now());
        s.issue(id, name, phone, "48213675", staff.topupKey(id));
        users.putSealedPuk(id, Vault.seal(Vault.decodePublic(users.vaultPublic()), "48213675"));
        new MemberRepository(db).save(id, name, phone, LocalDate.now());
        s.verifyPin("123456"); s.changePin("123456", "482916"); s.verifyPin("482916");
        return id;
    }

    static long one(String sql) throws Exception { try (Connection c = db.open(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) { r.next(); return r.getLong(1); } }

    static void sql(String... q) throws Exception { try (Connection c = db.open(); Statement s = c.createStatement()) { for (String x : q) s.execute(x); } }

    public static void main(String[] a) throws Exception {
        db = Db.load(Paths.get(a[0]));
        if (!db.describe().contains("test") && !(a.length > 1 && a[1].equals("--wipe"))) throw new IllegalStateException("Từ chối chạy: " + db.describe() + " không phải database test.");
        sql("SET FOREIGN_KEY_CHECKS = 0", "DROP TABLE IF EXISTS transactions, sing_sessions, rooms, audit_log, songs, member_photos, card_puk, app_settings, users, members, cards", "SET FOREIGN_KEY_CHECKS = 1");

        // ===== Nâng cấp database bản cũ =====
        sql("CREATE TABLE cards (card_id CHAR(8) NOT NULL, public_key TEXT NOT NULL, issued_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (card_id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE members (card_id CHAR(8) NOT NULL, full_name VARCHAR(100) NOT NULL, phone VARCHAR(15) NOT NULL, registered_on DATE NOT NULL, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (card_id), CONSTRAINT fk_members_card FOREIGN KEY (card_id) REFERENCES cards (card_id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE card_puk (card_id CHAR(8) NOT NULL PRIMARY KEY, sealed TEXT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "INSERT INTO cards (card_id, public_key) VALUES ('MB000018', 'x')", "INSERT INTO members (card_id, full_name, phone, registered_on) VALUES ('MB000018', 'Khách Cũ', '0912345678', '2026-12-04')");
        check(Schema.needsUpgrade(db), "nhận ra database bản cũ");
        Schema.apply(db); Schema.apply(db);
        check(!Schema.needsUpgrade(db) && one("SELECT COUNT(*) FROM members m JOIN cards c USING (card_id) WHERE full_name = 'Khách Cũ' AND status = 'ACTIVE'") == 1, "nâng cấp xong giữ nguyên dữ liệu cũ, chạy lại không lỗi");
        check(one("SELECT COUNT(*) FROM rooms") == 5 && one("SELECT COUNT(*) FROM songs") == 12, "có sẵn 5 phòng và 12 bài hát, không nhân đôi");
        check(one("SELECT COUNT(*) FROM songs WHERE title = 'Diễm xưa'") == 1, "tiếng Việt trong schema.sql không lỗi mã");

        trust = new TrustStore(db); users = new UserStore(db); shop = new ShopService(new ShopStore(db), trust);
        AuthService auth = new AuthService(users);
        admin = auth.createFirstAdmin("admin", "matkhau-dai-1"); auth.createUser(admin, "nv.lan", "matkhau-nv-01", Session.Role.STAFF); staff = auth.login("nv.lan", "matkhau-nv-01");

        Flaky ft = new Flaky(new SocketTransport(port));
        CardService an = new CardService(ft, null, trust), binh = new CardService(new SocketTransport(port + 1), null, trust), moi = new CardService(new SocketTransport(port + 2), null, trust);
        String idAn = issue(an, "Nguyễn Văn An", "0912345678"), idBinh = issue(binh, "Trần Thị Bình", "0987654321");
        check(idAn.substring(10, 14).equals("0001") && idBinh.substring(10, 14).equals("0002"), "mã thẻ tăng theo thứ tự cấp trong ngày: " + idAn + ", " + idBinh);

        // ===== Nạp tiền =====
        check(shop.topup(staff, an, 100_000).balance == 100_000, "nhân viên nạp 100.000đ");
        refuse(IllegalArgumentException.class, "Mỗi lần nạp", "nạp 500đ bị từ chối", () -> shop.topup(staff, an, 500));
        check(one("SELECT COUNT(*) FROM transactions WHERE status = 'DONE' AND type = 1 AND amount = 100000 AND balance_after = 100000") == 1, "giao dịch nạp ghi DONE trong database");

        // ===== Phiên hát =====
        ShopStore.Room r101 = shop.store.rooms().get(0), r102 = shop.store.rooms().get(1), vip = shop.store.rooms().get(3);
        refuse(IllegalStateException.class, "hạng Vàng", "hạng thường không mở được phòng VIP", () -> shop.openSession(staff, an, vip.id));
        shop.openSession(staff, an, r101.id);
        refuse(IllegalStateException.class, "đang có khách", "phòng đang dùng không mở thêm được", () -> shop.openSession(staff, binh, r101.id));
        refuse(IllegalStateException.class, "chưa thanh toán", "một thẻ không mở hai phiên", () -> shop.openSession(staff, an, r102.id));
        refuse(IllegalStateException.class, "đang có khách", "không ngưng được phòng đang có khách", () -> shop.saveRoom(admin, r101.id, r101.name, false, 60_000, false));
        shop.saveRoom(admin, r101.id, r101.name, false, 90_000, true);
        ShopStore.SingSession s1 = shop.store.openSessionOf(idAn);
        check(s1.rate == 60_000, "đổi giá phòng không ảnh hưởng phiên đang mở");
        refuse(IllegalStateException.class, "Chốt giờ ra", "chưa chốt giờ thì chưa thanh toán", () -> shop.pay(staff, an, s1.id));
        refuse(SecurityException.class, "quản lý phòng", "nhân viên không tự sửa giờ ra", () -> shop.stopClock(staff, s1.id, s1.start.plusMinutes(121)));
        shop.stopClock(admin, s1.id, s1.start.plusMinutes(121));
        refuse(IllegalStateException.class, "Nạp thêm ít nhất 21.000đ", "thiếu tiền: báo đúng số cần nạp", () -> shop.pay(staff, an, s1.id));
        check(shop.store.openSession(s1.id) != null && an.wallet().balance == 100_000, "thiếu tiền: phiên vẫn mở, thẻ chưa bị trừ");
        refuse(IllegalStateException.class, "mở bằng thẻ", "thẻ khác không thanh toán hộ được", () -> shop.pay(staff, binh, s1.id));
        shop.topup(staff, an, 100_000);
        ShopService.Payment p = shop.pay(staff, an, s1.id);
        check(p.fee.total == 121_000 && p.after.balance == 79_000 && p.after.points == 12 && p.receiptOk, "nạp thêm rồi thanh toán 121 phút: trừ 121.000đ, 12 điểm, biên nhận thẻ ký hợp lệ");
        check(shop.store.openSession(s1.id) == null && one("SELECT COUNT(*) FROM transactions WHERE receipt IS NOT NULL") == 1, "phiên đóng, biên nhận lưu trong database");
        refuse(IllegalStateException.class, "đã được thanh toán", "không thanh toán hai lần", () -> shop.pay(staff, an, s1.id));

        // ===== Mất kết nối =====
        ft.ins = 0x30; ft.before = false;
        refuse(IOException.class, "đối soát", "rút thẻ sau khi thẻ đã cộng tiền: báo chưa rõ kết quả", () -> shop.topup(staff, an, 50_000));
        check(one("SELECT COUNT(*) FROM transactions WHERE status = 'PENDING'") == 1, "giao dịch dở nằm ở trạng thái PENDING");
        CardService an2 = new CardService(ft, null, trust); an2.verifyPin("482916");
        check(shop.reconcile(an2, idAn).contains("1 giao dịch thẻ đã ghi") && an2.wallet().balance == 129_000, "đối soát: thẻ đã ghi -> chuyển DONE, không cộng lần hai");
        check(one("SELECT balance_after FROM transactions WHERE card_id = '" + idAn + "' ORDER BY counter DESC LIMIT 1") == 129_000 && shop.reconcile(an2, idAn) == null, "database khớp thẻ, đối soát lại không làm gì");
        shop.openSession(staff, an2, r102.id); int s2 = shop.store.openSessionOf(idAn).id; shop.stopClock(staff, s2, LocalDateTime.now());
        ft.ins = 0x31; ft.before = true;
        refuse(IOException.class, "đối soát", "rút thẻ trước khi thẻ nhận lệnh trả tiền", () -> shop.pay(staff, an2, s2));
        CardService an3 = new CardService(ft, null, trust); an3.verifyPin("482916");
        check(shop.reconcile(an3, idAn).contains("1 giao dịch thẻ chưa ghi") && an3.wallet().balance == 129_000 && shop.store.openSession(s2) != null, "đối soát: thẻ chưa ghi -> hủy giao dịch, phiên vẫn mở");
        ft.ins = 0x31; ft.before = false;
        refuse(IOException.class, "đối soát", "rút thẻ sau khi thẻ đã trừ tiền", () -> shop.pay(staff, an3, s2));
        CardService an4 = new CardService(ft, null, trust); an4.verifyPin("482916"); shop.reconcile(an4, idAn);
        check(an4.wallet().balance == 99_000 && shop.store.openSession(s2) == null, "đối soát: thẻ đã trừ 30.000đ -> phiên được đóng, không trừ lần hai");

        // ===== Hạng và phòng VIP =====
        shop.topup(admin, binh, 5_000_000); shop.topup(admin, binh, 5_000_000);
        shop.openSession(staff, binh, r102.id); int s3 = shop.store.openSessionOf(idBinh).id;
        shop.stopClock(admin, s3, LocalDateTime.now().plusHours(83)); p = shop.pay(staff, binh, s3);
        check(p.fee.total == 4_980_000 && p.after.points == 498, "498 điểm: vẫn hạng Bạc");
        refuse(IllegalStateException.class, "hạng Bạc", "hạng Bạc chưa vào được phòng VIP", () -> shop.openSession(staff, binh, vip.id));
        shop.openSession(staff, binh, r102.id); s3 = shop.store.openSessionOf(idBinh).id; shop.stopClock(admin, s3, LocalDateTime.now()); p = shop.pay(staff, binh, s3);
        check(p.fee.discount > 0 && p.after.points == 500, "lần sau được giảm 5%, lên 500 điểm: hạng " + p.after.tier().label);
        shop.openSession(staff, binh, vip.id);
        check(shop.store.openSessionOf(idBinh).rate == 120_000, "hạng Vàng mở được phòng VIP");

        // ===== Thẻ mất và cấp lại =====
        refuse(SecurityException.class, "không có quyền", "nhân viên không thu hồi thẻ được", () -> shop.setStatus(staff, idBinh, ShopStore.CardStatus.REVOKED, "x"));
        shop.setStatus(staff, idBinh, ShopStore.CardStatus.LOST, "khách báo mất");
        refuse(IllegalStateException.class, "báo mất", "thẻ báo mất không nạp được dù đã nhập đúng PIN", () -> shop.topup(staff, binh, 10_000));
        refuse(IllegalStateException.class, "báo mất", "thẻ báo mất không thanh toán được", () -> shop.pay(staff, binh, shop.store.openSessionOf(idBinh).id));
        String idMoi = issue(moi, "Trần Thị Bình", "0987654321"); long old = binh.wallet().balance;
        refuse(SecurityException.class, "không có quyền", "nhân viên không chuyển số dư được", () -> shop.transfer(staff, moi, idBinh));
        refuse(IllegalStateException.class, "báo mất thẻ", "thẻ đang dùng bình thường không chuyển được", () -> shop.transfer(admin, moi, idAn));
        Wallet w = shop.transfer(admin, moi, idBinh);
        check(w.balance == old && w.points == 500, "cấp lại: thẻ mới nhận đủ " + Wallet.vnd(old) + " và 500 điểm");
        refuse(IllegalStateException.class, "một lần", "không chuyển lần hai", () -> shop.transfer(admin, moi, idBinh));
        refuse(IllegalStateException.class, "đã chuyển sang thẻ mới", "thẻ đã chuyển số dư không khôi phục được", () -> shop.setStatus(admin, idBinh, ShopStore.CardStatus.ACTIVE, "tìm thấy"));
        check(shop.store.openSessionOf(idMoi) != null && shop.store.openSessionOf(idBinh) == null, "phiên VIP đang mở theo sang thẻ mới");
        int s4 = shop.store.openSessionOf(idMoi).id; shop.stopClock(staff, s4, LocalDateTime.now());
        p = shop.pay(staff, moi, s4); check(p.fee.total == 54_000, "thẻ mới thanh toán phiên cũ, giảm 10% hạng Vàng: 54.000đ");

        // ===== Nhiều thẻ cùng lúc =====
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> f1 = pool.submit(() -> { for (int i = 0; i < 5; i++) shop.topup(staff, an4, 10_000); return null; });
        Future<?> f2 = pool.submit(() -> { for (int i = 0; i < 5; i++) shop.topup(staff, moi, 20_000); return null; });
        f1.get(); f2.get(); pool.shutdown();
        check(an4.wallet().balance == 149_000 && moi.wallet().balance == p.after.balance + 100_000, "hai thẻ nạp tiền song song: số dư không lẫn nhau");
        CardService solo = new CardService(ft, null, trust);
        check(!solo.pinVerified() && moi.pinVerified() && moi.wallet().counter > 0, "rút/cắm lại thẻ này không ảnh hưởng PIN của thẻ kia");

        // ===== Báo cáo =====
        LocalDate d = LocalDate.now(); long sum = one("SELECT SUM(amount) FROM transactions WHERE type = 2 AND status = 'DONE'");
        for (String g : new String[] {"day", "month", "room"}) {
            long x = 0; List<Object[]> rows = shop.revenue(admin, g, d.minusDays(1), d.plusDays(1)); for (Object[] r : rows) x += (Long) r[2];
            check(x == sum, "báo cáo theo " + g + " khớp bảng transactions: " + Wallet.vnd(x));
        }
        check(shop.totals(admin, d.minusDays(1), d.plusDays(1))[0] == sum && shop.totals(admin, d.minusDays(1), d.plusDays(1))[1] == one("SELECT SUM(amount) FROM transactions WHERE type = 1 AND status = 'DONE'"), "tiền nạp tách riêng khỏi doanh thu");
        refuse(SecurityException.class, "không có quyền", "nhân viên không xem được báo cáo", () -> shop.revenue(staff, "day", d, d));
        check(shop.store.members("bình").size() == 2 && shop.store.members("0912345678").size() == 2 && shop.store.members("%").isEmpty(), "tìm khách theo tên, SĐT; ký tự % không lọt thành ký tự đại diện");
        check(shop.auditLog(admin).size() > 15, "nhật ký thao tác có " + shop.auditLog(admin).size() + " dòng");
        check(one("SELECT COUNT(*) FROM transactions WHERE status = 'PENDING'") == 0, "không còn giao dịch dở");
        System.out.println("\nTẤT CẢ " + n + " KIỂM TRA ĐẠT");
    }
}
