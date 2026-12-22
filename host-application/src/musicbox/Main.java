package musicbox;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import java.io.IOException;
import java.nio.file.Paths;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class Main {
    public static void main(String[] args) {
        System.setProperty("flatlaf.useWindowDecorations", "false");
        FlatLaf.setGlobalExtraDefaults(java.util.Collections.singletonMap("@accentColor", "#2563EB"));
        FlatLightLaf.setup();
        UIManager.put("Component.arc", 8); UIManager.put("TextComponent.arc", 8);
        UIManager.put("ScrollBar.thumbArc", 999); UIManager.put("ScrollBar.width", 10);
        UIManager.put("defaultFont", new java.awt.Font(Ui.familyName(), java.awt.Font.PLAIN, 13));
        SwingUtilities.invokeLater(Main::start);
    }

    /** Đăng nhập rồi mở cửa sổ chính; đăng xuất thì quay lại đăng nhập. */
    static void start() {
        try {
            Db db = Db.load(Paths.get("db.properties"));
            UserStore users;
            if (db != null) { db.check(); users = new UserStore(db); }
            else users = new UserStore(Paths.get("data", "security.properties"));
            users.ensureSchema();
            AuthService auth = new AuthService(users);
            Session session = LoginDialog.ask(auth);
            if (session == null) System.exit(0);
            new MainWindow(session, users, auth, Main::start).setVisible(true);
        } catch (IllegalStateException | IOException e) {   // ví dụ: không kết nối được database
            JOptionPane.showMessageDialog(null, e.getMessage(), "Music Box – không khởi động được", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }
}
