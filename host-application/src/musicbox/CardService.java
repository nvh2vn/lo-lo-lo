package musicbox;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Nghiệp vụ thẻ: gọi ApduCommands, gửi qua CardTransport (dữ liệu nhạy cảm đi trong SecureChannel), đổi status word thành ngoại lệ.
 * Mỗi thẻ đang cắm có một CardService riêng: kênh mã hóa và trạng thái PIN không lẫn giữa các thẻ. */
public final class CardService {
    /** Nhận mọi APDU đã gửi/nhận để hiện lên bảng log (lệnh nhạy cảm chỉ thấy bản mã). */
    public interface ApduListener { void onApdu(String name, String command, String response); }

    public static final class PinStatus {
        public final int triesLeft, maxTries; public final boolean issued, mustChange;
        PinStatus(int t, int m, boolean i, boolean c) { triesLeft = t; maxTries = m; issued = i; mustChange = c; }
    }

    /** Kết quả một lần xác thực thẻ bằng RSA (hiện trên màn hình kỹ thuật). */
    public static final class AuthResult {
        public final boolean ok; public final String cardId, message; public final byte[] nonce, signature;
        AuthResult(boolean ok, String cardId, String message, byte[] nonce, byte[] signature) {
            this.ok = ok; this.cardId = cardId; this.message = message; this.nonce = nonce; this.signature = signature;
        }
    }

    /** Thẻ ký SHA-256(AUTH_TAG || nonce); phải trùng AUTH_TAG trong applet. */
    private static final byte[] AUTH_TAG = "MBOXAUTH".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] TOPUP_TAG = "MBOXTOPU".getBytes(StandardCharsets.US_ASCII), RECEIPT_TAG = "MBOXRCPT".getBytes(StandardCharsets.US_ASCII);
    private static final SecureRandom RNG = new SecureRandom();

    private final CardTransport transport;
    private final ApduListener listener;
    private final TrustStore trust;
    private SecureChannel channel;
    private boolean pinOk;

    public CardService(CardTransport transport, ApduListener listener, TrustStore trust) throws IOException, ApduException {
        this.transport = transport; this.listener = listener; this.trust = trust;
        send("SELECT applet", ApduCommands.select());
    }

    public PinStatus pinStatus() throws IOException, ApduException {
        byte[] d = send("GET_PIN_TRIES", ApduCommands.getPinTries());
        return new PinStatus(d[0], d[1], d[2] == 1, d.length > 3 && d[3] == 1);
    }

    /**
     * Phát hành thẻ trống: sinh cặp khóa RSA trên thẻ -> đọc khóa công khai -> mở kênh mã hóa -> INIT_CARD trong kênh
     * -> đăng ký khóa công khai. PIN do applet đặt sẵn (ApduCommands.DEFAULT_PIN), khách phải đổi ở lần dùng đầu.
     */
    public void issue(String memberId, String name, String phone, String puk, byte[] topupKey) throws IOException, ApduException {
        String err = Profile.validate(memberId, name, phone);
        if (err != null) throw new IllegalArgumentException(err);
        // kiểm tra TRƯỚC khi ghi thẻ: nếu để register() từ chối sau INIT_CARD thì thẻ bị phát hành dở
        if (trust.has(memberId)) throw new IllegalStateException("Mã thẻ " + memberId + " đã được dùng. Hãy tạo mã mới.");
        Profile p = new Profile(memberId, name, Profile.normalizePhone(phone), LocalDate.now());
        send("GENERATE_RSA_KEY", ApduCommands.generateRsaKey());
        PublicKey key = publicKey();
        openChannel(key);
        secure("INIT_CARD (phát hành)", ApduCommands.initCard(p, puk, topupKey));
        trust.register(memberId, key);
    }

    /** Mở kênh mã hóa với khóa công khai cho trước. */
    private void openChannel(PublicKey key) throws IOException, ApduException {
        channel = null; pinOk = false;
        SecureChannel ch = new SecureChannel();
        byte[] rsa = ch.encryptedSecret(key);
        send("OPEN_CHANNEL (nửa đầu, mã hóa RSA)", ApduCommands.openChannel(rsa, 0));
        byte[] resp = send("OPEN_CHANNEL (nửa sau, mã hóa RSA)", ApduCommands.openChannel(rsa, 1));
        if (!ch.accept(resp)) throw new IOException("Thẻ không chứng minh được khóa riêng RSA: không mở kênh mã hóa.");
        channel = ch;
    }

    /** Thẻ đã phát hành: xác thực bằng khóa ĐÃ ĐĂNG KÝ rồi mới mở kênh (không lấy khóa từ thẻ, tránh thẻ giả). */
    public void ensureChannel() throws IOException, ApduException {
        if (channel != null) return;
        AuthResult r = authenticateCard(false);
        if (!r.ok) throw new IllegalStateException(r.message);
        openChannel(trust.get(r.cardId));
    }

    public boolean channelOpen() { return channel != null; }

    /** Khách đã nhập đúng PIN trong phiên kết nối này. */
    public boolean pinVerified() { return pinOk; }

    /** Mã thẻ 15 ký tự; không cần PIN. */
    public String cardId() throws IOException, ApduException {
        return new String(send("GET_CARD_ID", ApduCommands.getCardId()), StandardCharsets.US_ASCII);
    }

    /** IV (16 byte) + ciphertext (80 byte) của hồ sơ; chỉ bản demo của applet. */
    public byte[] encryptedData() throws IOException, ApduException {
        return send("GET_ENCRYPTED_DATA", ApduCommands.getEncryptedData());
    }

    public PublicKey publicKey() throws IOException, ApduException {
        BigInteger mod = new BigInteger(1, send("GET_PUBLIC_KEY (modulus)", ApduCommands.getPublicKey(false)));
        BigInteger exp = new BigInteger(1, send("GET_PUBLIC_KEY (exponent)", ApduCommands.getPublicKey(true)));
        try { return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(mod, exp)); }
        catch (GeneralSecurityException e) { throw new IOException("Khóa công khai từ thẻ không hợp lệ", e); }
    }

    public byte[] signChallenge(byte[] nonce) throws IOException, ApduException {
        return send("SIGN_CHALLENGE", ApduCommands.signChallenge(nonce));
    }

    /**
     * Xác thực thẻ: nonce ngẫu nhiên 32 byte -> thẻ ký -> kiểm bằng khóa công khai ĐÃ ĐĂNG KÝ lúc phát hành
     * (không lấy khóa từ thẻ lúc này). tamper=true: lật 1 bit chữ ký để mô phỏng thẻ giả.
     */
    public AuthResult authenticateCard(boolean tamper) throws IOException, ApduException {
        String id = cardId();
        PublicKey key = trust.get(id);
        if (key == null) return new AuthResult(false, id, "Thẻ " + id + " chưa được đăng ký khóa công khai: không tin cậy.", null, null);
        byte[] nonce = new byte[32]; RNG.nextBytes(nonce);
        byte[] sig = signChallenge(nonce);
        if (tamper) sig[sig.length - 1] ^= 0x01;
        boolean ok = verify(key, nonce, sig);
        return new AuthResult(ok, id, ok ? "Chữ ký hợp lệ: đây là thẻ thật." : "Chữ ký KHÔNG hợp lệ: từ chối thẻ.", nonce, sig);
    }

    public static boolean verify(PublicKey key, byte[] nonce, byte[] sig) { return verify(key, AUTH_TAG, sig, nonce); }

    private static boolean verify(PublicKey key, byte[] first, byte[] sig, byte[] rest) {
        try {
            Signature v = Signature.getInstance("SHA256withRSA");
            v.initVerify(key);
            v.update(first); v.update(rest);
            return v.verify(sig);
        } catch (GeneralSecurityException e) { return false; }
    }

    public void verifyPin(String pin) throws IOException, ApduException {
        pinOk = false;
        secure("VERIFY_PIN", ApduCommands.verifyPin(pin));
        pinOk = true;
    }

    public void changePin(String oldPin, String newPin) throws IOException, ApduException {
        String weak = Profile.weakPinReason(oldPin, newPin);
        if (weak != null) throw new IllegalArgumentException(weak);
        byte[] cmd = ApduCommands.changePin(oldPin, newPin);
        pinOk = false;
        secure("CHANGE_PIN", cmd);
    }

    /**
     * Mở khóa thẻ (chỉ quản trị): lấy PUK đã niêm phong của thẻ này trong kho, mở bằng khóa riêng của két
     * (chỉ có trong phiên quản trị), gửi UNBLOCK_PIN. Thẻ về PIN mặc định và khách phải đặt lại PIN.
     */
    public void unlock(Session by, UserStore users) throws IOException, ApduException {
        by.require(Session.Perm.UNLOCK_CARD);
        String id = cardId();
        String sealed = users.sealedPuk(id);
        if (sealed == null) throw new IllegalStateException("Không có PUK của thẻ " + id + " trong hệ thống (thẻ phát hành ở máy khác?).");
        String puk;
        try { puk = Vault.open(by.vaultKey(), sealed); }
        catch (GeneralSecurityException e) { throw new IllegalStateException("Không giải mã được PUK của thẻ " + id + ".", e); }
        pinOk = false;
        secure("UNBLOCK_PIN (mở khóa)", ApduCommands.unblockPin(puk));
    }

    public Profile readProfile() throws IOException, ApduException {
        return Profile.fromBytes(secure("GET_INFO", ApduCommands.getInfo()));
    }

    public void updateProfile(String name, String phone) throws IOException, ApduException {
        String err = Profile.validateInfo(name, phone);
        if (err != null) throw new IllegalArgumentException(err);
        secure("UPDATE_INFO", ApduCommands.updateInfo(name, Profile.normalizePhone(phone)));
    }

    // ---------- Ví ----------
    public Wallet wallet() throws IOException, ApduException { return new Wallet(secure("GET_WALLET", ApduCommands.getWallet())); }

    /** Tối đa 10 giao dịch gần nhất trên thẻ, mới nhất trước. */
    public List<Wallet.Entry> history() throws IOException, ApduException { return Wallet.entries(secure("GET_HISTORY", ApduCommands.getHistory())); }

    /** Cộng tiền: lệnh kèm mã xác thực tính bằng khóa nạp của thẻ. type = TOPUP, hoặc TRANSFER (chuyển số dư và điểm từ thẻ mất). */
    public Wallet topup(byte[] topupKey, int type, int counter, long amount, int points, LocalDateTime at) throws IOException, ApduException {
        byte[] body = Wallet.topupBody(type, counter, amount, at, points);
        byte[] mac = Arrays.copyOf(Vault.hmac(topupKey, TOPUP_TAG, cardId().getBytes(StandardCharsets.US_ASCII), body), 16);
        return new Wallet(secure("TOPUP (nạp tiền)", ApduCommands.topup(body, mac)));
    }

    public Wallet pay(int counter, long amount, LocalDateTime at) throws IOException, ApduException {
        return new Wallet(secure("PAY (thanh toán)", ApduCommands.pay(counter, amount, at)));
    }

    /** Chữ ký RSA của thẻ trên giao dịch gần nhất (biên nhận). */
    public byte[] receipt() throws IOException, ApduException { return secure("GET_RECEIPT (thẻ ký biên nhận)", ApduCommands.getReceipt()); }

    public static boolean verifyReceipt(PublicKey key, String cardId, byte[] entry, byte[] sig) {
        return verify(key, ApduCommands.join(RECEIPT_TAG, cardId.getBytes(StandardCharsets.US_ASCII), entry), sig, new byte[0]);
    }

    // ---------- Bài hát yêu thích ----------
    public static final int MAX_FAVORITES = 5;

    public List<Integer> favorites() throws IOException, ApduException {
        byte[] b = secure("GET_FAVORITES", ApduCommands.getFavorites());
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < b[0]; i++) out.add((int) Wallet.read(b, 1 + 2 * i, 2));
        return out;
    }

    public void setFavorites(List<Integer> songs) throws IOException, ApduException {
        if (songs.isEmpty() || songs.size() > MAX_FAVORITES) throw new IllegalArgumentException("Chọn từ 1 đến " + MAX_FAVORITES + " bài hát yêu thích.");
        byte[] b = new byte[1 + 2 * MAX_FAVORITES];
        b[0] = (byte) songs.size();
        for (int i = 0; i < songs.size(); i++) System.arraycopy(Wallet.number(songs.get(i), 2), 0, b, 1 + 2 * i, 2);
        secure("SET_FAVORITES", ApduCommands.setFavorites(b));
    }

    // ---------- Gửi lệnh ----------
    /** Gửi lệnh qua kênh mã hóa (tự mở kênh nếu chưa có). Nhật ký chỉ thấy bản mã. Lỗi truyền thì KHÔNG tự gửi lại. */
    public byte[] secure(String name, byte[] plain) throws IOException, ApduException {
        ensureChannel();
        byte[] cmd = channel.wrap(plain);
        try {
            byte[] body = send(name + " · đã mã hóa", cmd);
            // biên nhận là chữ ký RSA: thẻ trả thẳng, tự chứng minh tính đúng
            return body.length == 0 || (plain[1] & 0xFF) == ApduCommands.INS_GET_RECEIPT ? body : channel.unwrap(cmd, body);
        } catch (ApduException e) {
            if (e.sw == 0x6987 || e.sw == 0x6988) { channel = null; pinOk = false; }
            throw e;
        } catch (IOException e) { channel = null; pinOk = false; throw e; }
    }

    /** Cho trang kỹ thuật: một lệnh sửa hồ sơ MẪU trước và sau khi mã hóa bằng một khóa phiên thử (không gửi xuống thẻ). */
    public static String[] channelDemo() {
        byte[] plain = ApduCommands.updateInfo("Nguyễn Văn Mẫu", "0912345678");
        return new String[] {hex(plain), hex(SecureChannel.sample().wrap(plain))};
    }

    /** Gửi một APDU dạng thường. Trả dữ liệu phản hồi nếu SW = 9000. */
    public byte[] send(String name, byte[] cmd) throws IOException, ApduException {
        byte[] resp = transport.transmit(cmd);
        int sw = ((resp[resp.length - 2] & 0xFF) << 8) | (resp[resp.length - 1] & 0xFF);
        if (listener != null) listener.onApdu(name, hex(cmd), hex(resp) + "   [" + ApduCommands.describe(sw) + "]");
        if (sw != 0x9000) throw new ApduException(sw);
        return Arrays.copyOf(resp, resp.length - 2);
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02X ", x));
        return sb.toString().trim();
    }
}
