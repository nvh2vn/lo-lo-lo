import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.LocalDate;
import musicbox.Db;
import musicbox.MemberRepository;
import musicbox.Profile;
import musicbox.TrustStore;

/** Kiểm tra lớp database (scripts/test-db.bat tự bật MySQL tạm). Dữ liệu thử được xóa cuối bài. */
public class DbTest {
    static int fail;
    static void check(boolean ok, String name) { System.out.println((ok ? "  ok  " : "  LOI ") + name); if (!ok) fail++; }

    public static void main(String[] a) throws Exception {
        Db db = Db.load(a.length > 0 ? Paths.get(a[0]) : Paths.get("host-application", "db.properties"));
        if (db == null) { System.out.println("Thiếu host-application/db.properties"); System.exit(2); }
        db.check();
        musicbox.Schema.apply(db);
        String id = String.format("ZT%013d", (long) new java.util.Random().nextInt(1_000_000_000));
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048);
        KeyPair k1 = g.generateKeyPair(), k2 = g.generateKeyPair();
        TrustStore ts = new TrustStore(db); MemberRepository mr = new MemberRepository(db);
        try {
            check(!ts.has(id), "thẻ lạ: chưa có trong danh sách tin cậy");
            check(ts.get(id) == null, "thẻ lạ: get trả null");
            ts.register(id, k1.getPublic());
            check(ts.has(id), "đăng ký khóa: has = true");
            check(k1.getPublic().equals(ts.get(id)), "khóa đọc lại khớp khóa đã đăng ký");
            ts.register(id, k1.getPublic());
            check(true, "đăng ký lại cùng khóa: không lỗi");
            boolean refused = false;
            try { ts.register(id, k2.getPublic()); } catch (IllegalStateException e) { refused = true; }
            check(refused, "đăng ký khóa khác cho cùng mã thẻ: bị từ chối");
            check(k1.getPublic().equals(ts.get(id)), "khóa gốc không bị thay sau lần bị từ chối");
            check(new TrustStore(db).has(id), "dữ liệu còn khi mở kết nối mới (đã ghi bền)");

            check(mr.find(id) == null, "chưa có hồ sơ khách");
            String name = "Nguyễn Thị Hồng Nhung Phương", phone = "+84912345678";
            mr.save(id, name, phone, LocalDate.of(2026, 12, 4));
            Profile p = mr.find(id);
            check(p != null && p.name.equals(name) && p.phone.equals(phone), "tên tiếng Việt + SĐT khứ hồi đúng");
            check(p != null && p.registered.equals(LocalDate.of(2026, 12, 4)), "ngày đăng ký đúng");
            mr.save(id, "Trần Văn B", "0987654321", LocalDate.of(2030, 1, 1));
            p = mr.find(id);
            check(p.name.equals("Trần Văn B") && p.phone.equals("0987654321"), "cập nhật tên/SĐT");
            check(p.registered.equals(LocalDate.of(2026, 12, 4)), "cập nhật không đổi ngày đăng ký");
            boolean fk = false;
            try { mr.save("ZZ999999", "X", "1", LocalDate.now()); } catch (java.io.IOException e) { fk = true; }
            check(fk, "khách của thẻ chưa đăng ký bị từ chối (khóa ngoại)");
        } finally {
            try (java.sql.Connection c = db.open(); java.sql.Statement s = c.createStatement()) {
                s.executeUpdate("DELETE FROM members WHERE card_id = '" + id + "'");
                s.executeUpdate("DELETE FROM cards WHERE card_id = '" + id + "'");
            }
        }
        System.out.println(fail == 0 ? "\nTẤT CẢ KIỂM TRA DATABASE ĐẠT" : "\nCÓ " + fail + " KIỂM TRA LỖI");
        if (fail > 0) throw new AssertionError(fail + " lỗi");
    }
}
