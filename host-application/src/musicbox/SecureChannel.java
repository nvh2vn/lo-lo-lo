package musicbox;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Kênh mã hóa giữa máy quầy và thẻ (phía máy quầy).
 * 1. Máy sinh bí mật 32 byte, mã hóa RSA (PKCS#1 v1.5) bằng khóa công khai của thẻ; chỉ khóa riêng trong thẻ mở được.
 * 2. Hai bên dẫn xuất K_enc và K_mac từ bí mật + 16 byte ngẫu nhiên của thẻ.
 * 3. Mỗi lệnh: AES-128-CBC rồi HMAC-SHA256 (16 byte đầu) trên nhãn, số đếm, tiêu đề lệnh và bản mã.
 *    Số đếm tăng theo từng lệnh nên gói bị sửa, gửi lại hoặc đổi thứ tự đều sai MAC.
 */
final class SecureChannel {
    private static final int CLA_SECURE = 0x84, MAC_LEN = 16;
    private final byte[] secret = new byte[32];
    private byte[] encKey, macKey;
    private int count;

    SecureChannel() { new SecureRandom().nextBytes(secret); }

    /** Kênh thử với khóa ngẫu nhiên, chỉ để minh họa bản rõ/bản mã trên màn hình. */
    static SecureChannel sample() { SecureChannel c = new SecureChannel(); c.accept(new byte[32]); return c; }

    /** Gói RSA 256 byte gửi cho thẻ. */
    byte[] encryptedSecret(PublicKey card) {
        try {
            Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding"); // simulator JCIDE không có OAEP
            c.init(Cipher.ENCRYPT_MODE, card);
            return c.doFinal(secret);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    /** Phản hồi OPEN_CHANNEL: ngẫu nhiên của thẻ(16) + MAC xác nhận(16). Sai MAC nghĩa là đầu kia không có khóa riêng. */
    boolean accept(byte[] resp) {
        if (resp.length != 32) return false;
        byte[] rnd = Arrays.copyOf(resp, 16);
        encKey = Arrays.copyOf(sha("MBOXSENC", rnd), 16); macKey = sha("MBOXSMAC", rnd);
        Arrays.fill(secret, (byte) 0);
        return MessageDigest.isEqual(Arrays.copyOf(Vault.hmac(macKey, rnd), 16), Arrays.copyOfRange(resp, 16, 32));
    }

    private byte[] sha(String label, byte[] rnd) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            d.update(label.getBytes(StandardCharsets.US_ASCII)); d.update(secret); return d.digest(rnd);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    /** Đổi lệnh thường (CLA 80) thành lệnh trong kênh (CLA 84). */
    byte[] wrap(byte[] plain) {
        count++;
        byte[] data = plain.length > 5 ? Arrays.copyOfRange(plain, 5, 5 + (plain[4] & 0xFF)) : new byte[0];
        byte[] head = {(byte) CLA_SECURE, plain[1], plain[2], plain[3]};
        byte[] enc = data.length == 0 ? data : crypt(Cipher.ENCRYPT_MODE, 'C', pad(data));
        byte[] body = ApduCommands.join(enc, mac('C', head, enc));
        return ApduCommands.join(head, new byte[] {(byte) body.length}, body, new byte[] {0});
    }

    /** Kiểm MAC rồi giải mã phản hồi (không gồm status word) của lệnh vừa gửi. */
    byte[] unwrap(byte[] command, byte[] body) throws java.io.IOException {
        byte[] enc = Arrays.copyOf(body, Math.max(0, body.length - MAC_LEN));
        byte[] tag = Arrays.copyOfRange(body, enc.length, body.length);
        if (enc.length == 0 || enc.length % 16 != 0 || !MessageDigest.isEqual(tag, mac('R', Arrays.copyOf(command, 4), enc)))
            throw new java.io.IOException("Phản hồi từ thẻ sai mã xác thực: dữ liệu đã bị sửa trên đường truyền.");
        byte[] p = crypt(Cipher.DECRYPT_MODE, 'R', enc);
        int n = p.length - 1;
        while (n > 0 && p[n] == 0) n--;
        return Arrays.copyOf(p, n);
    }

    private static byte[] pad(byte[] d) {
        byte[] p = Arrays.copyOf(d, (d.length / 16 + 1) * 16); p[d.length] = (byte) 0x80; return p;
    }

    private byte[] mac(char dir, byte[] head, byte[] enc) {
        return Arrays.copyOf(Vault.hmac(macKey, new byte[] {(byte) dir, (byte) (count >> 8), (byte) count}, head, enc), MAC_LEN);
    }

    private byte[] crypt(int mode, char dir, byte[] data) {
        try {
            SecretKeySpec k = new SecretKeySpec(encKey, "AES");
            Cipher ecb = Cipher.getInstance("AES/ECB/NoPadding"); ecb.init(Cipher.ENCRYPT_MODE, k);
            byte[] block = new byte[16]; block[0] = (byte) dir; block[1] = (byte) (count >> 8); block[2] = (byte) count;
            Cipher c = Cipher.getInstance("AES/CBC/NoPadding"); c.init(mode, k, new IvParameterSpec(ecb.doFinal(block)));
            return c.doFinal(data);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
