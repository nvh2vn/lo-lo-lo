import java.awt.*; import java.awt.image.BufferedImage; import javax.swing.*;
/** Chụp cửa sổ: Shot <trang> <file.png> — chỉ để kiểm tra giao diện. */
public class Shot {
    public static void main(String[] a) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            musicbox.Main.main(new String[0]);
        });
        Thread.sleep(1500);
        Window w = Window.getWindows()[0];
        java.lang.reflect.Method m = w.getClass().getDeclaredMethod("show", String.class); m.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> { try { m.invoke(w, a[0]); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(500);
        BufferedImage img = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> w.paint(img.getGraphics()));
        javax.imageio.ImageIO.write(img, "png", new java.io.File(a[1]));
        System.exit(0);
    }
}
