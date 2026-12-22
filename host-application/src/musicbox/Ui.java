package musicbox;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Arrays;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;

/**
 * Design system của Music Box (Minimalist SaaS x Fluent, giao diện sáng). Chỉ chứa lớp trình bày:
 * màu, cỡ chữ, khoảng cách, nút, ô nhập, chip trạng thái, điều hướng, thẻ thành viên. Quy tắc xem docs/DESIGN_SYSTEM.md.
 */
final class Ui {
    // ---- Màu (token) ----
    static final Color BG = new Color(0xF8F9FB), SIDEBAR = new Color(0xF1F3F5), SURFACE = Color.WHITE;
    static final Color BORDER = new Color(0xE2E5E9), BORDER_STRONG = new Color(0xCBD1D8);
    static final Color TEXT = new Color(0x111827), MUTED = new Color(0x64748B), MUTED_ON_SIDEBAR = new Color(0x4B5563);
    static final Color PRIMARY = new Color(0x2563EB), PRIMARY_HOVER = new Color(0x1D4FD8), PRIMARY_PRESSED = new Color(0x1E40AF);
    static final Color SELECTED = new Color(0xE7EEF9), HOVER = new Color(0xE6E9ED);
    // Màu trạng thái: *_FILL cho chấm/biểu tượng, OK/WARN/ERR (đậm hơn) cho chữ để đạt tương phản >= 4.5:1.
    static final Color OK_FILL = new Color(0x16A34A), WARN_FILL = new Color(0xD97706), ERR_FILL = new Color(0xDC2626);
    static final Color OK = new Color(0x15803D), WARN = new Color(0xB45309), ERR = new Color(0xB91C1C);
    static final Color OK_BG = new Color(0xF0FDF4), WARN_BG = new Color(0xFFFBEB), ERR_BG = new Color(0xFEF2F2);
    static final Color OK_BORDER = new Color(0xBBF7D0), WARN_BORDER = new Color(0xFDE68A), ERR_BORDER = new Color(0xFECACA);
    static final Color FOCUS = new Color(0x93B4F5);

    // ---- Khoảng cách (lưới 4px) và bo góc ----
    static final int S1 = 4, S2 = 8, S3 = 12, S4 = 16, S5 = 20, S6 = 24, S8 = 32;
    static final int ARC = 8, ARC_CARD = 10;

    // ---- Chữ ----
    private static final String FAMILY = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
            .contains("Segoe UI") ? "Segoe UI" : Font.SANS_SERIF;
    private static final boolean SEMIBOLD = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
            .contains("Segoe UI Semibold");
    static final float T_TITLE = 22f, T_SECTION = 15f, T_BODY = 13f, T_LABEL = 12f, T_CAPTION = 12f;

    private Ui() { }

    static Font font(float size, boolean strong) {
        return strong ? (SEMIBOLD ? new Font("Segoe UI Semibold", Font.PLAIN, 1) : new Font(FAMILY, Font.BOLD, 1)).deriveFont(size)
                : new Font(FAMILY, Font.PLAIN, 1).deriveFont(size);
    }
    static Font mono(float size) { return new Font("Consolas", Font.PLAIN, 1).deriveFont(size); }
    static String familyName() { return FAMILY; }

    static void aa(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    static Color alpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), a); }

    /** Khung nền đặc bo góc có viền mảnh (thẻ, banner). */
    static class RoundPanel extends JPanel {
        private Color fill, stroke = BORDER; private final int arc;
        RoundPanel(LayoutManager l, Color fill, int arc) { super(l); this.fill = fill; this.arc = arc; setOpaque(false); }
        void tint(Color fill, Color stroke) { this.fill = fill; this.stroke = stroke; repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            Shape r = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(fill); g.fill(r); g.setColor(stroke); g.draw(r); g.dispose();
        }
    }

    static RoundPanel card(LayoutManager l) {
        RoundPanel p = new RoundPanel(l, SURFACE, ARC_CARD);
        p.setBorder(BorderFactory.createEmptyBorder(S5, S5, S5, S5));
        return p;
    }

    /** Màu trạng thái: chữ, chấm, nền nhạt, viền. */
    enum Tone {
        NEUTRAL(MUTED, new Color(0x94A3B8), new Color(0xF1F3F5), BORDER),
        OK(Ui.OK, OK_FILL, OK_BG, OK_BORDER), WARN(Ui.WARN, WARN_FILL, WARN_BG, WARN_BORDER), ERR(Ui.ERR, ERR_FILL, ERR_BG, ERR_BORDER);
        final Color text, dot, bg, border;
        Tone(Color t, Color d, Color b, Color br) { text = t; dot = d; bg = b; border = br; }
        static Tone of(Color c) { return c == Ui.OK ? OK : c == Ui.WARN ? WARN : c == Ui.ERR ? ERR : NEUTRAL; }
    }

    /** Chip trạng thái nhỏ: chấm màu + chữ, viền mảnh. Trạng thái chưa có dữ liệu luôn là NEUTRAL (xám). */
    static class Pill extends JLabel {
        private Tone tone = Tone.NEUTRAL;
        Pill(String text) {
            super(text); setFont(font(T_CAPTION, true)); setForeground(Tone.NEUTRAL.text);
            getAccessibleContext().setAccessibleName(text); setBorder(BorderFactory.createEmptyBorder(4, 22, 4, 10)); setOpaque(false);
        }
        void set(String text, Color c) {
            setText(text); getAccessibleContext().setAccessibleName(text); tone = Tone.of(c); setForeground(tone.text); repaint();
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            int h = getHeight();
            g.setColor(tone.bg); g.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
            g.setColor(tone.border); g.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
            g.setColor(tone.dot); g.fillOval(10, h / 2 - 3, 7, 7);
            g.dispose(); super.paintComponent(g0);
        }
    }

    /** Biểu tượng điều hướng vẽ bằng nét vector 1.6px. */
    enum Glyph { HOME, CARD, KEY, USER, SHIELD, PLUG, WALLET, ROOM, NOTE, CHART }

    static Icon glyph(Glyph kind, int size, Color color) {
        return new Icon() {
            public int getIconWidth() { return size; } public int getIconHeight() { return size; }
            public void paintIcon(Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create(); aa(g); g.translate(x, y); g.scale(size / 20.0, size / 20.0);
                g.setColor(color); g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                switch (kind) {
                    case HOME: {
                        Path2D p = new Path2D.Float(); p.moveTo(3, 9.5); p.lineTo(10, 3.5); p.lineTo(17, 9.5);
                        p.moveTo(5, 8.5); p.lineTo(5, 16.5); p.lineTo(15, 16.5); p.lineTo(15, 8.5);
                        p.moveTo(8.5, 16.5); p.lineTo(8.5, 11.5); p.lineTo(11.5, 11.5); p.lineTo(11.5, 16.5); g.draw(p); break; }
                    case CARD:
                        g.draw(new RoundRectangle2D.Float(2.5f, 4.5f, 15, 11, 3, 3)); g.drawLine(3, 8, 17, 8); g.drawLine(5, 12, 9, 12); break;
                    case KEY:
                        g.drawOval(3, 6, 7, 7); g.drawLine(10, 9, 17, 9); g.drawLine(15, 9, 15, 12); g.drawLine(12, 9, 12, 11); break;
                    case USER:
                        g.drawOval(7, 3, 6, 6); { Path2D p = new Path2D.Float(); p.moveTo(3.5, 17); p.curveTo(3.5, 11.5, 16.5, 11.5, 16.5, 17); g.draw(p); } break;
                    case SHIELD: {
                        Path2D p = new Path2D.Float(); p.moveTo(10, 2.5); p.lineTo(16.5, 5); p.lineTo(16.5, 10);
                        p.curveTo(16.5, 14, 13.5, 16.5, 10, 17.5); p.curveTo(6.5, 16.5, 3.5, 14, 3.5, 10); p.lineTo(3.5, 5); p.closePath(); g.draw(p);
                        Path2D t = new Path2D.Float(); t.moveTo(7, 10); t.lineTo(9.2, 12.2); t.lineTo(13, 8); g.draw(t); break; }
                    case WALLET:
                        g.draw(new RoundRectangle2D.Float(2.5f, 5.5f, 15, 11, 3, 3)); g.drawLine(5, 5, 13, 3); g.drawOval(12, 10, 2, 2); break;
                    case ROOM:
                        g.draw(new RoundRectangle2D.Float(4.5f, 2.5f, 11, 15, 2, 2)); g.drawLine(12, 10, 12, 11); g.drawLine(2, 17, 18, 17); break;
                    case NOTE:
                        g.drawLine(8, 15, 8, 4); g.drawLine(8, 4, 16, 3); g.drawLine(16, 3, 16, 13); g.drawOval(4, 13, 4, 4); g.drawOval(12, 11, 4, 4); break;
                    case CHART:
                        g.drawLine(3, 17, 17, 17); g.drawLine(5, 14, 5, 11); g.drawLine(10, 14, 10, 4); g.drawLine(15, 14, 15, 8); break;
                    default: {
                        g.draw(new RoundRectangle2D.Float(5, 6, 10, 6, 2, 2)); g.drawLine(8, 3, 8, 6); g.drawLine(12, 3, 12, 6);
                        g.drawLine(10, 12, 10, 17); }
                }
                g.dispose();
            }
        };
    }

    /** Mục điều hướng thanh bên: biểu tượng + chữ; chọn = nền xanh nhạt + thanh nhấn bên trái. */
    static class NavButton extends JToggleButton {
        private final Glyph kind;
        NavButton(String text, Glyph kind) {
            super(text); this.kind = kind;
            setContentAreaFilled(false); setBorderPainted(false); setFocusPainted(false); setOpaque(false);
            setHorizontalAlignment(SwingConstants.LEFT); setIconTextGap(S3);
            setFont(font(T_BODY + 1, false));
            setBorder(BorderFactory.createEmptyBorder(S2 - 1, S3, S2 - 1, S3));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addFocusListener(new java.awt.event.FocusAdapter() {
                public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
            addChangeListener(e -> restyle());
            restyle();
        }
        private void restyle() {
            setForeground(isSelected() ? PRIMARY : TEXT);
            setFont(font(T_BODY + 1, isSelected()));
            setIcon(glyph(kind, 18, isSelected() ? PRIMARY : MUTED_ON_SIDEBAR));
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            if (isSelected()) {
                g.setColor(SELECTED); g.fillRoundRect(0, 0, getWidth(), getHeight(), ARC, ARC);
                g.setColor(PRIMARY); g.fillRoundRect(0, 8, 3, getHeight() - 16, 3, 3);
            } else if (getModel().isRollover()) { g.setColor(HOVER); g.fillRoundRect(0, 0, getWidth(), getHeight(), ARC, ARC); }
            if (isFocusOwner()) { g.setColor(PRIMARY); g.setStroke(new BasicStroke(2f)); g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, ARC, ARC); }
            g.dispose(); super.paintComponent(g0);
        }
    }

    /** Biểu tượng thành công / lỗi vẽ bằng vector: tròn + dấu ✓ hoặc ✕. */
    static Icon statusIcon(boolean ok, int size) {
        Color c = ok ? OK_FILL : ERR_FILL;
        return new Icon() {
            public int getIconWidth() { return size; } public int getIconHeight() { return size; }
            public void paintIcon(Component comp, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create(); aa(g);
                g.translate(x, y); g.setColor(c); g.fillOval(0, 0, size, size);
                g.setColor(Color.WHITE); g.setStroke(new BasicStroke(size / 9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float u = size / 20f;
                if (ok) { g.drawLine(Math.round(5.5f * u), Math.round(10.5f * u), Math.round(8.5f * u), Math.round(13.5f * u)); g.drawLine(Math.round(8.5f * u), Math.round(13.5f * u), Math.round(14.5f * u), Math.round(6.5f * u)); }
                else { g.drawLine(Math.round(6.5f * u), Math.round(6.5f * u), Math.round(13.5f * u), Math.round(13.5f * u)); g.drawLine(Math.round(13.5f * u), Math.round(6.5f * u), Math.round(6.5f * u), Math.round(13.5f * u)); }
                g.dispose();
            }
        };
    }

    static JLabel label(String text, float size, boolean bold, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(font(size, bold));
        l.setForeground(c);
        return l;
    }
    static JLabel title(String text) { return label(text, T_TITLE, true, TEXT); }
    static JLabel section(String text) { return label(text, T_SECTION, true, TEXT); }
    static JLabel body(String text) { return label(text, T_BODY, false, MUTED); }

    /** Đoạn văn tự xuống dòng theo chiều rộng. */
    static JLabel paragraph(String text, int widthPx) {
        // Swing đổi "px" của HTML thành điểm x 4/3 nên quy đổi lại để chiều rộng thật đúng widthPx.
        return label("<html><div style='width:" + Math.round(widthPx * 0.75f) + "px'>" + text + "</div></html>", T_BODY, false, MUTED);
    }

    /** Mũi tên mở/thu gọn: xuống = đang mở, sang phải = đang thu gọn. */
    static Icon chevron(boolean open) {
        return new Icon() {
            public int getIconWidth() { return 14; } public int getIconHeight() { return 14; }
            public void paintIcon(Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create(); aa(g); g.translate(x, y);
                g.setColor(MUTED); g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (open) { g.drawLine(3, 5, 7, 9); g.drawLine(7, 9, 11, 5); } else { g.drawLine(5, 3, 9, 7); g.drawLine(9, 7, 5, 11); }
                g.dispose();
            }
        };
    }

    /** Nút dạng liên kết (không viền) cho thao tác phụ. */
    static JButton link(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style", "buttonType:borderless; foreground:#2563EB; margin:2,8,2,8; focusWidth:2; focusColor:#93B4F5; hoverBackground:#E7EEF9; arc:6");
        b.setFont(font(T_BODY, true)); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static JButton primary(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style", "background:#2563EB; foreground:#ffffff; font:+0; arc:8; margin:7,16,7,16; "
                + "hoverBackground:#1D4FD8; pressedBackground:#1E40AF; borderWidth:0; focusWidth:2; focusColor:#93B4F5; innerFocusWidth:0; "
                + "disabledBackground:#C7D2E5; disabledText:#FFFFFF");
        b.setFont(font(T_BODY, true));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static JButton secondary(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style", "background:#ffffff; foreground:#111827; arc:8; margin:7,16,7,16; borderColor:#CBD1D8; "
                + "hoverBackground:#F1F3F5; pressedBackground:#E6E9ED; focusWidth:2; focusColor:#93B4F5; innerFocusWidth:0");
        b.setFont(font(T_BODY, true));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static <T extends JTextComponent> T field(T f, String placeholder) {
        f.putClientProperty("JTextField.placeholderText", placeholder);
        f.putClientProperty("FlatLaf.style", "arc:8; margin:6,10,6,10; focusWidth:2; borderColor:#CBD1D8; focusedBorderColor:#2563EB");
        f.setFont(font(T_BODY + 1, false));
        if (f instanceof JPasswordField) f.putClientProperty("JPasswordField.showRevealButton", true);
        return f;
    }

    /** Nhãn phía trên ô nhập, dùng trong form dọc. */
    static JPanel block(String caption, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, S1 + 2)); p.setOpaque(false);
        p.add(label(caption, T_LABEL, true, TEXT), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        if (c instanceof JTextComponent) c.getAccessibleContext().setAccessibleName(caption);
        p.setBorder(BorderFactory.createEmptyBorder(0, 0, S4, 0));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    /** Hai ô nhập cạnh nhau (mỗi ô là một block). */
    static JPanel pair(JComponent left, JComponent right) {
        JPanel p = new JPanel(new GridLayout(1, 2, S3, 0)); p.setOpaque(false); p.add(left); p.add(right);
        p.setAlignmentX(Component.LEFT_ALIGNMENT); p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    static JPanel column() {
        JPanel p = new JPanel(); p.setOpaque(false); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    /** Hàng nút căn trái. */
    static JPanel buttonRow(JComponent... bs) {
        JPanel p = new JPanel(); p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS)); p.setOpaque(false); p.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (int i = 0; i < bs.length; i++) { if (i > 0) p.add(Box.createHorizontalStrut(S2)); p.add(bs[i]); }
        p.add(Box.createHorizontalGlue());
        return p;
    }

    /** Bảng dữ liệu chỉ đọc. Đổ dữ liệu bằng fill(). */
    static JTable table(String... columns) {
        JTable t = new JTable(new javax.swing.table.DefaultTableModel(columns, 0) { @Override public boolean isCellEditable(int r, int c) { return false; } });
        t.setRowHeight(30); t.setIntercellSpacing(new Dimension(12, 1)); t.setFont(font(T_BODY, false)); t.setShowGrid(false); t.setShowHorizontalLines(true); t.setGridColor(BORDER);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION); t.setSelectionBackground(SELECTED); t.setSelectionForeground(TEXT);
        t.getTableHeader().setFont(font(T_LABEL, true)); t.getTableHeader().setReorderingAllowed(false); t.setFillsViewportHeight(true);
        return t;
    }

    static void fill(JTable t, java.util.List<Object[]> rows) {
        javax.swing.table.DefaultTableModel m = (javax.swing.table.DefaultTableModel) t.getModel();
        m.setRowCount(0);
        for (Object[] r : rows) m.addRow(r);
        for (int c = 0; c < t.getColumnCount(); c++) {      // chiều rộng cột theo nội dung
            int w = 60;
            for (int i = -1; i < Math.min(t.getRowCount(), 50); i++) {
                Object v = i < 0 ? t.getColumnName(c) : t.getValueAt(i, c);
                w = Math.max(w, t.getFontMetrics(font(T_BODY, i < 0)).stringWidth(v == null ? "" : v.toString()) + 28);
            }
            t.getColumnModel().getColumn(c).setPreferredWidth(Math.min(w, 340));
        }
    }

    static JScrollPane scroll(JTable t, int height) {
        JScrollPane sp = new JScrollPane(t); sp.setAlignmentX(Component.LEFT_ALIGNMENT); sp.setPreferredSize(new Dimension(300, height));
        sp.setBorder(BorderFactory.createLineBorder(BORDER, 1, true)); return sp;
    }

    /** Ô trong bảng của dòng đang chọn, hoặc null. */
    static String selected(JTable t, int column) {
        int i = t.getSelectedRow(); Object v = i < 0 ? null : t.getValueAt(i, column); return v == null ? null : v.toString();
    }

    static JSeparator divider() {
        JSeparator s = new JSeparator(); s.setForeground(BORDER); s.setAlignmentX(Component.LEFT_ALIGNMENT);
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1)); return s;
    }

    static void onChange(JTextComponent t, Runnable r) {
        t.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { r.run(); }
            public void removeUpdate(DocumentEvent e) { r.run(); }
            public void changedUpdate(DocumentEvent e) { r.run(); }
        });
    }

    /** Ô chỉ số trạng thái ở trang Tổng quan: nhãn nhỏ, giá trị lớn, chú thích. Dữ liệu lấy từ trạng thái thẻ thật. */
    static class Metric extends RoundPanel {
        private final JLabel value = label("–", 18f, true, MUTED), note = label(" ", T_CAPTION, false, MUTED);
        Metric(String caption, Glyph icon) {
            super(new BorderLayout(0, S2), SURFACE, ARC_CARD);
            setBorder(BorderFactory.createEmptyBorder(S4, S5, S4, S5));
            JLabel cap = label(caption, T_LABEL, true, MUTED); cap.setIcon(glyph(icon, 16, MUTED)); cap.setIconTextGap(S2);
            add(cap, BorderLayout.NORTH);
            JPanel v = column(); value.setAlignmentX(0); note.setAlignmentX(0); v.add(value); v.add(Box.createVerticalStrut(S1)); v.add(note);
            add(v, BorderLayout.CENTER);
        }
        void set(String text, String caption, Color c) { value.setText(text); value.setForeground(c); note.setText(caption); getAccessibleContext().setAccessibleName(value.getText() + ". " + caption); }
    }

    /** Hình thẻ thành viên: nền phẳng, chip, mã thẻ, tên, SĐT, ngày. */
    static class CardView extends JComponent {
        private static final String NO_ID = "HN0100000000000";
        private String id = NO_ID, name = "HỌ VÀ TÊN", phone = "", since = "";
        CardView() { setPreferredSize(new Dimension(340, 200)); setMinimumSize(new Dimension(300, 180)); }
        @Override public javax.accessibility.AccessibleContext getAccessibleContext() { if (accessibleContext == null) { accessibleContext = new AccessibleJComponent() { }; accessibleContext.setAccessibleName("Xem trước thẻ thành viên"); } return accessibleContext; }
        void set(String id, String name, String phone, String since) {
            this.id = id.length() != 15 ? NO_ID : id; this.name = name.isEmpty() ? "HỌ VÀ TÊN" : name.toUpperCase();
            this.phone = phone; this.since = since; repaint();
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(0x1E293B)); g.fillRoundRect(0, 0, w - 1, h - 1, 16, 16);
            g.setColor(new Color(0x334155)); g.drawRoundRect(0, 0, w - 1, h - 1, 16, 16);
            g.setColor(Color.WHITE);
            g.setFont(font(15f, true)); g.drawString("Music Box", 22, 36);
            g.setFont(font(11f, false)); g.setColor(new Color(0xCBD5E1)); g.drawString("Thẻ thành viên", 22, 52);
            g.setColor(new Color(0xE2B659)); g.fillRoundRect(22, 72, 40, 30, 6, 6);
            g.setColor(new Color(0x92702A)); g.drawRoundRect(22, 72, 40, 30, 6, 6); g.drawLine(22, 87, 62, 87); g.drawLine(42, 72, 42, 102);
            g.setColor(Color.WHITE);
            g.setFont(mono(22f).deriveFont(Font.BOLD));   // đơn vị · ngày cấp · thứ tự · số kiểm tra
            g.drawString(id.substring(0, 4) + " " + id.substring(4, 10) + " " + id.substring(10, 14) + " " + id.substring(14), 22, 138);
            g.setFont(font(14f, true)); g.drawString(truncate(g, name, w - 44), 22, h - 34);
            g.setFont(font(12f, false)); g.setColor(new Color(0xCBD5E1));
            g.drawString(phone, 22, h - 14);
            if (!since.isEmpty()) { String s = "Từ " + since; g.drawString(s, w - 22 - g.getFontMetrics().stringWidth(s), h - 14); }
            g.dispose();
        }
        private static String truncate(Graphics2D g, String s, int max) {
            while (g.getFontMetrics().stringWidth(s) > max && s.length() > 1) s = s.substring(0, s.length() - 2) + "…";
            return s;
        }
    }

    /** Hàng chấm số lần thử PIN còn lại. Chưa có dữ liệu thật (chưa kết nối / chưa phát hành) thì vẽ chấm rỗng xám. */
    static class Dots extends JComponent {
        private int left, max = 3; private boolean known;
        Dots() { setPreferredSize(new Dimension(88, 20)); }
        @Override public javax.accessibility.AccessibleContext getAccessibleContext() { if (accessibleContext == null) { accessibleContext = new AccessibleJComponent() { }; accessibleContext.setAccessibleName("Số lần thử PIN còn lại"); } return accessibleContext; }
        void set(int left, int max) { this.left = left; this.max = max; known = true; repaint(); }
        void clear() { known = false; repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            for (int i = 0; i < max; i++) {
                if (known && i < left) { g.setColor(left == 1 ? WARN_FILL : PRIMARY); g.fillOval(i * 28 + 1, 2, 16, 16); }
                else { g.setColor(known ? new Color(0xD1D5DB) : BORDER_STRONG); g.setStroke(new BasicStroke(known ? 1f : 1.5f)); g.drawOval(i * 28 + 1, 2, 15, 15); if (known) { g.setColor(new Color(0xE5E7EB)); g.fillOval(i * 28 + 2, 3, 14, 14); } }
            }
            g.dispose();
        }
    }
}
