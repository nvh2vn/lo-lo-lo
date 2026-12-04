package musicbox;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.UIManager;
import javax.swing.SwingUtilities;

public final class Main {
    public static void main(String[] args) {
        System.setProperty("flatlaf.useWindowDecorations", "false");
        FlatLaf.setGlobalExtraDefaults(java.util.Collections.singletonMap("@accentColor", "#2563EB"));
        FlatLightLaf.setup();
        UIManager.put("Component.arc", 8); UIManager.put("TextComponent.arc", 8);
        UIManager.put("ScrollBar.thumbArc", 999); UIManager.put("ScrollBar.width", 10);
        UIManager.put("defaultFont", new java.awt.Font(Ui.familyName(), java.awt.Font.PLAIN, 13));
        SwingUtilities.invokeLater(() -> {
            try { new MainWindow().setVisible(true); }
            catch (IllegalStateException e) {   // ví dụ: không kết nối được database
                javax.swing.JOptionPane.showMessageDialog(null, e.getMessage(), "Music Box – không khởi động được", javax.swing.JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
