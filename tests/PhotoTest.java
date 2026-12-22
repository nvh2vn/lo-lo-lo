import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import javax.imageio.ImageIO;
import musicbox.*;

/** Kiểm tra xử lý và lưu ảnh thành viên (chế độ file), không cần thẻ. Chạy: scripts/test-photo.bat */
public class PhotoTest {
    static final String X = Profile.makeCardId("HN01", java.time.LocalDate.of(2026, 12, 22), 1), Y = Profile.makeCardId("HN01", java.time.LocalDate.of(2026, 12, 22), 2);
    static int n = 0;
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("FAIL: " + what); n++; System.out.println("  ok  " + what); }

    public static void main(String[] a) throws Exception {
        BufferedImage img = new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream(); ImageIO.write(img, "png", png);
        byte[] jpg = Photos.prepare(png.toByteArray());
        BufferedImage out = ImageIO.read(new ByteArrayInputStream(jpg));
        check(out.getWidth() == Photos.W && out.getHeight() == Photos.H, "ảnh ngang 800x500 được cắt và thu về 240x320");
        check(jpg.length < 60_000, "ảnh sau nén nhỏ gọn (" + jpg.length + " byte)");
        try { Photos.prepare("không phải ảnh".getBytes("UTF-8")); throw new AssertionError("FAIL: nhận tệp không phải ảnh"); }
        catch (IllegalArgumentException e) { check(true, "tệp không phải ảnh bị từ chối"); }
        BufferedImage tiny = new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB); ByteArrayOutputStream tp = new ByteArrayOutputStream(); ImageIO.write(tiny, "png", tp);
        try { Photos.prepare(tp.toByteArray()); throw new AssertionError("FAIL: nhận ảnh quá nhỏ"); }
        catch (IllegalArgumentException e) { check(true, "ảnh quá nhỏ bị từ chối"); }

        Path dir = Paths.get("tests/out/photos-test");
        if (Files.exists(dir)) try (var s = Files.walk(dir)) { s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        PhotoStore store = new PhotoStore(dir);
        check(store.find(X) == null, "chưa có ảnh: find trả null");
        store.save(X, jpg);
        check(java.util.Arrays.equals(store.find(X), jpg), "lưu rồi đọc lại đúng ảnh");
        check(store.find(Y) == null, "ảnh của thẻ khác không lẫn");
        try { store.save("../../evil", jpg); throw new AssertionError("FAIL: mã thẻ sai quy tắc vẫn lưu được"); }
        catch (IllegalArgumentException e) { check(true, "mã thẻ sai quy tắc (path traversal) bị từ chối"); }
        System.out.println(n + " kiểm tra đạt");
    }
}
