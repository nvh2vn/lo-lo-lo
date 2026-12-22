package musicbox;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;

/**
 * Các hàm mật mã cho phân quyền:
 *  - băm mật khẩu đăng nhập (PBKDF2-HMAC-SHA256, có muối);
 *  - "két" của quản trị: cặp khóa RSA, khóa riêng được bọc bằng mật khẩu quản trị (PBKDF2 + AES-GCM);
 *  - niêm phong mã PUK của thẻ bằng khóa công khai của két: mọi nhân viên niêm phong được lúc phát hành,
 *    nhưng chỉ quản trị đăng nhập (mở được khóa riêng) mới đọc lại được PUK để mở khóa thẻ.
 */
public final class Vault {
    private static final SecureRandom RNG = new SecureRandom();
    private static final int ITER = 120_000;
    private static final Base64.Encoder B64 = Base64.getEncoder();
    private static final Base64.Decoder UNB64 = Base64.getDecoder();

    private Vault() {}

    // ---------- Mật khẩu đăng nhập ----------
    public static String newSalt() { byte[] s = new byte[16]; RNG.nextBytes(s); return B64.encodeToString(s); }

    public static String hashPassword(String password, String saltB64) {
        return B64.encodeToString(pbkdf2(password, UNB64.decode(saltB64), 256));
    }

    /** So sánh thời gian không đổi. */
    public static boolean checkPassword(String password, String saltB64, String expectedHashB64) {
        return java.security.MessageDigest.isEqual(hashPassword(password, saltB64).getBytes(StandardCharsets.US_ASCII),
                expectedHashB64.getBytes(StandardCharsets.US_ASCII));
    }

    // ---------- Két quản trị ----------
    public static KeyPair newVaultKeys() {
        try { KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048); return g.generateKeyPair(); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    public static String encodePublic(PublicKey k) { return B64.encodeToString(k.getEncoded()); }

    public static PublicKey decodePublic(String b64) {
        try { return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(UNB64.decode(b64))); }
        catch (GeneralSecurityException e) { throw new IllegalStateException("Khóa công khai của két bị hỏng", e); }
    }

    public static String wrapPrivate(PrivateKey key, String password) { return wrap(key.getEncoded(), password); }

    /** Mở khóa riêng; sai mật khẩu thì ném GeneralSecurityException (GCM không qua được kiểm thẻ xác thực). */
    public static PrivateKey unwrapPrivate(String wrappedB64, String password) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(unwrap(wrappedB64, password)));
    }

    /** Bọc một khóa bất kỳ bằng mật khẩu: base64(muối16 | iv12 | AES-GCM(khóa)). */
    public static String wrap(byte[] secret, String password) {
        try {
            byte[] salt = new byte[16], iv = new byte[12]; RNG.nextBytes(salt); RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(pbkdf2(password, salt, 256), "AES"), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(secret);
            byte[] all = new byte[16 + 12 + ct.length];
            System.arraycopy(salt, 0, all, 0, 16); System.arraycopy(iv, 0, all, 16, 12); System.arraycopy(ct, 0, all, 28, ct.length);
            return B64.encodeToString(all);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    public static byte[] unwrap(String wrappedB64, String password) throws GeneralSecurityException {
        byte[] all = UNB64.decode(wrappedB64);
        byte[] salt = Arrays.copyOfRange(all, 0, 16), iv = Arrays.copyOfRange(all, 16, 28), ct = Arrays.copyOfRange(all, 28, all.length);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(pbkdf2(password, salt, 256), "AES"), new GCMParameterSpec(128, iv));
        return c.doFinal(ct);
    }

    // ---------- Niêm phong PUK ----------
    private static Cipher oaep(int mode, java.security.Key key) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("RSA/ECB/OAEPPadding");
        c.init(mode, key, new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        return c;
    }

    public static String seal(PublicKey vaultPublic, String secret) {
        try { return B64.encodeToString(oaep(Cipher.ENCRYPT_MODE, vaultPublic).doFinal(secret.getBytes(StandardCharsets.US_ASCII))); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    public static String open(PrivateKey vaultPrivate, String sealedB64) throws GeneralSecurityException {
        return new String(oaep(Cipher.DECRYPT_MODE, vaultPrivate).doFinal(UNB64.decode(sealedB64)), StandardCharsets.US_ASCII);
    }

    // ---------- Khóa nạp tiền ----------
    public static byte[] newMasterKey() { byte[] k = new byte[32]; RNG.nextBytes(k); return k; }

    public static byte[] hmac(byte[] key, byte[]... parts) {
        try {
            javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key, "HmacSHA256"));
            for (byte[] p : parts) m.update(p);
            return m.doFinal();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    /** Khóa nạp riêng của một thẻ = 16 byte đầu của HMAC(khóa nạp gốc, mã thẻ): lộ khóa một thẻ không ảnh hưởng thẻ khác. */
    public static byte[] topupKey(byte[] master, String cardId) {
        return Arrays.copyOf(hmac(master, cardId.getBytes(StandardCharsets.US_ASCII)), 16);
    }

    private static byte[] pbkdf2(String password, byte[] salt, int bits) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(password.toCharArray(), salt, ITER, bits)).getEncoded();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
