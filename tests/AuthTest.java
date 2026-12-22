import java.nio.file.*;
import java.security.KeyPair;
import musicbox.*;

/** Kiểm tra đăng nhập, phân quyền và két PUK; không cần thẻ. Chạy: scripts/test-auth.bat */
public class AuthTest {
    static int n = 0;
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("FAIL: " + what); n++; System.out.println("  ok  " + what); }
    interface Call { void run() throws Exception; }
    static void expect(Class<? extends Throwable> t, String what, Call c) throws Exception {
        try { c.run(); } catch (Throwable e) { if (t.isInstance(e)) { check(true, what); return; } throw new AssertionError("FAIL: " + what + " (ném " + e + ")"); }
        throw new AssertionError("FAIL: " + what + " (không có lỗi)");
    }

    public static void main(String[] a) throws Exception {
        Path f = Paths.get("tests/out/auth-test.properties"); Files.deleteIfExists(f);
        UserStore users = new UserStore(f);
        AuthService auth = new AuthService(users);
        check(auth.needsFirstAdmin(), "chưa có tài khoản: cần tạo quản trị đầu tiên");
        expect(IllegalArgumentException.class, "mật khẩu ngắn bị từ chối", () -> auth.createFirstAdmin("admin", "short"));
        expect(IllegalArgumentException.class, "tên đăng nhập sai quy tắc bị từ chối", () -> auth.createFirstAdmin("Ad min", "matkhau-dai-1"));
        Session admin = auth.createFirstAdmin("admin", "matkhau-dai-1");
        check(!auth.needsFirstAdmin() && admin.role == Session.Role.ADMIN, "tạo quản trị đầu tiên");
        expect(IllegalStateException.class, "không tạo được quản trị đầu tiên lần 2", () -> auth.createFirstAdmin("admin2", "matkhau-dai-2"));
        check(!new String(Files.readAllBytes(f), "UTF-8").contains("matkhau-dai-1"), "file không chứa mật khẩu rõ");

        auth.createUser(admin, "nv.lan", "matkhau-nv-01", Session.Role.STAFF);
        Session staff = auth.login("nv.lan", "matkhau-nv-01");
        check(staff.role == Session.Role.STAFF && staff.can(Session.Perm.ISSUE_CARD) && staff.can(Session.Perm.VERIFY_CARD), "nhân viên: phát hành + kiểm thẻ");
        check(!staff.can(Session.Perm.UNLOCK_CARD) && !staff.can(Session.Perm.MANAGE_USERS) && !staff.can(Session.Perm.TECH_VIEW), "nhân viên: không mở khóa/quản lý/xem dữ liệu mã hóa");
        expect(SecurityException.class, "nhân viên tạo tài khoản bị chặn", () -> auth.createUser(staff, "x.y.z", "matkhau-xx-01", Session.Role.STAFF));
        expect(SecurityException.class, "nhân viên lấy khóa két bị chặn", staff::vaultKey);
        expect(IllegalArgumentException.class, "sai mật khẩu bị từ chối", () -> auth.login("nv.lan", "sai-mat-khau"));
        expect(IllegalArgumentException.class, "tài khoản không tồn tại: cùng thông báo", () -> auth.login("khong.co", "x"));

        // niêm phong PUK: nhân viên chỉ cần khóa công khai; chỉ quản trị mở được
        String sealed = Vault.seal(Vault.decodePublic(users.vaultPublic()), "48213675");
        check(!sealed.contains("48213675"), "PUK được niêm phong, không còn dạng rõ");
        check(Vault.open(admin.vaultKey(), sealed).equals("48213675"), "quản trị mở được PUK");

        // quản trị thứ hai (mật khẩu khác) cũng mở được cùng két
        auth.createUser(admin, "qt.hai", "matkhau-qt-02", Session.Role.ADMIN);
        Session admin2 = auth.login("qt.hai", "matkhau-qt-02");
        check(Vault.open(admin2.vaultKey(), sealed).equals("48213675"), "quản trị thứ hai mở được PUK bằng mật khẩu của họ");

        // khóa nạp tiền gốc và đổi mật khẩu
        byte[] k = admin.topupKey("HN0126122200018");
        check(java.util.Arrays.equals(k, staff.topupKey("HN0126122200018")) && java.util.Arrays.equals(k, admin2.topupKey("HN0126122200018")), "mọi tài khoản mở ra cùng khóa nạp tiền");
        check(!java.util.Arrays.equals(k, admin.topupKey("HN0126122200026")), "mỗi thẻ một khóa nạp riêng");
        expect(IllegalArgumentException.class, "đổi mật khẩu: sai mật khẩu cũ bị từ chối", () -> auth.changePassword(staff, "sai-roi-nhe", "matkhau-nv-moi"));
        auth.changePassword(staff, "matkhau-nv-01", "matkhau-nv-moi");
        expect(IllegalArgumentException.class, "mật khẩu cũ hết dùng được", () -> auth.login("nv.lan", "matkhau-nv-01"));
        check(java.util.Arrays.equals(k, auth.login("nv.lan", "matkhau-nv-moi").topupKey("HN0126122200018")), "đổi mật khẩu xong vẫn mở được khóa nạp");
        expect(SecurityException.class, "nhân viên không đặt lại được mật khẩu người khác", () -> auth.resetPassword(staff, "admin", "matkhau-xx-01"));
        auth.resetPassword(admin, "nv.lan", "matkhau-nv-01");
        check(java.util.Arrays.equals(k, auth.login("nv.lan", "matkhau-nv-01").topupKey("HN0126122200018")), "quản trị đặt lại mật khẩu: tài khoản dùng lại được");
        auth.changePassword(admin2, "matkhau-qt-02", "matkhau-qt-03"); auth.changePassword(admin2, "matkhau-qt-03", "matkhau-qt-02");
        check(Vault.open(auth.login("qt.hai", "matkhau-qt-02").vaultKey(), sealed).equals("48213675"), "quản trị đổi mật khẩu xong vẫn mở được két");

        // khóa tài khoản
        expect(IllegalStateException.class, "không tự khóa mình", () -> auth.setActive(admin, "admin", false));
        auth.setActive(admin, "nv.lan", false);
        expect(IllegalArgumentException.class, "tài khoản bị khóa không đăng nhập được", () -> auth.login("nv.lan", "matkhau-nv-01"));
        auth.setActive(admin, "nv.lan", true);
        check(auth.login("nv.lan", "matkhau-nv-01") != null, "mở khóa xong đăng nhập lại được");
        auth.setActive(admin2, "admin", false);
        expect(IllegalStateException.class, "không khóa quản trị cuối cùng", () -> auth.setActive(admin2, "qt.hai", false));
        auth.setActive(admin2, "admin", true);

        // khóa tạm sau 5 lần sai
        for (int i = 0; i < 5; i++) try { auth.login("qt.hai", "sai"); } catch (IllegalArgumentException ignored) { }
        expect(IllegalStateException.class, "sai 5 lần: khóa tạm, mật khẩu đúng cũng bị từ chối", () -> auth.login("qt.hai", "matkhau-qt-02"));

        // file được nạp lại giữ nguyên
        UserStore again = new UserStore(f);
        check(again.count() == 3 && again.vaultPublic() != null, "nạp lại file: đủ 3 tài khoản và khóa két");
        System.out.println(n + " kiểm tra đạt");
    }
}
