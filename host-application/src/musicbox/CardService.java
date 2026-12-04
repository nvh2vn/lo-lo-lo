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
import java.util.Arrays;

/** Nghiệp vụ thẻ: gọi ApduCommands, gửi qua CardTransport, đổi status word thành ngoại lệ. */
public final class CardService {
    /** Nhận mọi APDU đã gửi/nhận để hiện lên bảng log (PIN đã được che). */
    public interface ApduListener { void onApdu(String name, String command, String response); }

    public static final class PinStatus {
        public final int triesLeft, maxTries; public final boolean issued;
        PinStatus(int t, int m, boolean i) { triesLeft = t; maxTries = m; issued = i; }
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
    private static final SecureRandom RNG = new SecureRandom();

    private final CardTransport transport;
    private final ApduListener listener;
    private final TrustStore trust;

    public CardService(CardTransport transport, ApduListener listener, TrustStore trust) throws IOException, ApduException {
        this.transport = transport; this.listener = listener; this.trust = trust;
        send("SELECT applet", ApduCommands.select(), 0, 0);
    }

    public PinStatus pinStatus() throws IOException, ApduException {
        byte[] d = send("GET_PIN_TRIES", ApduCommands.getPinTries(), 0, 0);
        return new PinStatus(d[0], d[1], d[2] == 1);
    }

    public void issue(String pin, String memberId, String name, String phone) throws IOException, ApduException {
        String err = Profile.validate(memberId, name, phone);
        if (err != null) throw new IllegalArgumentException(err);
        // kiểm tra TRƯỚC khi ghi thẻ: nếu để register() từ chối sau INIT_CARD thì thẻ bị phát hành dở
        if (trust.has(memberId)) throw new IllegalStateException("Mã thẻ " + memberId + " đã được dùng. Hãy tạo mã mới.");
        Profile p = new Profile(memberId, name, phone, LocalDate.now());
        send("INIT_CARD (phát hành)", ApduCommands.initCard(pin, p), 5, ApduCommands.PIN_LEN);
        // Phiên phát hành: sinh khóa RSA, lấy khóa công khai và đăng ký vào danh sách tin cậy NGAY, trước khi rời phiên.
        send("GENERATE_RSA_KEY", ApduCommands.generateRsaKey(), 0, 0);
        trust.register(memberId, publicKey());
    }

    /** Mã thẻ 8 ký tự; không cần PIN. */
    public String cardId() throws IOException, ApduException {
        return new String(send("GET_CARD_ID", ApduCommands.getCardId(), 0, 0), StandardCharsets.US_ASCII);
    }

    /** IV (16 byte) + ciphertext (80 byte) của hồ sơ; chỉ bản demo của applet. */
    public byte[] encryptedData() throws IOException, ApduException {
        return send("GET_ENCRYPTED_DATA", ApduCommands.getEncryptedData(), 0, 0);
    }

    public PublicKey publicKey() throws IOException, ApduException {
        BigInteger mod = new BigInteger(1, send("GET_PUBLIC_KEY (modulus)", ApduCommands.getPublicKey(false), 0, 0));
        BigInteger exp = new BigInteger(1, send("GET_PUBLIC_KEY (exponent)", ApduCommands.getPublicKey(true), 0, 0));
        try { return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(mod, exp)); }
        catch (GeneralSecurityException e) { throw new IOException("Khóa công khai từ thẻ không hợp lệ", e); }
    }

    public byte[] signChallenge(byte[] nonce) throws IOException, ApduException {
        return send("SIGN_CHALLENGE", ApduCommands.signChallenge(nonce), 0, 0);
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

    public static boolean verify(PublicKey key, byte[] nonce, byte[] sig) {
        try {
            Signature v = Signature.getInstance("SHA256withRSA");
            v.initVerify(key);
            v.update(AUTH_TAG); v.update(nonce);
            return v.verify(sig);
        } catch (GeneralSecurityException e) { return false; }
    }

    public void verifyPin(String pin) throws IOException, ApduException {
        send("VERIFY_PIN", ApduCommands.verifyPin(pin), 5, ApduCommands.PIN_LEN);
    }

    public void changePin(String oldPin, String newPin) throws IOException, ApduException {
        send("CHANGE_PIN", ApduCommands.changePin(oldPin, newPin), 5, 2 * ApduCommands.PIN_LEN);
    }

    public Profile readProfile() throws IOException, ApduException {
        return Profile.fromBytes(send("GET_INFO", ApduCommands.getInfo(), 0, 0));
    }

    public void updateProfile(String name, String phone) throws IOException, ApduException {
        String err = Profile.validate("AAAAAAAA", name, phone);
        if (err != null) throw new IllegalArgumentException(err);
        send("UPDATE_INFO", ApduCommands.updateInfo(name, phone), 0, 0);
    }

    /** Gửi một APDU; maskLen > 0 thì che maskLen byte từ vị trí maskOff khi ghi log. Trả dữ liệu phản hồi nếu SW = 9000. */
    private byte[] send(String name, byte[] cmd, int maskOff, int maskLen) throws IOException, ApduException {
        byte[] resp = transport.transmit(cmd);
        int sw = ((resp[resp.length - 2] & 0xFF) << 8) | (resp[resp.length - 1] & 0xFF);
        if (listener != null) listener.onApdu(name, hex(cmd, maskOff, maskLen), hex(resp, 0, 0) + "   [" + ApduCommands.describe(sw) + "]");
        if (sw != 0x9000) throw new ApduException(sw);
        return Arrays.copyOf(resp, resp.length - 2);
    }

    /** Hex cách nhau bằng dấu cách; maskLen byte từ maskOff được thay bằng "**" (che PIN). */
    static String hex(byte[] b, int maskOff, int maskLen) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i++)
            sb.append(i >= maskOff && i < maskOff + maskLen ? "**" : String.format("%02X", b[i])).append(' ');
        return sb.toString().trim();
    }
}
