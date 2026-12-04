import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import musicbox.*;

/**
 * Test tích hợp P1-P3 (PIN, hồ sơ, AES, RSA) trên thẻ THẬT (simulator JCIDE qua PC/SC). Cần thẻ MỚI (chưa phát hành):
 * khởi động lại simulator trước mỗi lần chạy. Kết thúc với thẻ ở trạng thái KHÓA PIN.
 * Chạy: scripts/test.sh
 */
public class CardFlowTest {
    static int passed = 0;

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAIL: " + what);
        passed++; System.out.println("  ok  " + what);
    }

    interface Call { void run() throws Exception; }

    static void expectSw(int sw, String what, Call c) throws Exception {
        try { c.run(); } catch (ApduException e) { check(e.sw == sw, what + String.format(" -> %04X", e.sw)); return; }
        throw new AssertionError("FAIL: " + what + " (không có lỗi, mong đợi " + Integer.toHexString(sw) + ")");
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
        String reader = PcscTransport.readers().get(0);
        CardTransport t = new PcscTransport(reader);
        Path trustFile = Paths.get("tests/out/trusted-test.properties");
        Files.deleteIfExists(trustFile);
        TrustStore trust = new TrustStore(trustFile);
        CardService s = new CardService(t, (n, c, r) -> System.out.println("      [" + n + "] " + c + " => " + r), trust);

        CardService.PinStatus st = s.pinStatus();
        check(!st.issued && st.triesLeft == 3, "thẻ mới: chưa phát hành, PIN còn 3 lần");
        expectSw(0x6985, "VERIFY_PIN khi chưa phát hành bị từ chối", () -> s.verifyPin("123456"));

        s.issue("123456", "MB000001", "Nguyễn Văn Ánh", "0912345678");
        check(s.pinStatus().issued, "sau INIT_CARD: đã phát hành");
        expectSw(0x6985, "INIT_CARD lần 2 bị từ chối (không phát hành lại)", () -> s.issue("999999", "MB000002", "Kẻ gian", "0900000000"));
        expectSw(0x6982, "GET_INFO khi chưa nhập PIN bị từ chối", s::readProfile);

        expectSw(0x63C2, "PIN sai lần 1 -> còn 2", () -> s.verifyPin("000000"));
        expectSw(0x63C1, "PIN sai lần 2 -> còn 1", () -> s.verifyPin("111111"));
        s.verifyPin("123456");
        check(s.pinStatus().triesLeft == 3, "PIN đúng đặt lại số lần thử về 3");

        Profile p = s.readProfile();
        check(p.memberId.equals("MB000001") && p.name.equals("Nguyễn Văn Ánh") && p.phone.equals("0912345678"),
              "đọc lại hồ sơ khớp, tiếng Việt có dấu nguyên vẹn");
        s.updateProfile("Trần Thị Bích", "0987654321");
        p = s.readProfile();
        check(p.name.equals("Trần Thị Bích") && p.phone.equals("0987654321") && p.memberId.equals("MB000001"),
              "UPDATE_INFO đổi tên/SĐT, giữ nguyên mã thẻ");

        expectSw(0x63C2, "CHANGE_PIN với PIN cũ sai bị tính lần thử", () -> s.changePin("000000", "654321"));
        s.changePin("123456", "654321");
        expectSw(0x6982, "sau khi đổi PIN phải xác thực lại", s::readProfile);
        expectSw(0x63C2, "PIN cũ không còn dùng được", () -> s.verifyPin("123456"));
        s.verifyPin("654321");
        check(s.readProfile().name.equals("Trần Thị Bích"), "PIN mới hoạt động, dữ liệu còn nguyên");


        // ===== P2: AES =====
        check(trust.has("MB000001"), "phát hành đã đăng ký khóa công khai vào danh sách tin cậy");
        check(s.cardId().equals("MB000001"), "GET_CARD_ID đọc được mã thẻ khi chưa nhập PIN");
        byte[] e1 = s.encryptedData();
        check(e1.length == 96, "IV + ciphertext dài 96 byte");
        check(!contains(e1, "0987654321".getBytes("US-ASCII")) && !contains(e1, "Trần".getBytes("UTF-8")) && !contains(e1, "MB000001".getBytes("US-ASCII")),
              "EEPROM không chứa SĐT/tên/mã thẻ dạng rõ");
        s.updateProfile("Trần Thị Bích", "0987654321"); // cùng bản rõ ghi lại lần nữa
        byte[] e2 = s.encryptedData();
        check(!Arrays.equals(Arrays.copyOfRange(e1, 0, 16), Arrays.copyOfRange(e2, 0, 16)), "ghi lại cùng dữ liệu: IV khác");
        check(!Arrays.equals(Arrays.copyOfRange(e1, 16, 96), Arrays.copyOfRange(e2, 16, 96)), "ghi lại cùng dữ liệu: ciphertext khác");
        check(s.readProfile().name.equals("Trần Thị Bích") && s.readProfile().memberId.equals("MB000001"), "giải mã đúng sau khi ghi lại");
        String longName = "Nguyễn Thị Hồng Nhung Phương"; // gần giới hạn 48 byte
        s.updateProfile(longName, "+84912345678");
        check(s.readProfile().name.equals(longName) && s.readProfile().phone.equals("+84912345678"), "tên dài và SĐT +84 khứ hồi đúng");
        s.updateProfile("Trần Thị Bích", "0987654321");

        // ===== P3: RSA =====
        try { s.issue("123456", "MB000001", "Trùng mã", "0900000000"); throw new AssertionError("FAIL: phát hành trùng mã không bị chặn"); }
        catch (IllegalStateException e) { check(true, "host chặn mã thẻ đã đăng ký trước khi gửi INIT_CARD"); }
        check(s.publicKey().equals(trust.get("MB000001")), "khóa công khai trên thẻ khớp khóa đã đăng ký");
        CardService.AuthResult ar = s.authenticateCard(false);
        check(ar.ok && ar.signature.length == 256, "xác thực RSA thẻ thật: " + ar.message);
        check(!s.authenticateCard(true).ok, "chữ ký bị sửa 1 bit: bị từ chối");
        byte[] n1 = new byte[32], n2 = new byte[32]; new SecureRandom().nextBytes(n1); new SecureRandom().nextBytes(n2);
        byte[] sig1 = s.signChallenge(n1);
        check(CardService.verify(trust.get("MB000001"), n1, sig1), "chữ ký đúng với nonce đã ký");
        check(!CardService.verify(trust.get("MB000001"), n2, sig1), "chữ ký cũ không dùng được với nonce mới (replay)");
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048);
        check(!CardService.verify(g.generateKeyPair().getPublic(), n1, sig1), "khóa công khai khác: từ chối");
        TrustStore empty = new TrustStore(Paths.get("tests/out/empty-trust.properties"));
        CardService s3 = new CardService(t, null, empty);
        check(!s3.authenticateCard(false).ok, "thẻ chưa đăng ký khóa: không tin cậy");
        expectSw(0x6985, "GENERATE_RSA_KEY lần 2 bị từ chối (đã có khóa)", () -> raw(t, ApduCommands.generateRsaKey()));
        new CardService(t, null, trust); // chọn lại applet = phiên mới
        expectSw(0x6985, "GENERATE_RSA_KEY ở phiên chọn lại applet bị từ chối", () -> raw(t, ApduCommands.generateRsaKey()));
        expectSw(0x6700, "SIGN_CHALLENGE sai độ dài nonce bị từ chối", () -> raw(t, ApduCommands.signChallenge(new byte[5])));

        // chọn lại applet (rút/cắm lại thẻ) phải mất trạng thái đã xác thực
        CardService s2 = new CardService(t, null, trust);
        expectSw(0x6982, "chọn lại applet: mất trạng thái đã xác thực PIN", s2::readProfile);

        expectSw(0x63C2, "khóa: sai lần 1", () -> s2.verifyPin("000001"));
        expectSw(0x63C1, "khóa: sai lần 2", () -> s2.verifyPin("000002"));
        expectSw(0x6983, "khóa: sai lần 3 -> PIN bị khóa", () -> s2.verifyPin("000003"));
        expectSw(0x6983, "PIN đúng cũng bị từ chối khi đã khóa", () -> s2.verifyPin("654321"));
        expectSw(0x6983, "CHANGE_PIN không vượt được khóa", () -> s2.changePin("654321", "111111"));
        expectSw(0x6982, "vẫn không đọc được hồ sơ khi khóa", s2::readProfile);
        expectSw(0x6985, "INIT_CARD không dùng để vượt khóa", () -> s2.issue("111111", "MB000003", "Kẻ gian", "0900000000"));
        check(s2.pinStatus().triesLeft == 0, "GET_PIN_TRIES báo 0 lần");

        t.close();
        System.out.println("\nTẤT CẢ " + passed + " KIỂM TRA ĐẠT");
    }
}
