import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import musicbox.*;

/**
 * Test tích hợp applet: PIN, hồ sơ AES, RSA, kênh mã hóa, ví, biên nhận, PUK. Cần thẻ MỚI (chưa phát hành).
 * Kết thúc với thẻ ở trạng thái KHÓA PUK. Chạy: scripts/test.bat (tự bật và tắt thẻ giả lập).
 * Tham số: số cổng thẻ giả lập (mặc định 9101), hoặc "pcsc" để dùng đầu đọc PC/SC (JCIDE đang chạy).
 */
public class CardFlowTest {
    static int passed = 0;

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAIL: " + what);
        passed++; System.out.println("  ok  " + what);
    }

    static final java.time.LocalDate DAY = java.time.LocalDate.of(2026, 12, 22);
    static final String ID = Profile.makeCardId("HN01", DAY, 1), ID2 = Profile.makeCardId("HN01", DAY, 2), ID3 = Profile.makeCardId("HN01", DAY, 3);
    static final byte[] KEY = new byte[16];
    static { new SecureRandom().nextBytes(KEY); }

    interface Call { void run() throws Exception; }

    static void expectSw(int sw, String what, Call c) throws Exception {
        try { c.run(); } catch (ApduException e) { check(e.sw == sw, what + String.format(" -> %04X", e.sw)); return; }
        throw new AssertionError("FAIL: " + what + " (không có lỗi, mong đợi " + Integer.toHexString(sw) + ")");
    }

    static void expectHostReject(String what, Call c) throws Exception {
        try { c.run(); } catch (IllegalArgumentException e) { check(true, what); return; }
        throw new AssertionError("FAIL: " + what + " (host không từ chối)");
    }

    static boolean contains(byte[] hay, byte[] needle) {
        outer: for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return true;
        }
        return false;
    }

    static void raw(CardTransport t, byte[] cmd) throws Exception {
        byte[] r = t.transmit(cmd);
        int sw = ((r[r.length - 2] & 0xFF) << 8) | (r[r.length - 1] & 0xFF);
        if (sw != 0x9000) throw new ApduException(sw);
    }

    public static void main(String[] a) throws Exception {
        CardTransport t = a.length > 0 && a[0].equals("pcsc") ? new PcscTransport(PcscTransport.readers().get(0))
                : new SocketTransport(a.length > 0 ? Integer.parseInt(a[0]) : SocketTransport.FIRST_PORT);
        Path trustFile = Paths.get("tests/out/trusted-test.properties");
        Files.deleteIfExists(trustFile);
        TrustStore trust = new TrustStore(trustFile);
        CardService s = new CardService(t, (n, c, r) -> System.out.println("      [" + n + "] " + c + " => " + r), trust);

        CardService.PinStatus st = s.pinStatus();
        check(!st.issued && st.triesLeft == 3, "thẻ mới: chưa phát hành, PIN còn 3 lần");
        expectSw(0x6985, "OPEN_CHANNEL khi thẻ chưa có khóa RSA bị từ chối", () -> raw(t, ApduCommands.openChannel(new byte[256], 0)));
        expectSw(0x6987, "INIT_CARD ngoài kênh mã hóa bị từ chối", () -> raw(t, ApduCommands.initCard(new Profile(ID, "A", "0912345678", DAY), "48213675", KEY)));
        expectSw(0x6985, "VERIFY_PIN khi chưa phát hành bị từ chối", () -> s.verifyPin("123456"));

        s.issue(ID, "Nguyễn Văn Ánh", "0912345678", "48213675", KEY);
        check(s.pinStatus().issued, "sau INIT_CARD: đã phát hành");
        check(s.pinStatus().mustChange, "thẻ mới phát hành: bắt buộc đổi PIN mặc định");
        expectSw(0x6985, "INIT_CARD lần 2 bị từ chối (không phát hành lại)", () -> s.issue(ID2, "Kẻ gian", "0900000000", "48213675", KEY));
        expectSw(0x6982, "GET_INFO khi chưa nhập PIN bị từ chối", s::readProfile);

        expectSw(0x63C2, "PIN sai lần 1 -> còn 2", () -> s.verifyPin("000000"));
        expectSw(0x63C1, "PIN sai lần 2 -> còn 1", () -> s.verifyPin("111111"));
        s.verifyPin(ApduCommands.DEFAULT_PIN);
        check(s.pinStatus().triesLeft == 3, "PIN mặc định đúng đặt lại số lần thử về 3");
        expectSw(0x6986, "PIN mặc định: GET_INFO bị chặn tới khi đổi PIN", s::readProfile);
        expectSw(0x6986, "PIN mặc định: UPDATE_INFO bị chặn tới khi đổi PIN", () -> s.updateProfile("Ai đó", "0900000000"));

        expectSw(0x63C2, "CHANGE_PIN với PIN cũ sai bị tính lần thử", () -> s.changePin("000000", "482916"));
        s.verifyPin(ApduCommands.DEFAULT_PIN);
        for (String weak : new String[] {"123456", "000000", "111111", "654321", "234567", "123456"})
            expectHostReject("PIN yếu " + weak + " bị host từ chối", () -> s.changePin(ApduCommands.DEFAULT_PIN, weak));
        // applet cũng phải tự chặn (không tin host): gửi thẳng APDU
        for (String weak : new String[] {"123456", "000000", "999999", "987654", "345678"})
            expectSw(0x6A80, "applet chặn PIN yếu " + weak, () -> s.secure("CHANGE_PIN", ApduCommands.changePin(ApduCommands.DEFAULT_PIN, weak)));
        check(s.pinStatus().mustChange, "đổi PIN yếu thất bại: vẫn bị bắt đổi");
        s.changePin(ApduCommands.DEFAULT_PIN, "482916");
        check(!s.pinStatus().mustChange, "đổi PIN thành công: hết bắt buộc đổi");
        expectSw(0x6982, "sau khi đổi PIN phải xác thực lại", s::readProfile);
        expectSw(0x63C2, "PIN mặc định không còn dùng được", () -> s.verifyPin(ApduCommands.DEFAULT_PIN));
        s.verifyPin("482916");

        Profile p = s.readProfile();
        check(p.memberId.equals(ID) && p.name.equals("Nguyễn Văn Ánh") && p.phone.equals("0912345678"),
              "đọc lại hồ sơ khớp, tiếng Việt có dấu nguyên vẹn");
        s.updateProfile("Trần Thị Bích", "0987654321");
        p = s.readProfile();
        check(p.name.equals("Trần Thị Bích") && p.phone.equals("0987654321") && p.memberId.equals(ID),
              "UPDATE_INFO đổi tên/SĐT, giữ nguyên mã thẻ");
        expectHostReject("UPDATE_INFO: SĐT sai bị host từ chối", () -> s.updateProfile("Trần Thị Bích", "+++"));
        expectSw(0x6A80, "applet chặn SĐT sai (gửi thẳng APDU)", () -> s.secure("UPDATE_INFO", ApduCommands.updateInfo("Trần Thị Bích", "0212345678")));
        expectSw(0x6A80, "applet chặn SĐT chứa chữ (gửi thẳng APDU)", () -> s.secure("UPDATE_INFO", ApduCommands.updateInfo("Trần Thị Bích", "09a2345678")));
        check(s.readProfile().phone.equals("0987654321"), "SĐT cũ còn nguyên sau các lần ghi sai");

        // ===== P2: AES =====
        check(trust.has(ID), "phát hành đã đăng ký khóa công khai vào danh sách tin cậy");
        check(s.cardId().equals(ID), "GET_CARD_ID đọc được mã thẻ khi chưa nhập PIN");
        byte[] e1 = s.encryptedData();
        check(e1.length == 96, "IV + ciphertext dài 96 byte");
        check(!contains(e1, "0987654321".getBytes("US-ASCII")) && !contains(e1, "Trần".getBytes("UTF-8")) && !contains(e1, ID.getBytes("US-ASCII")),
              "EEPROM không chứa SĐT/tên/mã thẻ dạng rõ");
        s.updateProfile("Trần Thị Bích", "0987654321"); // cùng bản rõ ghi lại lần nữa
        byte[] e2 = s.encryptedData();
        check(!Arrays.equals(Arrays.copyOfRange(e1, 0, 16), Arrays.copyOfRange(e2, 0, 16)), "ghi lại cùng dữ liệu: IV khác");
        check(!Arrays.equals(Arrays.copyOfRange(e1, 16, 96), Arrays.copyOfRange(e2, 16, 96)), "ghi lại cùng dữ liệu: ciphertext khác");
        check(s.readProfile().name.equals("Trần Thị Bích") && s.readProfile().memberId.equals(ID), "giải mã đúng sau khi ghi lại");
        String longName = "Nguyễn Thị Hồng Nhung Phương"; // gần giới hạn 48 byte
        s.updateProfile(longName, "+84 912 345 678");
        check(s.readProfile().name.equals(longName) && s.readProfile().phone.equals("0912345678"), "tên dài đúng; SĐT +84 được chuẩn hóa về 0912345678");
        s.updateProfile("Trần Thị Bích", "0987654321");

        // ===== P3: RSA =====
        try { s.issue(ID, "Trùng mã", "0900000000", "48213675", KEY); throw new AssertionError("FAIL: phát hành trùng mã không bị chặn"); }
        catch (IllegalStateException e) { check(true, "host chặn mã thẻ đã đăng ký trước khi gửi INIT_CARD"); }
        check(s.publicKey().equals(trust.get(ID)), "khóa công khai trên thẻ khớp khóa đã đăng ký");
        CardService.AuthResult ar = s.authenticateCard(false);
        check(ar.ok && ar.signature.length == 256, "xác thực RSA thẻ thật: " + ar.message);
        check(!s.authenticateCard(true).ok, "chữ ký bị sửa 1 bit: bị từ chối");
        byte[] n1 = new byte[32], n2 = new byte[32]; new SecureRandom().nextBytes(n1); new SecureRandom().nextBytes(n2);
        byte[] sig1 = s.signChallenge(n1);
        check(CardService.verify(trust.get(ID), n1, sig1), "chữ ký đúng với nonce đã ký");
        check(!CardService.verify(trust.get(ID), n2, sig1), "chữ ký cũ không dùng được với nonce mới (replay)");
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048);
        check(!CardService.verify(g.generateKeyPair().getPublic(), n1, sig1), "khóa công khai khác: từ chối");
        TrustStore empty = new TrustStore(Paths.get("tests/out/empty-trust.properties"));
        CardService s3 = new CardService(t, null, empty);
        check(!s3.authenticateCard(false).ok, "thẻ chưa đăng ký khóa: không tin cậy");
        expectSw(0x6985, "GENERATE_RSA_KEY lần 2 bị từ chối (đã có khóa)", () -> raw(t, ApduCommands.generateRsaKey()));
        new CardService(t, null, trust); // chọn lại applet = phiên mới
        expectSw(0x6985, "GENERATE_RSA_KEY ở phiên chọn lại applet bị từ chối", () -> raw(t, ApduCommands.generateRsaKey()));
        expectSw(0x6700, "SIGN_CHALLENGE sai độ dài nonce bị từ chối", () -> raw(t, ApduCommands.signChallenge(new byte[5])));

        // ===== P4c: kênh mã hóa =====
        for (byte[] cmd : new byte[][] {ApduCommands.verifyPin("482916"), ApduCommands.getInfo(), ApduCommands.changePin("482916", "246810"),
                ApduCommands.updateInfo("X", "0912345678"), ApduCommands.unblockPin("48213675"), ApduCommands.getWallet(), ApduCommands.getHistory()})
            expectSw(0x6987, String.format("lệnh %02X gửi dạng rõ bị từ chối", cmd[1]), () -> raw(t, cmd));
        java.util.List<String> seen = new java.util.ArrayList<>();
        byte[][] last = new byte[1][];
        CardTransport tap = new CardTransport() {   // nghe lén đường truyền
            public byte[] transmit(byte[] c) throws java.io.IOException { byte[] r = t.transmit(c); if ((c[0] & 0xFF) == 0x84) last[0] = c; seen.add(new String(c, java.nio.charset.StandardCharsets.UTF_8) + new String(r, java.nio.charset.StandardCharsets.UTF_8)); return r; }
            public void close() { }
        };
        CardService c1 = new CardService(tap, null, trust);
        c1.verifyPin("482916");
        check(c1.readProfile().name.equals("Trần Thị Bích"), "mở kênh rồi đọc hồ sơ đúng");
        boolean leak = false; for (String x : seen) leak |= x.contains("482916") || x.contains("Bích") || x.contains("0987654321");
        check(!leak, "nghe lén đường truyền: không thấy PIN, tên, SĐT dạng rõ");
        expectSw(0x6988, "gửi lại nguyên gói lệnh cũ (replay) bị từ chối", () -> raw(t, last[0]));
        expectSw(0x6987, "sau khi sai MAC thẻ đóng kênh", c1::readProfile);
        c1.verifyPin("482916");
        c1.readProfile(); byte[] bad = last[0].clone(); bad[bad.length - 2] ^= 1;
        expectSw(0x6988, "gói bị sửa 1 bit bị từ chối", () -> raw(t, bad));
        byte[] junk = new byte[256]; new SecureRandom().nextBytes(junk); junk[0] = 0;
        raw(t, ApduCommands.openChannel(junk, 0));
        raw(t, ApduCommands.openChannel(junk, 1));   // thẻ không báo lỗi để không lộ gói sai định dạng, nhưng kênh không dùng được
        expectSw(0x6988, "gói RSA giả: kênh mở ra không dùng được", () -> raw(t, last[0]));
        expectSw(0x6985, "gửi nửa sau mà không có nửa đầu bị từ chối", () -> raw(t, ApduCommands.openChannel(junk, 1)));

        // ===== P6a: ví =====
        CardService w = new CardService(t, null, trust);
        java.time.LocalDateTime at = java.time.LocalDateTime.of(2026, 12, 22, 20, 15);
        expectSw(0x6982, "xem ví khi chưa nhập PIN bị từ chối", w::wallet);
        w.verifyPin("482916");
        check(w.wallet().balance == 0 && w.wallet().counter == 0 && w.history().isEmpty(), "ví mới: số dư 0, chưa có giao dịch");
        expectSw(0x6A83, "chưa có giao dịch thì chưa có biên nhận", w::receipt);
        expectSw(0x6A90, "trả tiền khi số dư 0 bị từ chối", () -> w.pay(1, 60_000, at));
        byte[] wrongKey = new byte[16];
        expectSw(0x6A91, "nạp tiền bằng khóa sai bị từ chối (khách biết PIN cũng không tự nạp được)", () -> w.topup(wrongKey, Wallet.TOPUP, 1, 100_000, 0, at));
        check(w.wallet().balance == 0, "nạp sai khóa: số dư không đổi");
        Wallet v = w.topup(KEY, Wallet.TOPUP, 1, 500_000, 0, at);
        check(v.balance == 500_000 && v.counter == 1 && v.points == 0, "nạp 500.000đ: số dư đúng, không được điểm");
        expectSw(0x6A92, "gửi lại lệnh nạp cũ bị từ chối", () -> w.topup(KEY, Wallet.TOPUP, 1, 500_000, 0, at));
        expectSw(0x6A84, "nạp 0đ bị từ chối", () -> w.topup(KEY, Wallet.TOPUP, 2, 0, 0, at));
        expectSw(0x6A84, "nạp quá 5.000.000đ bị từ chối", () -> w.topup(KEY, Wallet.TOPUP, 2, 5_000_001, 0, at));
        expectSw(0x6A80, "nạp thường kèm điểm bị từ chối", () -> w.topup(KEY, Wallet.TOPUP, 2, 1_000, 5, at));
        expectSw(0x6A84, "trả 0đ bị từ chối", () -> w.pay(2, 0, at));
        expectSw(0x6A92, "trả tiền sai số thứ tự bị từ chối", () -> w.pay(3, 60_000, at));
        v = w.pay(2, 69_000, at);
        check(v.balance == 431_000 && v.points == 6 && v.counter == 2, "trả 69.000đ: trừ đúng, được 6 điểm");
        expectSw(0x6A90, "trả nhiều hơn số dư 1.000đ bị từ chối", () -> w.pay(3, 432_000, at));
        v = w.pay(3, 431_000, at);
        check(v.balance == 0 && v.points == 49, "trả vừa hết số dư");
        Wallet.Entry e0 = w.history().get(0);
        byte[] rc = w.receipt();
        check(CardService.verifyReceipt(trust.get(ID), ID, e0.raw(), rc), "biên nhận do thẻ ký hợp lệ");
        byte[] forged = e0.raw(); forged[6] ^= 1;
        check(!CardService.verifyReceipt(trust.get(ID), ID, forged, rc), "sửa số tiền trên biên nhận: chữ ký không còn hợp lệ");
        w.topup(KEY, Wallet.TOPUP, 4, 5_000_000, 0, at); w.topup(KEY, Wallet.TOPUP, 5, 4_999_000, 0, at);
        expectSw(0x6A84, "nạp làm số dư vượt 10.000.000đ bị từ chối", () -> w.topup(KEY, Wallet.TOPUP, 6, 2_000, 0, at));
        check(w.topup(KEY, Wallet.TOPUP, 6, 1_000, 0, at).balance == 10_000_000, "số dư đạt đúng mức tối đa 10.000.000đ");
        v = w.pay(7, 5_000_000, at); check(v.points == 549 && v.balance == 5_000_000, "trả 5.000.000đ: thêm 500 điểm");
        v = w.topup(KEY, Wallet.TRANSFER, 8, 0, 120, at); check(v.points == 669 && v.balance == 5_000_000, "chuyển điểm từ thẻ cũ");
        for (int i = 9; i <= 12; i++) w.pay(i, 1_000 * i, at);
        java.util.List<Wallet.Entry> h = w.history();
        check(h.size() == 10 && h.get(0).counter == 12 && h.get(9).counter == 3, "nhật ký vòng: giữ 10 giao dịch mới nhất, mới trước cũ sau");
        check(h.get(0).amount == 12_000 && h.get(0).type == Wallet.PAY && h.get(0).at.equals(at) && h.get(0).balanceAfter == w.wallet().balance, "bản ghi nhật ký đúng số tiền, thời gian, số dư sau");
        w.setFavorites(Arrays.asList(3, 300, 12));
        check(w.favorites().equals(Arrays.asList(3, 300, 12)), "ghi và đọc bài hát yêu thích");
        long before = w.wallet().balance;
        CardService w2 = new CardService(t, null, trust); w2.verifyPin("482916");
        check(w2.wallet().balance == before && w2.wallet().counter == 12, "rút/cắm lại thẻ: số dư còn nguyên");

        // chọn lại applet (rút/cắm lại thẻ) phải mất trạng thái đã xác thực
        CardService s2 = new CardService(t, null, trust);
        expectSw(0x6982, "chọn lại applet: mất trạng thái đã xác thực PIN", s2::readProfile);

        expectSw(0x63C2, "khóa: sai lần 1", () -> s2.verifyPin("000001"));
        expectSw(0x63C1, "khóa: sai lần 2", () -> s2.verifyPin("000002"));
        expectSw(0x6983, "khóa: sai lần 3 -> PIN bị khóa", () -> s2.verifyPin("000003"));
        expectSw(0x6983, "PIN đúng cũng bị từ chối khi đã khóa", () -> s2.verifyPin("482916"));
        expectSw(0x6983, "CHANGE_PIN không vượt được khóa", () -> s2.changePin("482916", "246810"));
        expectSw(0x6982, "vẫn không đọc được hồ sơ khi khóa", s2::readProfile);
        expectSw(0x6985, "INIT_CARD không dùng để vượt khóa", () -> s2.issue(ID3, "Kẻ gian", "0900000000", "48213675", KEY));
        check(s2.pinStatus().triesLeft == 0, "GET_PIN_TRIES báo 0 lần");

        // ===== Mở khóa bằng PUK (chỉ quản trị) =====
        Path usersFile = Paths.get("tests/out/auth-flow.properties"); Files.deleteIfExists(usersFile);
        UserStore users = new UserStore(usersFile);
        AuthService auth = new AuthService(users);
        Session admin = auth.createFirstAdmin("admin", "matkhau-dai-1");
        auth.createUser(admin, "nv.lan", "matkhau-nv-01", Session.Role.STAFF);
        Session staff = auth.login("nv.lan", "matkhau-nv-01");
        users.putSealedPuk(ID, Vault.seal(Vault.decodePublic(users.vaultPublic()), "48213675")); // như lúc phát hành
        expectSw(0x63D4, "PUK sai lần 1 -> còn 4", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("00000000")));
        check(s2.pinStatus().triesLeft == 0, "PUK sai không mở khóa PIN");
        try { s2.unlock(staff, users); throw new AssertionError("FAIL: nhân viên mở khóa được thẻ"); }
        catch (SecurityException e) { check(true, "nhân viên không có quyền mở khóa thẻ (bị chặn trước khi gửi APDU)"); }
        check(s2.pinStatus().triesLeft == 0, "sau khi nhân viên bị chặn: thẻ vẫn khóa");
        s2.unlock(admin, users);
        check(s2.pinStatus().triesLeft == 3 && s2.pinStatus().mustChange, "quản trị mở khóa: PIN còn 3 lần, bắt buộc đổi PIN");
        expectSw(0x63C2, "PIN cũ của khách không còn dùng được sau khi mở khóa", () -> s2.verifyPin("482916"));
        s2.verifyPin(ApduCommands.DEFAULT_PIN);
        expectSw(0x6986, "sau mở khóa: chưa đổi PIN thì chưa đọc được hồ sơ", s2::readProfile);
        s2.changePin(ApduCommands.DEFAULT_PIN, "590317");
        s2.verifyPin("590317");
        check(s2.readProfile().memberId.equals(ID) && s2.wallet().counter == 12, "khách đặt PIN mới: dùng lại thẻ, hồ sơ và ví còn nguyên");
        // PUK sai liên tiếp thì PUK bị khóa vĩnh viễn (làm cuối cùng)
        expectSw(0x63D4, "PUK sai: còn 4", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("00000001")));
        expectSw(0x63D3, "PUK sai: còn 3", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("00000002")));
        expectSw(0x63D2, "PUK sai: còn 2", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("00000003")));
        expectSw(0x63D1, "PUK sai: còn 1", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("00000004")));
        expectSw(0x6984, "PUK sai lần 5: PUK bị khóa", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("00000005")));
        expectSw(0x6984, "PUK đúng cũng bị từ chối khi đã khóa", () -> s2.secure("UNBLOCK_PIN", ApduCommands.unblockPin("48213675")));

        t.close();
        System.out.println("\nTẤT CẢ " + passed + " KIỂM TRA ĐẠT");
    }
}
