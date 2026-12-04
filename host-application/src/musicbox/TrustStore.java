package musicbox;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Properties;

/**
 * Danh sách khóa công khai tin cậy: mã thẻ -> khóa RSA (X.509, Base64), lưu trong file .properties.
 * Khóa chỉ được đăng ký trong phiên phát hành; sau đó không nhận khóa mới cho cùng mã thẻ.
 */
public final class TrustStore {
    private final Path file;
    private final Properties props = new Properties();

    public TrustStore(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file)) try (InputStream in = Files.newInputStream(file)) { props.load(in); }
    }

    public PublicKey get(String cardId) throws IOException {
        String b64 = props.getProperty(cardId);
        if (b64 == null) return null;
        try { return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(b64))); }
        catch (GeneralSecurityException e) { throw new IOException("File khóa tin cậy bị hỏng: " + e.getMessage(), e); }
    }

    /** Đăng ký khóa cho mã thẻ. Mã đã có khóa khác thì từ chối (không thay khóa lặng lẽ). */
    public void register(String cardId, PublicKey key) throws IOException {
        String old = props.getProperty(cardId);
        String now = Base64.getEncoder().encodeToString(key.getEncoded());
        if (old != null && !old.equals(now)) throw new IllegalStateException("Mã thẻ " + cardId + " đã đăng ký một khóa công khai khác.");
        props.setProperty(cardId, now);
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) { props.store(out, "Khoa cong khai tin cay (ma the -> RSA X.509 Base64)"); }
    }

    public boolean has(String cardId) { return props.containsKey(cardId); }
}
