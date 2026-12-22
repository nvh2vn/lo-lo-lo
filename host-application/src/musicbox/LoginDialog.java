package musicbox;

import java.awt.*;
import java.io.IOException;
import javax.swing.*;

/** Hộp thoại đăng nhập. Lần chạy đầu (chưa có tài khoản) chuyển thành "tạo quản trị viên đầu tiên". */
final class LoginDialog extends JDialog {
    private Session result;
    private final JLabel error = Ui.label(" ", Ui.T_BODY, false, Ui.ERR);

    private LoginDialog(AuthService auth, boolean first) {
        super((Frame) null, "Music Box – Đăng nhập", true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JTextField user = Ui.field(new JTextField(), "Tên đăng nhập");
        JPasswordField pw = Ui.field(new JPasswordField(), "Mật khẩu"), pw2 = Ui.field(new JPasswordField(), "Nhập lại mật khẩu");
        JButton go = Ui.primary(first ? "Tạo quản trị viên" : "Đăng nhập");

        JPanel c = Ui.column();
        c.setBorder(BorderFactory.createEmptyBorder(Ui.S6, Ui.S6, Ui.S6, Ui.S6));
        JLabel t = Ui.title(first ? "Tạo quản trị viên đầu tiên" : "Đăng nhập"); t.setAlignmentX(0); c.add(t);
        c.add(Box.createVerticalStrut(Ui.S1));
        JLabel sub = Ui.paragraph(first
                ? "Chưa có tài khoản nào. Tài khoản này giữ két mở khóa thẻ; hãy ghi nhớ mật khẩu (tối thiểu " + AuthService.MIN_PASSWORD + " ký tự), mất mật khẩu thì không mở khóa được thẻ."
                : "Đăng nhập bằng tài khoản quản trị hoặc nhân viên.", 340);
        sub.setAlignmentX(0); c.add(sub); c.add(Box.createVerticalStrut(Ui.S4));
        c.add(Ui.block("Tên đăng nhập", user)); c.add(Ui.block("Mật khẩu", pw));
        if (first) c.add(Ui.block("Nhập lại mật khẩu", pw2));
        error.setAlignmentX(0); c.add(error); c.add(Box.createVerticalStrut(Ui.S2));
        c.add(Ui.buttonRow(go));

        Runnable submit = () -> {
            go.setEnabled(false);
            try {
                String u = user.getText().trim(), p = new String(pw.getPassword());
                if (first) {
                    if (!p.equals(new String(pw2.getPassword()))) throw new IllegalArgumentException("Hai lần nhập mật khẩu không khớp.");
                    result = auth.createFirstAdmin(u, p);
                } else result = auth.login(u, p);
                pw.setText(""); pw2.setText("");
                dispose();
            } catch (IllegalArgumentException | IllegalStateException | IOException ex) {
                error.setText("<html><div style='width:340px'>" + ex.getMessage().replace("<", "&lt;") + "</div></html>");
                pw.setText(""); pw2.setText(""); pw.requestFocusInWindow();
            } finally { go.setEnabled(true); }
        };
        go.addActionListener(e -> submit.run());
        (first ? pw2 : pw).addActionListener(e -> submit.run());
        user.addActionListener(e -> pw.requestFocusInWindow());
        setContentPane(c);
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    /** Trả Session sau khi đăng nhập, hoặc null nếu người dùng đóng hộp thoại. */
    static Session ask(AuthService auth) throws IOException {
        LoginDialog d = new LoginDialog(auth, auth.needsFirstAdmin());
        d.setVisible(true);
        return d.result;
    }
}
