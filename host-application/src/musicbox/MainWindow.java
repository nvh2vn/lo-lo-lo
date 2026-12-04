package musicbox;

import java.awt.*;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.nio.file.Paths;
import java.util.Random;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.text.*;

/** Giao diện Swing: UI -> CardService -> CardTransport. Mọi APDU hiện trong bảng nhật ký phía dưới. */
public final class MainWindow extends JFrame {
    private interface Action { void run() throws Exception; }

    private static final String[][] PAGES = {
        {"overview", "Tổng quan", "Trạng thái đầu đọc, thẻ và cách bắt đầu"},
        {"issue", "Phát hành thẻ", "Ghi hồ sơ và đặt PIN cho thẻ trống"},
        {"pin", "Mã PIN", "Xác thực, đổi PIN và theo dõi số lần thử"},
        {"profile", "Hồ sơ thành viên", "Đọc và cập nhật thông tin trên thẻ"},
        {"tech", "Bảo mật thẻ", "Dữ liệu mã hóa AES và xác thực thẻ bằng RSA"}};

    // Kết nối
    private final JComboBox<String> readerBox = new JComboBox<>();
    private final JButton connectBtn = Ui.primary("Kết nối thẻ");
    private final Ui.Pill connPill = new Ui.Pill("Chưa kết nối"), cardPill = new Ui.Pill("Thẻ: –"),
            authPill = new Ui.Pill("PIN: chưa xác thực"), realPill = new Ui.Pill("Thẻ thật: chưa kiểm");
    // Ô trạng thái ở trang Tổng quan (cùng nguồn dữ liệu với các chip)
    private final Ui.Metric mConn = new Ui.Metric("Đầu đọc", Ui.Glyph.PLUG), mCard = new Ui.Metric("Thẻ", Ui.Glyph.CARD),
            mAuth = new Ui.Metric("Mã PIN", Ui.Glyph.KEY), mReal = new Ui.Metric("Xác thực thẻ (RSA)", Ui.Glyph.SHIELD);
    // Khung chung
    private final CardLayout pageLayout = new CardLayout();
    private final PageHost pageHost = new PageHost(pageLayout);
    private final JLabel pageTitle = Ui.title(""), pageSub = Ui.body("");
    private final JLabel toastLabel = new JLabel();
    private final Ui.RoundPanel toast = new Ui.RoundPanel(new BorderLayout(), Color.WHITE, Ui.ARC_CARD);
    private Timer toastTimer;
    // Bảng nhật ký APDU (console)
    private final JTextPane log = new JTextPane();
    private final JScrollPane logPane = new JScrollPane(log);
    private final JButton logToggle = new JButton();
    private boolean logOpen = true;
    // Phát hành
    private final JTextField issueId = Ui.field(new JTextField(), "MB000001"), issueName = Ui.field(new JTextField(), "Nguyễn Văn A"),
            issuePhone = Ui.field(new JTextField(), "0912345678");
    private final JPasswordField issuePin = Ui.field(new JPasswordField(), "6 chữ số"), issuePin2 = Ui.field(new JPasswordField(), "Nhập lại PIN");
    private final Ui.CardView issuePreview = new Ui.CardView();
    // PIN
    private final JPasswordField verifyPin = Ui.field(new JPasswordField(), "Nhập PIN 6 số"), oldPin = Ui.field(new JPasswordField(), "PIN hiện tại"),
            newPin = Ui.field(new JPasswordField(), "PIN mới (6 số)"), newPin2 = Ui.field(new JPasswordField(), "Nhập lại PIN mới");
    private final Ui.Dots dots = new Ui.Dots();
    private final JLabel triesText = Ui.label("Chưa kết nối thẻ", Ui.T_BODY, false, Ui.MUTED);
    // Hồ sơ
    private final JTextField infoId = Ui.field(new JTextField(), ""), infoDate = Ui.field(new JTextField(), ""),
            infoName = Ui.field(new JTextField(), "Họ tên"), infoPhone = Ui.field(new JTextField(), "Số điện thoại");
    private final Ui.CardView infoPreview = new Ui.CardView();

    // Bảo mật thẻ
    private final JTextArea aesOut = techArea(), rsaOut = techArea();
    private final Ui.Pill rsaBadge = new Ui.Pill("Chưa xác thực");

    private TrustStore trust;
    private MemberRepository members;   // null khi chạy chế độ file cục bộ (không có db.properties)
    private CardService service;
    private CardTransport transport;
    private boolean authenticated;
    private final ButtonGroup navGroup = new ButtonGroup();
    private final Map<String, JToggleButton> navButtons = new HashMap<>();

    public MainWindow() {
        super("Music Box – Quản lý thẻ thông minh");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1020, 700));
        infoId.setEditable(false); infoDate.setEditable(false);
        issueId.setText(randomId());
        try {
            Db db = Db.load(Paths.get("db.properties"));
            if (db != null) { db.check(); trust = new TrustStore(db); members = new MemberRepository(db); }
            else trust = new TrustStore(Paths.get("data", "trusted-cards.properties"));
        }
        catch (IOException e) { throw new IllegalStateException("Không đọc được danh sách khóa tin cậy: " + e.getMessage(), e); }
        setupConsole();

        pageHost.add(overviewPage(), "overview");
        pageHost.add(issuePage(), "issue");
        pageHost.add(pinPage(), "pin");
        pageHost.add(profilePage(), "profile");
        pageHost.add(techPage(), "tech");

        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar(), BorderLayout.WEST);
        root.add(mainArea(), BorderLayout.CENTER);
        setContentPane(root);
        connectBtn.addActionListener(e -> run(this::toggleConnection));
        loadReaders();
        show("overview");
        addWindowListener(new java.awt.event.WindowAdapter() {   // không để nút điều hướng đầu tiên nhận focus lúc mở
            @Override public void windowOpened(java.awt.event.WindowEvent e) { root.requestFocusInWindow(); }
        });
        root.setFocusable(true);
        setPreferredSize(new Dimension(1180, 800));
        pack();
        setLocationRelativeTo(null);
    }

    /** Trang cuộn được: luôn bám theo chiều rộng khung nhìn, giãn đầy chiều cao khi còn chỗ, cuộn dọc khi cửa sổ thấp. */
    private static final class PageHost extends JPanel implements Scrollable {
        PageHost(LayoutManager l) { super(l); setOpaque(false); }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(r.height - 40, 40); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return getParent() != null && getParent().getHeight() > getPreferredSize().height; }
    }

    // ---------- Bố cục khung ----------
    private JComponent sidebar() {
        JPanel s = new JPanel(); s.setBackground(Ui.SIDEBAR); s.setLayout(new BoxLayout(s, BoxLayout.Y_AXIS));
        s.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Ui.BORDER),
                BorderFactory.createEmptyBorder(Ui.S6, Ui.S4, Ui.S4, Ui.S4)));
        s.setPreferredSize(new Dimension(236, 0));

        JPanel brand = new JPanel(new BorderLayout(Ui.S3, 0)); brand.setOpaque(false); brand.setAlignmentX(0);
        brand.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        brand.add(new JComponent() {
            { setPreferredSize(new Dimension(36, 36)); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Ui.aa(g);
                g.setColor(Ui.PRIMARY); g.fillRoundRect(0, 0, 36, 36, 10, 10);
                g.setColor(Color.WHITE); g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(15, 25, 15, 11); g.drawLine(15, 11, 25, 9); g.drawLine(25, 9, 25, 23);
                g.fillOval(10, 23, 7, 6); g.fillOval(21, 21, 7, 6); g.dispose();
            }
        }, BorderLayout.WEST);
        JPanel bt = Ui.column(); bt.add(Ui.label("Music Box", 16f, true, Ui.TEXT)); bt.add(Ui.label("Quản lý thẻ thông minh", Ui.T_CAPTION, false, Ui.MUTED_ON_SIDEBAR));
        brand.add(bt, BorderLayout.CENTER);
        s.add(brand); s.add(Box.createVerticalStrut(Ui.S6));

        addNav(s, "overview", Ui.Glyph.HOME);
        s.add(Box.createVerticalStrut(Ui.S4)); s.add(groupLabel("Quản lý thẻ"));
        addNav(s, "issue", Ui.Glyph.CARD); addNav(s, "pin", Ui.Glyph.KEY); addNav(s, "profile", Ui.Glyph.USER);
        s.add(Box.createVerticalStrut(Ui.S4)); s.add(groupLabel("Bảo mật"));
        addNav(s, "tech", Ui.Glyph.SHIELD);
        navButtons.get("overview").setSelected(true);

        s.add(Box.createVerticalGlue());
        JPanel conn = new JPanel(); conn.setLayout(new BoxLayout(conn, BoxLayout.Y_AXIS)); conn.setAlignmentX(0);
        conn.setBackground(Ui.SURFACE);
        conn.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Ui.BORDER, 1, true), BorderFactory.createEmptyBorder(Ui.S3, Ui.S3, Ui.S3, Ui.S3)));
        JLabel rl = Ui.label("Đầu đọc thẻ", Ui.T_LABEL, true, Ui.TEXT); rl.setAlignmentX(0);
        conn.add(rl); conn.add(Box.createVerticalStrut(Ui.S2));
        readerBox.setAlignmentX(0); readerBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        readerBox.putClientProperty("FlatLaf.style", "arc:8; borderColor:#CBD1D8; focusWidth:2");
        readerBox.setFont(Ui.font(Ui.T_CAPTION, false));
        readerBox.getAccessibleContext().setAccessibleName("Chọn đầu đọc thẻ");
        conn.add(readerBox); conn.add(Box.createVerticalStrut(Ui.S2));
        connectBtn.setAlignmentX(0); connectBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        conn.add(connectBtn); conn.add(Box.createVerticalStrut(Ui.S3));
        JPanel st = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); st.setOpaque(false); st.setAlignmentX(0); st.add(connPill);
        conn.add(st); conn.add(Box.createVerticalStrut(Ui.S2));
        JLabel store = Ui.label(members != null ? "Lưu trữ: database" : "Lưu trữ: file cục bộ", Ui.T_CAPTION, false, Ui.MUTED);
        store.setToolTipText(trust.where()); store.setAlignmentX(0); conn.add(store);
        conn.setMaximumSize(new Dimension(Integer.MAX_VALUE, conn.getPreferredSize().height));
        s.add(conn);
        return s;
    }

    private void addNav(JPanel s, String key, Ui.Glyph glyph) {
        String title = key;
        for (String[] p : PAGES) if (p[0].equals(key)) title = p[1];
        JToggleButton b = new Ui.NavButton(title, glyph);
        b.setAlignmentX(0);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        b.addActionListener(e -> show(key));
        navGroup.add(b); navButtons.put(key, b); s.add(b); s.add(Box.createVerticalStrut(Ui.S1));
    }

    private static JLabel groupLabel(String text) {
        JLabel l = Ui.label(text, Ui.T_CAPTION, true, Ui.MUTED_ON_SIDEBAR); l.setAlignmentX(0);
        l.setBorder(BorderFactory.createEmptyBorder(0, Ui.S3, Ui.S2, 0));
        return l;
    }

    private JComponent mainArea() {
        JPanel m = new JPanel(new BorderLayout(0, Ui.S4)); m.setBackground(Ui.BG);
        m.setBorder(BorderFactory.createEmptyBorder(Ui.S6, Ui.S8, Ui.S4, Ui.S8));

        JPanel titles = Ui.column(); pageTitle.setAlignmentX(0); pageSub.setAlignmentX(0);
        titles.add(pageTitle); titles.add(Box.createVerticalStrut(Ui.S1)); titles.add(pageSub);
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEFT, Ui.S2, 0)); pills.setOpaque(false); pills.setAlignmentX(0);
        pills.add(cardPill); pills.add(authPill); pills.add(realPill);
        titles.add(Box.createVerticalStrut(Ui.S3)); titles.add(pills);
        JPanel header = new JPanel(new BorderLayout()); header.setOpaque(false);
        header.add(titles, BorderLayout.CENTER);

        toastLabel.setFont(Ui.font(Ui.T_BODY, true));
        toast.setBorder(BorderFactory.createEmptyBorder(Ui.S3, Ui.S4, Ui.S3, Ui.S4));
        toast.add(toastLabel); toast.setVisible(false);
        JPanel top = new JPanel(new BorderLayout(0, Ui.S3)); top.setOpaque(false);
        top.add(header, BorderLayout.NORTH); top.add(toast, BorderLayout.SOUTH);

        JScrollPane pages = new JScrollPane(pageHost, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pages.setBorder(BorderFactory.createEmptyBorder()); pages.setOpaque(false); pages.getViewport().setOpaque(false);
        pages.getVerticalScrollBar().setUnitIncrement(24);

        m.add(top, BorderLayout.NORTH); m.add(pages, BorderLayout.CENTER); m.add(consolePanel(), BorderLayout.SOUTH);
        return m;
    }

    // ---------- Nhật ký APDU (console) ----------
    private SimpleAttributeSet styleName, styleCmd, styleOk, styleErr;

    private void setupConsole() {
        log.setEditable(false);
        log.setFont(Ui.mono(12.5f));
        log.setBackground(Ui.SURFACE); log.setForeground(Ui.TEXT);
        log.setBorder(BorderFactory.createEmptyBorder(Ui.S2, Ui.S3, Ui.S2, Ui.S3));
        log.getAccessibleContext().setAccessibleName("Nhật ký APDU");
        ((DefaultCaret) log.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
        styleName = style(Ui.MUTED, true); styleCmd = style(new Color(0x1D4ED8), false);
        styleOk = style(Ui.OK, false); styleErr = style(Ui.ERR, true);
        logPane.setBorder(BorderFactory.createEmptyBorder());
        logPane.setPreferredSize(new Dimension(0, 104));
        logToggle.putClientProperty("FlatLaf.style", "arc:6; borderWidth:0; background:#ffffff; hoverBackground:#F1F3F5; focusWidth:2; focusColor:#93B4F5; margin:4,8,4,8");
        logToggle.setFont(Ui.font(Ui.T_BODY, true)); logToggle.setHorizontalAlignment(SwingConstants.LEFT);
        logToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        logToggle.addActionListener(e -> { logOpen = !logOpen; updateLogToggle(); });
        updateLogToggle();
    }

    private static SimpleAttributeSet style(Color c, boolean bold) {
        SimpleAttributeSet a = new SimpleAttributeSet(); StyleConstants.setForeground(a, c); StyleConstants.setBold(a, bold); return a;
    }

    private void updateLogToggle() {
        logToggle.setText("Nhật ký APDU"); logToggle.setIcon(Ui.chevron(logOpen)); logToggle.setIconTextGap(Ui.S2);
        logToggle.getAccessibleContext().setAccessibleName((logOpen ? "Thu gọn" : "Mở rộng") + " nhật ký APDU");
        logPane.setVisible(logOpen);
        revalidate(); repaint();
    }

    private JComponent consolePanel() {
        Ui.RoundPanel c = new Ui.RoundPanel(new BorderLayout(), Ui.SURFACE, Ui.ARC_CARD);
        c.setBorder(BorderFactory.createEmptyBorder(Ui.S1, Ui.S1, Ui.S1, Ui.S1));
        JPanel bar = new JPanel(new BorderLayout()); bar.setOpaque(false);
        bar.add(logToggle, BorderLayout.WEST);
        bar.add(Ui.label("PIN được che khi ghi nhật ký", Ui.T_CAPTION, false, Ui.MUTED), BorderLayout.EAST);
        bar.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, Ui.S3));
        c.add(bar, BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout()); body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(Ui.S1, Ui.S1, Ui.S1, Ui.S1));
        body.add(logPane, BorderLayout.CENTER);
        c.add(body, BorderLayout.CENTER);
        return c;
    }

    /** Ghi nhật ký: cùng nội dung như trước, chỉ thêm màu: lệnh (xanh dương), phản hồi 9000 (xanh lá), phản hồi lỗi (đỏ). */
    private void logApdu(String name, String cmd, String resp) {
        int i = resp.lastIndexOf("   [");
        boolean ok = (i >= 0 ? resp.substring(0, i) : resp).endsWith("90 00");
        StyledDocument d = log.getStyledDocument();
        try {
            d.insertString(d.getLength(), "[" + name + "]\n", styleName);
            d.insertString(d.getLength(), "  >> " + cmd + "\n", styleCmd);
            d.insertString(d.getLength(), "  << " + resp + "\n", ok ? styleOk : styleErr);
        } catch (BadLocationException ignored) { }
    }

    private void show(String key) {
        pageLayout.show(pageHost, key);
        JToggleButton nb = navButtons.get(key); if (nb != null) nb.setSelected(true);
        for (String[] p : PAGES) if (p[0].equals(key)) { pageTitle.setText(p[1]); pageSub.setText(p[2]); }
    }

    // ---------- Các trang ----------
    /** Thẻ có tiêu đề và mô tả ngắn; trả về cột bên trong để thêm nội dung. */
    private static JPanel cardColumn(Ui.RoundPanel card, String title, String sub) {
        JPanel c = Ui.column();
        JLabel t = Ui.section(title); t.setAlignmentX(0); c.add(t);
        if (sub != null) { c.add(Box.createVerticalStrut(Ui.S1)); JLabel s = Ui.paragraph(sub, 300); s.setAlignmentX(0); c.add(s); }
        c.add(Box.createVerticalStrut(Ui.S4));
        card.add(c, BorderLayout.CENTER);
        return c;
    }

    private JComponent overviewPage() {
        JPanel metrics = new JPanel(new GridLayout(1, 4, Ui.S3, 0)); metrics.setOpaque(false);
        metrics.add(mConn); metrics.add(mCard); metrics.add(mAuth); metrics.add(mReal);
        setConn("Chưa kết nối", Ui.MUTED); setCard("–", Ui.MUTED); setAuth("Chưa xác thực", Ui.MUTED); setReal("Chưa kiểm", Ui.MUTED);

        Ui.RoundPanel start = Ui.card(new BorderLayout());
        JPanel sc = cardColumn(start, "Bắt đầu nhanh", null);
        sc.add(stepRow("1", "Kết nối", "Bật simulator JCIDE, chọn đầu đọc ở thanh bên rồi bấm “Kết nối thẻ”.", null));
        sc.add(Box.createVerticalStrut(Ui.S4));
        sc.add(stepRow("2", "Phát hành", "Nhập mã thẻ, họ tên, SĐT và đặt PIN 6 số cho thẻ trống.", "issue"));
        sc.add(Box.createVerticalStrut(Ui.S4));
        sc.add(stepRow("3", "Sử dụng", "Xác thực PIN để đọc/sửa hồ sơ. Sai PIN 3 lần thẻ tự khóa.", "pin"));

        Ui.RoundPanel about = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(about, "Thẻ thành viên cho Music Box", null);
        JLabel d = Ui.paragraph("Hồ sơ khách nằm ngay trên thẻ Java Card, mã hóa AES và bảo vệ bằng PIN. Thẻ chứng minh mình là thẻ thật bằng chữ ký RSA. Phần mềm gửi lệnh APDU tới thẻ qua PC/SC.", 300);
        d.setAlignmentX(0); ac.add(d); ac.add(Box.createVerticalStrut(Ui.S4)); ac.add(Ui.divider()); ac.add(Box.createVerticalStrut(Ui.S4));
        JLabel soon = Ui.label("Sắp có", Ui.T_LABEL, true, Ui.TEXT); soon.setAlignmentX(0); ac.add(soon); ac.add(Box.createVerticalStrut(Ui.S1));
        JLabel sl = Ui.paragraph("Cơ sở dữ liệu thành viên và phòng · Nạp tiền, thanh toán theo giờ hát · Điểm thưởng, hạng thành viên · Báo cáo doanh thu", 300);
        sl.setAlignmentX(0); ac.add(sl);

        JPanel p = new JPanel(new BorderLayout(0, Ui.S4)); p.setOpaque(false);
        p.add(metrics, BorderLayout.NORTH);
        p.add(twoColumn(start, about), BorderLayout.CENTER);
        return p;
    }

    private JComponent stepRow(String n, String title, String body, String page) {
        JPanel r = new JPanel(new BorderLayout(Ui.S3, 0)); r.setOpaque(false); r.setAlignmentX(0);
        JLabel badge = new JLabel(n, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Ui.aa(g); g.setColor(Ui.SELECTED); g.fillOval(0, 0, getWidth() - 1, getHeight() - 1); g.dispose(); super.paintComponent(g0);
            }
        };
        badge.setFont(Ui.font(Ui.T_BODY, true)); badge.setForeground(Ui.PRIMARY); badge.setPreferredSize(new Dimension(28, 28));
        JPanel top = new JPanel(new BorderLayout()); top.setOpaque(false); top.add(badge, BorderLayout.NORTH);
        JPanel t = Ui.column();
        JPanel tr = new JPanel(new BorderLayout()); tr.setOpaque(false); tr.setAlignmentX(0);
        tr.add(Ui.label(title, Ui.T_BODY + 1, true, Ui.TEXT), BorderLayout.WEST);
        if (page != null) {
            JButton go = Ui.link("Mở trang " + pageName(page));
            go.addActionListener(e -> show(page));
            tr.add(go, BorderLayout.EAST);
        }
        tr.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        t.add(tr); t.add(Box.createVerticalStrut(Ui.S1));
        JLabel bl = Ui.paragraph(body, 270); bl.setAlignmentX(0); t.add(bl);
        r.add(top, BorderLayout.WEST); r.add(t, BorderLayout.CENTER);
        return r;
    }

    private static String pageName(String key) { for (String[] p : PAGES) if (p[0].equals(key)) return p[1]; return key; }

    private JComponent issuePage() {
        JButton gen = Ui.secondary("Tạo mã mới"), go = Ui.primary("Phát hành thẻ");
        gen.addActionListener(e -> issueId.setText(randomId()));
        Runnable preview = () -> issuePreview.set(issueId.getText().trim(), issueName.getText().trim(), issuePhone.getText().trim(), "");
        for (JTextField f : new JTextField[] {issueId, issueName, issuePhone}) Ui.onChange(f, preview);
        preview.run();
        go.addActionListener(e -> run(() -> {
            needCard();
            String pin = new String(issuePin.getPassword());
            if (!pin.equals(new String(issuePin2.getPassword()))) throw new IllegalArgumentException("Hai lần nhập PIN không khớp.");
            service.issue(pin, issueId.getText().trim(), issueName.getText().trim(), issuePhone.getText().trim());
            issuePin.setText(""); issuePin2.setText("");
            refreshStatus();
            say("Đã phát hành thẻ, sinh khóa AES/RSA trên thẻ và đăng ký khóa công khai. Sang “Mã PIN” để xác thực." + saveMember(issueId.getText().trim(), issueName.getText().trim(), issuePhone.getText().trim(), java.time.LocalDate.now()), true);
        }));

        issuePin2.addActionListener(e -> go.doClick());
        Ui.RoundPanel form = Ui.card(new BorderLayout());
        JPanel c = cardColumn(form, "Thông tin thành viên", "Điền hồ sơ và PIN cho thẻ trống.");
        JPanel idRow = new JPanel(new BorderLayout(Ui.S2, 0)); idRow.setOpaque(false);
        idRow.add(issueId, BorderLayout.CENTER); idRow.add(gen, BorderLayout.EAST);
        c.add(Ui.block("Mã thẻ (8 ký tự)", idRow));
        c.add(Ui.block("Họ tên", issueName)); c.add(Ui.block("Số điện thoại", issuePhone));
        c.add(Ui.pair(Ui.block("PIN (6 chữ số)", issuePin), Ui.block("Nhập lại PIN", issuePin2)));
        c.add(Ui.buttonRow(go));
        return twoColumn(form, previewColumn(issuePreview, "Xem trước thẻ sẽ được phát hành"));
    }

    private JComponent pinPage() {
        JButton verify = Ui.primary("Xác thực PIN"), change = Ui.primary("Đổi PIN"), refresh = Ui.secondary("Kiểm tra số lần thử");
        verify.addActionListener(e -> run(() -> {
            needCard();
            try { service.verifyPin(new String(verifyPin.getPassword())); authenticated = true; verifyPin.setText(""); refreshStatus(); say("PIN đúng. Đã mở quyền đọc/sửa hồ sơ.", true); }
            catch (ApduException ex) { authenticated = false; refreshStatus(); throw ex; }
        }));
        change.addActionListener(e -> run(() -> {
            needCard();
            if (!new String(newPin.getPassword()).equals(new String(newPin2.getPassword())))
                throw new IllegalArgumentException("Hai lần nhập PIN mới không khớp.");
            try { service.changePin(new String(oldPin.getPassword()), new String(newPin.getPassword())); }
            finally { authenticated = false; oldPin.setText(""); newPin.setText(""); newPin2.setText(""); refreshStatus(); }
            say("Đã đổi PIN. Cần xác thực lại bằng PIN mới.", true);
        }));
        refresh.addActionListener(e -> run(() -> { needCard(); refreshStatus(); }));
        verifyPin.addActionListener(e -> verify.doClick()); newPin2.addActionListener(e -> change.doClick());

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(a, "Xác thực PIN", "Nhập PIN để mở quyền đọc và sửa hồ sơ.");
        ac.add(Ui.block("Số lần thử còn lại", dotsRow()));
        ac.add(Ui.block("Mã PIN", verifyPin));
        ac.add(Ui.buttonRow(verify, refresh));

        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = cardColumn(b, "Đổi PIN", "Sau khi đổi, cần xác thực lại bằng PIN mới.");
        bc.add(Ui.block("PIN hiện tại", oldPin)); bc.add(Ui.block("PIN mới", newPin)); bc.add(Ui.block("Nhập lại PIN mới", newPin2));
        bc.add(Ui.buttonRow(change));
        return twoColumn(a, b);
    }

    private JComponent dotsRow() {
        JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); r.setOpaque(false);
        r.add(dots); r.add(Box.createHorizontalStrut(Ui.S3)); r.add(triesText);
        return r;
    }

    private JComponent profilePage() {
        JButton read = Ui.primary("Đọc hồ sơ từ thẻ"), save = Ui.secondary("Lưu họ tên / SĐT");
        read.addActionListener(e -> run(() -> {
            needCard();
            Profile p = service.readProfile();
            infoId.setText(p.memberId); infoDate.setText(p.registered.toString());
            infoName.setText(p.name); infoPhone.setText(p.phone);
            infoPreview.set(p.memberId, p.name, p.phone, since(infoDate.getText()));
            say("Đã đọc hồ sơ từ thẻ." + saveMember(p.memberId, p.name, p.phone, p.registered), true);
        }));
        save.addActionListener(e -> run(() -> {
            needCard();
            service.updateProfile(infoName.getText().trim(), infoPhone.getText().trim());
            infoPreview.set(infoId.getText(), infoName.getText().trim(), infoPhone.getText().trim(), since(infoDate.getText()));
            say("Đã cập nhật hồ sơ trên thẻ." + (infoId.getText().isEmpty() ? (members != null ? " Chưa đọc hồ sơ nên chưa đồng bộ database." : "")
                    : saveMember(infoId.getText(), infoName.getText().trim(), infoPhone.getText().trim(), java.time.LocalDate.parse(infoDate.getText()))), true);
        }));
        infoPhone.addActionListener(e -> save.doClick());
        Ui.RoundPanel form = Ui.card(new BorderLayout());
        JPanel c = cardColumn(form, "Thông tin thành viên", "Cần xác thực PIN ở trang “Mã PIN” trước. Mã thẻ và ngày đăng ký không sửa được.");
        c.add(Ui.block("Mã thẻ (chỉ đọc)", infoId)); c.add(Ui.block("Ngày đăng ký (chỉ đọc)", infoDate));
        c.add(Ui.block("Họ tên", infoName)); c.add(Ui.block("Số điện thoại", infoPhone));
        c.add(Ui.buttonRow(read, save));
        return twoColumn(form, previewColumn(infoPreview, "Hồ sơ đang lưu trên thẻ"));
    }

    private JComponent techPage() {
        JButton readEnc = Ui.primary("Đọc dữ liệu mã hóa"), auth = Ui.primary("Xác thực thẻ"), fake = Ui.secondary("Thử thẻ giả");
        readEnc.addActionListener(e -> run(() -> {
            needCard();
            byte[] d = service.encryptedData();
            aesOut.setText("IV (16 byte, đổi mỗi lần ghi):\n" + hex(d, 0, 16)
                    + "\n\nCiphertext (80 byte) trong EEPROM:\n" + hex(d, 16, 80)
                    + "\n\nHồ sơ không được lưu dạng rõ. Khóa AES-128 sinh ngẫu nhiên trên thẻ, không có lệnh nào đọc được khóa.");
            say("Đã đọc IV và ciphertext từ thẻ.", true);
        }));
        auth.addActionListener(e -> run(() -> authenticate(false)));
        fake.addActionListener(e -> run(() -> authenticate(true)));

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(a, "Mã hóa hồ sơ: AES-128-CBC", "Thẻ mã hóa hồ sơ trước khi ghi vào EEPROM, mỗi lần ghi dùng IV ngẫu nhiên mới.");
        ac.add(Ui.buttonRow(readEnc)); ac.add(Box.createVerticalStrut(Ui.S3));
        ac.add(outputBox(aesOut));

        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = cardColumn(b, "Xác thực thẻ: RSA-2048", "Máy gửi thử thách ngẫu nhiên, thẻ ký bằng khóa riêng, máy kiểm bằng khóa công khai đã đăng ký lúc phát hành.");
        bc.add(Ui.buttonRow(auth, fake)); bc.add(Box.createVerticalStrut(Ui.S3));
        JPanel res = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); res.setOpaque(false); res.setAlignmentX(0);
        res.add(Ui.label("Kết quả xác thực:  ", Ui.T_LABEL, true, Ui.TEXT)); res.add(rsaBadge);
        bc.add(res); bc.add(Box.createVerticalStrut(Ui.S3));
        bc.add(outputBox(rsaOut));
        return twoColumn(a, b);
    }

    private static JComponent outputBox(JTextArea area) {
        JScrollPane sp = new JScrollPane(area);
        sp.setAlignmentX(0); sp.setPreferredSize(new Dimension(300, 210));
        sp.setBorder(BorderFactory.createLineBorder(Ui.BORDER, 1, true));
        return sp;
    }

    private void authenticate(boolean tamper) throws Exception {
        needCard();
        CardService.AuthResult r = service.authenticateCard(tamper);
        rsaOut.setText("Mã thẻ: " + r.cardId + (tamper ? "\nChế độ: MÔ PHỎNG THẺ GIẢ (sửa 1 bit chữ ký)" : "")
                + (r.nonce == null ? "" : "\n\nThử thách (nonce 32 byte):\n" + hex(r.nonce, 0, r.nonce.length)
                + "\n\nChữ ký 256 byte:\n" + hex(r.signature, 0, r.signature.length))
                + "\n\nKết quả: " + r.message);
        setReal(r.ok ? "Hợp lệ" : "KHÔNG hợp lệ", r.ok ? Ui.OK : Ui.ERR);
        rsaBadge.set(r.ok ? "Hợp lệ" : "Không hợp lệ", r.ok ? Ui.OK : Ui.ERR);
        say(r.message, r.ok);
    }

    private static JTextArea techArea() {
        JTextArea t = new JTextArea(); t.setEditable(false); t.setLineWrap(true);
        t.setFont(Ui.mono(12.5f)); t.setBackground(Ui.BG); t.setForeground(Ui.TEXT);
        t.setBorder(BorderFactory.createEmptyBorder(Ui.S2, Ui.S3, Ui.S2, Ui.S3));
        t.putClientProperty("JTextField.placeholderText", "Chưa có dữ liệu. Chạy thao tác ở phía trên để xem kết quả thật từ thẻ.");
        return t;
    }

    private static String hex(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append(String.format("%02X", b[off + i])).append(i % 16 == 15 ? "\n" : " ");
        return sb.toString().trim();
    }

    private static JPanel previewColumn(Ui.CardView v, String caption) {
        JPanel p = Ui.column();
        JLabel l = Ui.label(caption, Ui.T_LABEL, true, Ui.TEXT); l.setAlignmentX(0); v.setAlignmentX(0);
        p.add(l); p.add(Box.createVerticalStrut(Ui.S3)); p.add(v);
        return p;
    }

    private static JComponent twoColumn(JComponent left, JComponent right) {
        JPanel p = new JPanel(new GridLayout(1, 2, Ui.S4, 0)); p.setOpaque(false);
        JPanel l = new JPanel(new BorderLayout()); l.setOpaque(false); l.add(left, BorderLayout.NORTH);
        JPanel r = new JPanel(new BorderLayout()); r.setOpaque(false); r.add(right, BorderLayout.NORTH);
        p.add(l); p.add(r);
        return p;
    }

    // ---------- Kết nối và trạng thái (chip tiêu đề + ô Tổng quan cùng một nguồn) ----------
    private void setConn(String v, Color c) {
        connPill.set(v, c);
        mConn.set(v, "Đã kết nối".equals(v) ? String.valueOf(readerBox.getSelectedItem()) : "Chọn đầu đọc ở thanh bên", c);
    }
    private void setCard(String v, Color c) {
        cardPill.set("Thẻ: " + v, c);
        mCard.set("–".equals(v) ? "Chưa có dữ liệu" : v, "–".equals(v) ? "Kết nối để xem trạng thái" : "Trạng thái phát hành trên thẻ", c);
    }
    private void setAuth(String v, Color c) { setAuth(v, null, c); }
    private void setAuth(String v, String note, Color c) {
        authPill.set("PIN: " + v.toLowerCase(), c);
        mAuth.set(v, note != null ? note : "Kết nối để biết số lần thử", c);
    }
    private void setReal(String v, Color c) {
        realPill.set("Thẻ thật: " + v.toLowerCase(), c);
        mReal.set(v, "Chưa kiểm".equals(v) ? "Chưa chạy xác thực thẻ" : "Kết quả lần kiểm gần nhất", c);
    }

    private void loadReaders() {
        try {
            List<String> names = PcscTransport.readers();
            readerBox.removeAllItems();
            for (String n : names) readerBox.addItem(n);
            if (names.isEmpty()) setConn("Không có đầu đọc", Ui.ERR); else setConn("Chưa kết nối", Ui.MUTED);
        } catch (IOException e) { setConn("Lỗi PC/SC", Ui.ERR); }
    }

    private void toggleConnection() throws Exception {
        if (service != null) { disconnect(); say("Đã ngắt kết nối.", true); return; }
        if (readerBox.getSelectedItem() == null) throw new IOException("Chưa chọn đầu đọc.");
        transport = new PcscTransport((String) readerBox.getSelectedItem());
        try {
            service = new CardService(transport, (name, cmd, resp) -> logApdu(name, cmd, resp), trust);
        } catch (Exception e) { transport.close(); transport = null; throw e; }
        connectBtn.setText("Ngắt kết nối");
        refreshStatus();
        say("Đã kết nối thẻ.", true);
    }

    private void disconnect() {
        if (transport != null) transport.close();
        transport = null; service = null; authenticated = false;
        connectBtn.setText("Kết nối thẻ");
        setConn("Chưa kết nối", Ui.MUTED); setCard("–", Ui.MUTED); setAuth("Chưa xác thực", Ui.MUTED); setReal("Chưa kiểm", Ui.MUTED);
        rsaBadge.set("Chưa xác thực", Ui.MUTED);
        dots.clear(); triesText.setText("Chưa kết nối thẻ");
    }

    private void refreshStatus() throws Exception {
        CardService.PinStatus s = service.pinStatus();
        setConn("Đã kết nối", Ui.OK);
        if (!s.issued) { setCard("Thẻ trống", Ui.WARN); setAuth("Chưa đặt", "Phát hành thẻ để đặt PIN", Ui.MUTED); dots.clear(); triesText.setText("Thẻ chưa phát hành"); return; }
        setCard(s.triesLeft == 0 ? "Bị khóa" : "Đã phát hành", s.triesLeft == 0 ? Ui.ERR : Ui.OK);
        String tries = s.triesLeft == 0 ? "PIN đã bị khóa" : "Còn " + s.triesLeft + "/" + s.maxTries + " lần thử";
        setAuth(authenticated ? "Đã xác thực" : "Chưa xác thực", tries, authenticated ? Ui.OK : s.triesLeft == 0 ? Ui.ERR : Ui.MUTED);
        dots.set(s.triesLeft, s.maxTries);
        triesText.setText(s.triesLeft == 0 ? "PIN đã bị khóa" : "Còn " + s.triesLeft + "/" + s.maxTries + " lần");
    }

    // ---------- Hàm dùng chung ----------
    private void needCard() throws IOException {
        if (service == null) throw new IOException("Chưa kết nối thẻ. Hãy bấm “Kết nối thẻ” ở thanh bên.");
    }

    /** Chạy một thao tác và hiện lỗi bằng tiếng Việt thay vì để ngoại lệ lọt ra. */
    private void run(Action a) {
        busy(true);
        SwingUtilities.invokeLater(() -> {   // để thanh "Đang xử lý" kịp vẽ trước khi gọi thẻ
            try { a.run(); }
            catch (ApduException | IllegalArgumentException | IllegalStateException | IOException e) { say(e.getMessage(), false); }
            catch (Exception e) { say("Lỗi: " + e, false); }
            finally { busy(false); }
        });
    }

    private void busy(boolean on) {
        setCursor(Cursor.getPredefinedCursor(on ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
        connectBtn.setEnabled(!on);
        if (on) {
            if (toastTimer != null) toastTimer.stop();
            toastLabel.setIcon(null); toastLabel.setText("Đang xử lý…"); toastLabel.setForeground(Ui.MUTED);
            toast.tint(Color.WHITE, Ui.BORDER); toast.setVisible(true); toast.revalidate(); toast.paintImmediately(0, 0, toast.getWidth(), toast.getHeight());
        }
    }

    /** Banner thông báo tự ẩn sau 5 giây (lỗi: 9 giây). */
    private void say(String msg, boolean ok) {
        Color c = ok ? Ui.OK : Ui.ERR;
        toastLabel.setText("<html><div style='width:390px'>" + msg.replace("<", "&lt;") + "</div></html>");
        toastLabel.setForeground(c); toastLabel.setIcon(Ui.statusIcon(ok, 20)); toastLabel.setIconTextGap(Ui.S3);
        toastLabel.getAccessibleContext().setAccessibleName((ok ? "Thành công: " : "Lỗi: ") + msg);
        Ui.Tone t = ok ? Ui.Tone.OK : Ui.Tone.ERR;
        toast.tint(t.bg, t.border);
        toast.setVisible(true);
        if (toastTimer != null) toastTimer.stop();
        toastTimer = new Timer(ok ? 5000 : 9000, e -> toast.setVisible(false)); toastTimer.setRepeats(false); toastTimer.start();
        toast.revalidate(); toast.repaint();
    }

    /** Lưu khách vào database (nếu đang dùng database). Thẻ là nguồn gốc; lỗi database chỉ cảnh báo, không làm hỏng thao tác trên thẻ. */
    private String saveMember(String cardId, String name, String phone, java.time.LocalDate registered) {
        if (members == null) return "";
        try { members.save(cardId, name, phone, registered); return " Đã lưu khách vào database."; }
        catch (IOException e) { return " Cảnh báo: chưa lưu được vào database (" + e.getMessage() + ")."; }
    }

    /** "2026-12-03" -> "12/2026". */
    private static String since(String iso) { return iso.length() >= 7 ? iso.substring(5, 7) + "/" + iso.substring(0, 4) : ""; }

    private static String randomId() { return String.format("MB%06d", new Random().nextInt(1_000_000)); }
}
