package musicbox;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.UIManager;
import javax.swing.SwingUtilities;

public final class Main {
    public static void main(String[] args) {
        System.setProperty("flatlaf.useWindowDecorations", "false");
        FlatLaf.setGlobalExtraDefaults(java.util.Collections.singletonMap("@accentColor", "#7C3AED"));
        FlatLightLaf.setup();
        UIManager.put("Component.arc", 12); UIManager.put("TextComponent.arc", 12);
        UIManager.put("defaultFont", new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 14));
        SwingUtilities.invokeLater(() -> new MainWindow().setVisible(true));
    }
}
