package musicbox;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import javax.swing.ImageIcon;

/** Xử lý ảnh thành viên: cắt tỉ lệ 3:4, thu nhỏ 240x320, nén JPEG. */
public final class Photos {
    public static final int W = 240, H = 320, MAX_INPUT = 15 * 1024 * 1024;

    private Photos() {}

    /** Đọc ảnh từ file người dùng chọn; ném IllegalArgumentException với thông báo tiếng Việt nếu không phải ảnh hợp lệ. */
    public static byte[] prepare(Path file) throws IOException {
        if (Files.size(file) > MAX_INPUT) throw new IllegalArgumentException("Ảnh quá lớn (tối đa 15 MB).");
        return prepare(Files.readAllBytes(file));
    }

    public static byte[] prepare(byte[] raw) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(raw));
        if (src == null) throw new IllegalArgumentException("Tệp không phải ảnh (dùng JPG hoặc PNG).");
        if (src.getWidth() < 100 || src.getHeight() < 100) throw new IllegalArgumentException("Ảnh quá nhỏ (tối thiểu 100x100 điểm ảnh).");
        // cắt giữa theo tỉ lệ 3:4
        int cw = src.getWidth(), ch = src.getHeight();
        if (cw * H > ch * W) cw = ch * W / H; else ch = cw * H / W;
        BufferedImage crop = src.getSubimage((src.getWidth() - cw) / 2, (src.getHeight() - ch) / 2, cw, ch);
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(crop, 0, 0, W, H, null);
        g.dispose();
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT); p.setCompressionQuality(0.85f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream mo = new MemoryCacheImageOutputStream(bo)) {
            w.setOutput(mo); w.write(null, new IIOImage(out, null, null), p);
        } finally { w.dispose(); }
        return bo.toByteArray();
    }

    public static ImageIcon icon(byte[] jpeg, int w, int h) {
        return new ImageIcon(new ImageIcon(jpeg).getImage().getScaledInstance(w, h, java.awt.Image.SCALE_SMOOTH));
    }
}
