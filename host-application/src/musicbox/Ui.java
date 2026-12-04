package musicbox;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;

/** Thành phần giao diện dùng chung: bảng màu, nút, ô nhập, thẻ thành viên, chấm PIN. */
final class Ui {
    static final Color ACCENT = new Color(0x7C3AED), ACCENT_DARK = new Color(0x4C1D95), BLUE = new Color(0x2563EB);
    static final Color BG = new Color(0xF3F4F8), SIDEBAR = new Color(0x111827), BORDER = new Color(0xE5E7EB);
    static final Color TEXT = new Color(0x111827), MUTED = new Color(0x6B7280);
    static final Color OK = new Color(0x059669), ERR = new Color(0xDC2626), WARN = new Color(0xD97706);

    private Ui() { }

    static void aa(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    /** Khung trắng bo góc có viền mảnh. */
    static class RoundPanel extends JPanel {
        private final Color fill; private final int arc;
        RoundPanel(LayoutManager l, Color fill, int arc) { super(l); this.fill = fill; this.arc = arc; setOpaque(false); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            Shape r = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(fill); g.fill(r); g.setColor(BORDER); g.draw(r); g.dispose();
        }
    }

    static RoundPanel card(LayoutManager l) {
        RoundPanel p = new RoundPanel(l, Color.WHITE, 20);
        p.setBorder(BorderFactory.createEmptyBorder(22, 24, 22, 24));
        return p;
    }

    /** Viên thuốc nhỏ hiện trạng thái (màu nền nhạt, chữ đậm). */
    static class Pill extends JLabel {
        private Color color = MUTED;
        Pill(String text) { super(text); setForeground(MUTED); setFont(getFont().deriveFont(Font.BOLD, 12f)); setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12)); setOpaque(false); }
        void set(String text, Color c) { setText(text); color = c; setForeground(c); repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 28));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g.dispose(); super.paintComponent(g0);
        }
    }

    /** Nút điều hướng thanh bên: tự vẽ nền bo góc khi chọn / rê chuột. */
    static class NavButton extends JToggleButton {
        NavButton(String text) {
            super(text);
            setContentAreaFilled(false); setBorderPainted(false); setFocusPainted(false); setOpaque(false);
            setHorizontalAlignment(SwingConstants.LEFT);
            setFont(getFont().deriveFont(Font.PLAIN, 15f));
            setBorder(BorderFactory.createEmptyBorder(11, 16, 11, 16));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addChangeListener(e -> setForeground(isSelected() ? Color.WHITE : new Color(0xD1D5DB)));
            setForeground(new Color(0xD1D5DB));
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            if (isSelected()) { g.setColor(ACCENT); g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14); }
            else if (getModel().isRollover()) { g.setColor(new Color(0x1F2937)); g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14); }
            g.dispose(); super.paintComponent(g0);
        }
    }

    static JLabel label(String text, float size, boolean bold, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(bold ? Font.BOLD : Font.PLAIN, size));
        l.setForeground(c);
        return l;
    }

    static JButton primary(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style", "background:#7C3AED; foreground:#ffffff; font:bold; arc:14; margin:10,20,10,20; "
                + "hoverBackground:#6D28D9; pressedBackground:#5B21B6; borderWidth:0; focusWidth:0");
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static JButton secondary(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style", "background:#ffffff; foreground:#4C1D95; arc:14; margin:10,20,10,20; borderColor:#DDD6FE; hoverBackground:#F5F3FF; focusWidth:0");
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static <T extends JTextComponent> T field(T f, String placeholder) {
        f.putClientProperty("JTextField.placeholderText", placeholder);
        f.putClientProperty("FlatLaf.style", "arc:12; margin:7,12,7,12; focusWidth:2");
        if (f instanceof JPasswordField) f.putClientProperty("JPasswordField.showRevealButton", true);
        return f;
    }

    /** Nhãn nhỏ phía trên ô nhập, dùng trong form dọc. */
    static JPanel block(String caption, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, 5)); p.setOpaque(false);
        p.add(label(caption, 12f, true, MUTED), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        p.setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    static JPanel column() {
        JPanel p = new JPanel(); p.setOpaque(false); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    static void onChange(JTextComponent t, Runnable r) {
        t.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { r.run(); }
            public void removeUpdate(DocumentEvent e) { r.run(); }
            public void changedUpdate(DocumentEvent e) { r.run(); }
        });
    }

    /** Hình thẻ thành viên: gradient tím-xanh, chip, mã thẻ, tên, SĐT, ngày. */
    static class CardView extends JComponent {
        private String id = "MB000000", name = "HỌ VÀ TÊN", phone = "", since = "";
        CardView() { setPreferredSize(new Dimension(380, 230)); setMinimumSize(new Dimension(380, 230)); }
        void set(String id, String name, String phone, String since) {
            this.id = id.isEmpty() ? "MB000000" : id; this.name = name.isEmpty() ? "HỌ VÀ TÊN" : name.toUpperCase();
            this.phone = phone; this.since = since; repaint();
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            int w = getWidth(), h = getHeight();
            g.setPaint(new GradientPaint(0, 0, ACCENT_DARK, w, h, BLUE));
            g.fillRoundRect(0, 0, w, h, 26, 26);
            g.setColor(new Color(255, 255, 255, 28)); g.fillOval(w - 170, -90, 260, 260); g.fillOval(w - 260, h - 80, 220, 220);
            g.setColor(Color.WHITE);
            g.setFont(getFont().deriveFont(Font.BOLD, 15f)); g.drawString("MUSIC BOX", 24, 38);
            g.setFont(getFont().deriveFont(Font.PLAIN, 11f)); g.setColor(new Color(255, 255, 255, 190)); g.drawString("THẺ THÀNH VIÊN", 24, 54);
            g.setColor(new Color(0xFBBF24)); g.fillRoundRect(24, 76, 44, 34, 8, 8);
            g.setColor(new Color(0xB45309)); g.drawRoundRect(24, 76, 44, 34, 8, 8); g.drawLine(24, 93, 68, 93); g.drawLine(46, 76, 46, 110);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 26));
            StringBuilder sp = new StringBuilder();
            for (char c : id.toCharArray()) sp.append(c).append(' ');
            g.drawString(sp.toString().trim(), 24, 152);
            g.setFont(getFont().deriveFont(Font.BOLD, 15f)); g.drawString(truncate(g, name, w - 48), 24, h - 40);
            g.setFont(getFont().deriveFont(Font.PLAIN, 12f)); g.setColor(new Color(255, 255, 255, 200));
            g.drawString(phone, 24, h - 20);
            if (!since.isEmpty()) { String s = "Từ " + since; g.drawString(s, w - 24 - g.getFontMetrics().stringWidth(s), h - 20); }
            g.dispose();
        }
        private static String truncate(Graphics2D g, String s, int max) {
            while (g.getFontMetrics().stringWidth(s) > max && s.length() > 1) s = s.substring(0, s.length() - 2) + "…";
            return s;
        }
    }

    /** Hàng chấm thể hiện số lần thử PIN còn lại. */
    static class Dots extends JComponent {
        private int left = 3, max = 3;
        Dots() { setPreferredSize(new Dimension(120, 22)); }
        void set(int left, int max) { this.left = left; this.max = max; repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            for (int i = 0; i < max; i++) {
                g.setColor(i < left ? (left == 1 ? WARN : ACCENT) : new Color(0xD1D5DB));
                g.fillOval(i * 28, 2, 18, 18);
            }
            g.dispose();
        }
    }
}
