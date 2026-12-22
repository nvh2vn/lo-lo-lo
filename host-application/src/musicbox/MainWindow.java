package musicbox;

import java.awt.*;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.nio.file.Paths;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.text.*;

/** Giao diện Swing: UI -> CardService -> CardTransport. Mọi APDU hiện trong bảng nhật ký phía dưới. */
public final class MainWindow extends JFrame {
    interface Action { void run() throws Exception; }

    /** Một trang nằm ở lớp riêng (Ví, Phiên hát, Khách hàng, Bài hát, Báo cáo). */
    interface Page {
        JComponent view();
        /** Trang vừa được mở. */
        default void shown() throws Exception { }
        /** Đổi sang thẻ khác hoặc ngắt thẻ: phải xóa dữ liệu của thẻ cũ. */
        default void cardChanged() { }
    }

    /** Một thẻ đang cắm. Mỗi thẻ có kết nối, kênh mã hóa và trạng thái PIN riêng (trong CardService). */
    private static final class Slot {
        final String reader; final CardTransport transport; final CardService service;
        String cardId = "", state = "–"; Boolean real;
        Slot(String r, CardTransport t, CardService s) { reader = r; transport = t; service = s; }
    }

    private static final String[][] PAGES = {
        {"overview", "Tổng quan", "Trạng thái đầu đọc, thẻ và cách bắt đầu"},
        {"room", "Phiên hát", "Mở phòng, chốt giờ và thanh toán bằng thẻ"},
        {"wallet", "Ví tiền", "Số dư, điểm, nạp tiền và lịch sử giao dịch"},
        {"song", "Bài hát", "Danh mục bài hát và bài yêu thích lưu trên thẻ"},
        {"member", "Khách hàng", "Tìm khách, báo mất, thu hồi và cấp lại thẻ"},
        {"report", "Báo cáo", "Doanh thu và nhật ký thao tác"},
        {"issue", "Phát hành thẻ", "Ghi hồ sơ lên thẻ trống, thẻ tự sinh khóa"},
        {"pin", "Mã PIN", "Xác thực, đổi PIN và theo dõi số lần thử"},
        {"profile", "Hồ sơ thành viên", "Đọc và cập nhật thông tin trên thẻ"},
        {"tech", "Bảo mật thẻ", "Dữ liệu mã hóa AES, xác thực RSA và kênh mã hóa thẻ – máy"},
        {"admin", "Tài khoản", "Tài khoản đăng nhập và phân quyền"},
        {"unlock", "Mở khóa thẻ", "Đối chiếu ảnh người đến mở khóa, rồi mở khóa bằng PUK"}};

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
    private final JTextField issueId = Ui.field(new JTextField(), "Mã thẻ"), issueName = Ui.field(new JTextField(), "Nguyễn Văn A"),
            issuePhone = Ui.field(new JTextField(), "0912345678");
    private final Ui.CardView issuePreview = new Ui.CardView();
    private byte[] issuePhotoBytes;
    private final JLabel issuePhotoView = new JLabel("Chưa chọn ảnh", SwingConstants.CENTER);
    // Hồ sơ: ảnh
    private final JLabel infoPhotoView = new JLabel("Chưa có ảnh", SwingConstants.CENTER);
    // Mở khóa
    private final JLabel unlockPhotoView = new JLabel("Chưa đọc thẻ", SwingConstants.CENTER);
    private final JLabel unlockInfo = Ui.paragraph("Kết nối thẻ rồi bấm “Đọc thẻ cần mở khóa”.", 300);
    private final JCheckBox unlockConfirm = new JCheckBox("Tôi đã đối chiếu ảnh với người đến mở khóa (kèm giấy tờ tùy thân)");
    private final JPasswordField unlockPw = Ui.field(new JPasswordField(), "Mật khẩu của bạn để xác nhận");
    private String unlockCardId;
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
    private final JTextArea aesOut = techArea(), rsaOut = techArea(), channelOut = techArea();
    private final Ui.Pill rsaBadge = new Ui.Pill("Chưa xác thực");

    private static final java.security.SecureRandom RNG = new java.security.SecureRandom();
    final Session session;
    private final UserStore users;
    private final AuthService auth;
    private final Runnable onLogout;
    // Quản trị: tài khoản
    private final DefaultListModel<String> userModel = new DefaultListModel<>();
    private final JList<String> userList = new JList<>(userModel);
    private final JTextField newUser = Ui.field(new JTextField(), "tên đăng nhập, ví dụ nv.lan");
    private final JPasswordField newUserPw = Ui.field(new JPasswordField(), "Mật khẩu (tối thiểu 8 ký tự)"), newUserPw2 = Ui.field(new JPasswordField(), "Nhập lại mật khẩu");
    private final JComboBox<String> newUserRole = new JComboBox<>(new String[] {Session.Role.STAFF.label, Session.Role.ADMIN.label});

    private TrustStore trust;
    private PhotoStore photos;
    private MemberRepository members;   // null khi chạy chế độ file cục bộ (không có db.properties)
    /** Nghiệp vụ phòng, ví, báo cáo; null khi chạy chế độ file cục bộ. */
    ShopService shop;
    private final Map<String, Slot> slots = new java.util.LinkedHashMap<>();   // tên đầu đọc -> thẻ đang cắm
    private Slot current;
    private CardService service;        // của thẻ đang chọn (current), null nếu chưa cắm
    private boolean switching;
    private final JPanel cardTabs = new JPanel(new FlowLayout(FlowLayout.LEFT, Ui.S2, 0));
    private final JTable cardTable = Ui.table("Đầu đọc", "Mã thẻ", "Trạng thái", "PIN", "Thẻ thật (RSA)");
    private final Map<String, Page> extraPages = new java.util.LinkedHashMap<>();
    private final ButtonGroup navGroup = new ButtonGroup();
    private final Map<String, JToggleButton> navButtons = new HashMap<>();

    public MainWindow(Session session, UserStore users, AuthService auth, Runnable onLogout) {
        super("Music Box – Quản lý thẻ thông minh");
        this.session = session; this.users = users; this.auth = auth; this.onLogout = onLogout;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1020, 700));
        infoId.setEditable(false); infoDate.setEditable(false);
        try {
            Db db = Db.load(Paths.get("db.properties"));
            if (db != null) { db.check(); trust = new TrustStore(db); members = new MemberRepository(db); photos = new PhotoStore(db);
                shop = new ShopService(new ShopStore(db), trust); }
            else { trust = new TrustStore(Paths.get("data", "trusted-cards.properties")); photos = new PhotoStore(Paths.get("data", "photos")); }
        }
        catch (IOException e) { throw new IllegalStateException("Không đọc được danh sách khóa tin cậy: " + e.getMessage(), e); }
        setupConsole();
        issueId.setEditable(false); issueId.setText(nextId());

        pageHost.add(overviewPage(), "overview");
        pageHost.add(issuePage(), "issue");
        pageHost.add(pinPage(), "pin");
        pageHost.add(profilePage(), "profile");
        pageHost.add(techPage(), "tech");
        pageHost.add(adminPage(), "admin");
        pageHost.add(unlockPage(), "unlock");
        if (shop != null) {
            extraPages.put("room", new RoomPage(this)); extraPages.put("wallet", new WalletPage(this)); extraPages.put("song", new SongPage(this));
            extraPages.put("member", new MemberPage(this));
            if (session.can(Session.Perm.REPORTS)) extraPages.put("report", new ReportPage(this));
            extraPages.forEach((k, p) -> pageHost.add(p.view(), k));
        }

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
        setPreferredSize(new Dimension(1240, 860));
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

        JPanel nav = new PageHost(null); nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
        addNav(nav, "overview", Ui.Glyph.HOME);
        if (shop != null) {
            nav.add(Box.createVerticalStrut(Ui.S3)); nav.add(groupLabel("Quầy"));
            addNav(nav, "room", Ui.Glyph.ROOM); addNav(nav, "wallet", Ui.Glyph.WALLET); addNav(nav, "song", Ui.Glyph.NOTE); addNav(nav, "member", Ui.Glyph.USER);
        }
        nav.add(Box.createVerticalStrut(Ui.S3)); nav.add(groupLabel("Thẻ"));
        addNav(nav, "issue", Ui.Glyph.CARD); addNav(nav, "pin", Ui.Glyph.KEY); addNav(nav, "profile", Ui.Glyph.USER); addNav(nav, "tech", Ui.Glyph.SHIELD);
        if (session.can(Session.Perm.MANAGE_USERS)) {
            nav.add(Box.createVerticalStrut(Ui.S3)); nav.add(groupLabel("Quản trị"));
            addNav(nav, "unlock", Ui.Glyph.KEY); if (shop != null) addNav(nav, "report", Ui.Glyph.CHART); addNav(nav, "admin", Ui.Glyph.USER);
        }
        JScrollPane navScroll = new JScrollPane(nav, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        navScroll.setBorder(BorderFactory.createEmptyBorder()); navScroll.setOpaque(false); navScroll.getViewport().setOpaque(false); navScroll.setAlignmentX(0);
        s.add(navScroll);
        navButtons.get("overview").setSelected(true);

        s.add(Box.createVerticalStrut(Ui.S2));
        JPanel who = new JPanel(new BorderLayout(Ui.S2, 0)); who.setOpaque(false); who.setAlignmentX(0);
        JLabel wl = Ui.label(session.username + " · " + session.role.label, Ui.T_CAPTION, true, Ui.TEXT);
        JButton out = Ui.link("Đăng xuất");
        out.addActionListener(e -> { dispose(); closeAll(); onLogout.run(); });
        JButton pw = Ui.link("Đổi mật khẩu"); pw.addActionListener(e -> run(this::changePassword));
        who.add(wl, BorderLayout.CENTER); who.add(out, BorderLayout.EAST);
        who.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        s.add(who); s.add(Ui.buttonRow(pw)); s.add(Box.createVerticalStrut(Ui.S2));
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
        readerBox.addActionListener(e -> { if (!switching) select((String) readerBox.getSelectedItem()); });
        JButton reload = Ui.link("Tìm lại"); reload.setToolTipText("Tìm lại đầu đọc và thẻ giả lập");
        reload.addActionListener(e -> run(() -> { loadReaders(); say("Tìm thấy " + readerBox.getItemCount() + " đầu đọc.", readerBox.getItemCount() > 0); }));
        JPanel cr = new JPanel(new BorderLayout(Ui.S1, 0)); cr.setOpaque(false); cr.setAlignmentX(0); cr.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        cr.add(connectBtn, BorderLayout.CENTER); cr.add(reload, BorderLayout.EAST);
        conn.add(cr); conn.add(Box.createVerticalStrut(Ui.S3));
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
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        b.addActionListener(e -> show(key));
        navGroup.add(b); navButtons.put(key, b); s.add(b); s.add(Box.createVerticalStrut(2));
    }

    private static JLabel groupLabel(String text) {
        JLabel l = Ui.label(text, Ui.T_CAPTION, true, Ui.MUTED_ON_SIDEBAR); l.setAlignmentX(0);
        l.setBorder(BorderFactory.createEmptyBorder(0, Ui.S3, Ui.S1, 0));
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
        cardTabs.setOpaque(false); cardTabs.setAlignmentX(0); cardTabs.setBorder(BorderFactory.createEmptyBorder(Ui.S3, 0, 0, 0)); cardTabs.setVisible(false);
        titles.add(cardTabs);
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
        bar.add(Ui.label("Lệnh nhạy cảm đi qua kênh mã hóa: nhật ký chỉ thấy bản mã", Ui.T_CAPTION, false, Ui.MUTED), BorderLayout.EAST);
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
        Page p = extraPages.get(key);
        if (p != null) run(p::shown);
    }

    // ---------- Các trang ----------
    /** Thẻ có tiêu đề và mô tả ngắn; trả về cột bên trong để thêm nội dung. */
    static JPanel cardColumn(Ui.RoundPanel card, String title, String sub) {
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
        sc.add(stepRow("1", "Kết nối", "Chạy scripts\\sim.bat để bật thẻ giả lập (hoặc bật JCIDE), chọn đầu đọc ở thanh bên rồi bấm “Kết nối thẻ”.", null));
        sc.add(Box.createVerticalStrut(Ui.S3));
        sc.add(stepRow("2", "Phát hành", "Nhập họ tên, SĐT, ảnh. Thẻ tự sinh khóa và đặt PIN mặc định " + ApduCommands.DEFAULT_PIN + ".", "issue"));
        sc.add(Box.createVerticalStrut(Ui.S3));
        sc.add(stepRow("3", "Đổi PIN", "Khách đổi PIN mặc định rồi nhập lại PIN mới. Sai 3 lần thẻ tự khóa.", "pin"));
        if (shop != null) { sc.add(Box.createVerticalStrut(Ui.S3)); sc.add(stepRow("4", "Phục vụ", "Nạp tiền, mở phòng, chốt giờ và thanh toán bằng thẻ.", "room")); }

        Ui.RoundPanel about = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(about, "Các thẻ đang cắm", "Mỗi thẻ có kết nối, kênh mã hóa và trạng thái PIN riêng. Bấm một dòng để chọn thẻ.");
        cardTable.getSelectionModel().addListSelectionListener(e -> { String rd = Ui.selected(cardTable, 0); if (!e.getValueIsAdjusting() && rd != null && !switching) select(rd); });
        ac.add(Ui.scroll(cardTable, 190)); ac.add(Box.createVerticalStrut(Ui.S3));
        JButton all = Ui.primary("Kết nối tất cả thẻ giả lập"), check = Ui.secondary("Xác thực tất cả cùng lúc");
        all.addActionListener(e -> run(this::connectAll)); check.addActionListener(e -> run(this::checkAll));
        ac.add(Ui.buttonRow(all, check));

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
        JButton gen = Ui.secondary("Làm mới mã"), go = Ui.primary("Phát hành thẻ");
        gen.addActionListener(e -> issueId.setText(nextId()));
        Runnable preview = () -> issuePreview.set(issueId.getText().trim(), issueName.getText().trim(), issuePhone.getText().trim(), "");
        for (JTextField f : new JTextField[] {issueId, issueName, issuePhone}) Ui.onChange(f, preview);
        preview.run();
        go.addActionListener(e -> run(() -> {
            session.require(Session.Perm.ISSUE_CARD);
            needCard();
            String id = issueId.getText().trim(), name = issueName.getText().trim(), phone = issuePhone.getText().trim();
            String err = Profile.validate(id, name, phone);
            if (err != null) throw new IllegalArgumentException(err);
            if (issuePhotoBytes == null) throw new IllegalArgumentException("Hãy chọn ảnh thành viên (dùng để đối chiếu khi mở khóa thẻ).");
            if (trust.has(id)) throw new IllegalStateException("Mã thẻ " + id + " đã được dùng. Bấm “Làm mới mã”.");
            String vault = users.vaultPublic();
            if (vault == null) throw new IllegalStateException("Chưa có két quản trị (khóa công khai). Đăng nhập bằng quản trị viên đầu tiên để khởi tạo.");
            byte[] topupKey = session.topupKey(id);
            // PUK ngẫu nhiên 8 số: niêm phong bằng khóa công khai của két RỒI mới ghi xuống thẻ; nhân viên không đọc lại được.
            String puk = String.format("%08d", RNG.nextInt(100_000_000));
            users.putSealedPuk(id, Vault.seal(Vault.decodePublic(vault), puk));
            try { service.issue(id, name, phone, puk, topupKey); }
            catch (Exception ex) {
                try { if (!service.pinStatus().issued) users.deleteSealedPuk(id); } catch (Exception ignored) { }
                throw ex;
            }
            if (shop != null) shop.audit(session, "Phát hành thẻ", id, name);
            refreshStatus();
            String photoNote;
            try { photos.save(id, issuePhotoBytes); photoNote = " Đã lưu ảnh."; }
            catch (IOException ex) { photoNote = " Cảnh báo: chưa lưu được ảnh (" + ex.getMessage() + ")."; }
            issuePhotoBytes = null; issuePhotoView.setIcon(null); issuePhotoView.setText("Chưa chọn ảnh");
            issueId.setText(nextId());
            say("Đã phát hành thẻ " + id + ". Khóa AES và RSA do thẻ tự sinh. PIN mặc định là " + ApduCommands.DEFAULT_PIN + ": khách phải đổi ở trang “Mã PIN” trước khi dùng thẻ." + photoNote + saveMember(id, name, Profile.normalizePhone(phone), java.time.LocalDate.now()), true);
        }));

        Ui.RoundPanel form = Ui.card(new BorderLayout());
        JPanel c = cardColumn(form, "Thông tin thành viên", "Điền hồ sơ cho thẻ trống. Số điện thoại: 10 số, đầu 03/05/07/08/09 (nhập +84 cũng được).");
        JPanel idRow = new JPanel(new BorderLayout(Ui.S2, 0)); idRow.setOpaque(false);
        idRow.add(issueId, BorderLayout.CENTER); idRow.add(gen, BorderLayout.EAST);
        c.add(Ui.block("Mã thẻ (đơn vị cấp + ngày cấp + thứ tự + số kiểm tra)", idRow));
        c.add(Ui.block("Họ tên", issueName)); c.add(Ui.block("Số điện thoại", issuePhone));
        JButton pick = Ui.secondary("Chọn ảnh…");
        pick.addActionListener(e -> run(() -> {
            java.nio.file.Path f = chooseImage();
            if (f == null) return;
            issuePhotoBytes = Photos.prepare(f);
            issuePhotoView.setText(null); issuePhotoView.setIcon(Photos.icon(issuePhotoBytes, 90, 120));
        }));
        stylePhoto(issuePhotoView, 90, 120);
        JPanel pr = new JPanel(new BorderLayout(Ui.S3, 0)); pr.setOpaque(false);
        pr.add(issuePhotoView, BorderLayout.WEST); pr.add(pick, BorderLayout.CENTER);
        c.add(Ui.block("Ảnh thành viên (bắt buộc, dùng đối chiếu khi mở khóa thẻ)", pr));
        c.add(Ui.paragraph("PIN ban đầu do thẻ đặt sẵn là " + ApduCommands.DEFAULT_PIN + ". Khách bắt buộc đổi PIN ở lần dùng đầu tiên; PIN mới không được là dãy số dễ đoán.", 420));
        c.add(Ui.buttonRow(go));
        return twoColumn(form, previewColumn(issuePreview, "Xem trước thẻ sẽ được phát hành"));
    }

    private JComponent pinPage() {
        JButton verify = Ui.primary("Xác thực PIN"), change = Ui.primary("Đổi PIN"), refresh = Ui.secondary("Kiểm tra số lần thử");
        verify.addActionListener(e -> run(() -> {
            needCard();
            try { service.verifyPin(new String(verifyPin.getPassword())); verifyPin.setText(""); refreshStatus();
                if (service.pinStatus().mustChange) say("PIN đúng nhưng vẫn là PIN mặc định. Hãy đổi PIN ở khung bên phải rồi mới đọc/sửa được hồ sơ.", false);
                else {
                    String note = shop == null ? null : shop.reconcile(service, service.cardId());
                    say("PIN đúng. Đã mở quyền dùng hồ sơ và ví." + (note == null ? "" : " " + note), true);
                } }
            catch (ApduException ex) { refreshStatus(); throw ex; }
        }));
        change.addActionListener(e -> run(() -> {
            needCard();
            if (!new String(newPin.getPassword()).equals(new String(newPin2.getPassword())))
                throw new IllegalArgumentException("Hai lần nhập PIN mới không khớp.");
            try { service.changePin(new String(oldPin.getPassword()), new String(newPin.getPassword())); }
            finally { oldPin.setText(""); newPin.setText(""); newPin2.setText(""); refreshStatus(); }
            say("Đã đổi PIN. Cần xác thực lại bằng PIN mới.", true);
        }));
        refresh.addActionListener(e -> run(() -> { needCard(); refreshStatus(); }));
        verifyPin.addActionListener(e -> verify.doClick()); newPin2.addActionListener(e -> change.doClick());

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(a, "Xác thực PIN", "Khách nhập PIN để mở hồ sơ và ví trên thẻ. PIN đi qua kênh mã hóa, máy không lưu.");
        ac.add(Ui.block("Số lần thử còn lại", dotsRow()));
        ac.add(Ui.block("Mã PIN", verifyPin));
        ac.add(Ui.buttonRow(verify, refresh));

        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = cardColumn(b, "Đổi PIN", "Bắt buộc ở lần đầu (PIN mặc định). PIN mới: 6 số, không giống nhau/liên tiếp, khác PIN cũ. Sau khi đổi cần xác thực lại.");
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
            session.require(Session.Perm.CARD_PROFILE);
            needCard();
            Profile p = service.readProfile();
            infoId.setText(p.memberId); infoDate.setText(p.registered.toString());
            infoName.setText(p.name); infoPhone.setText(p.phone);
            infoPreview.set(p.memberId, p.name, p.phone, since(infoDate.getText()));
            byte[] ph = null; try { ph = photos.find(p.memberId); } catch (IOException ignored) { }
            showPhoto(infoPhotoView, ph, 90, 120, "Chưa có ảnh");
            say("Đã đọc hồ sơ từ thẻ." + saveMember(p.memberId, p.name, p.phone, p.registered), true);
        }));
        save.addActionListener(e -> run(() -> {
            session.require(Session.Perm.CARD_PROFILE);
            requireReadCard();
            service.updateProfile(infoName.getText().trim(), infoPhone.getText().trim());
            infoPreview.set(infoId.getText(), infoName.getText().trim(), infoPhone.getText().trim(), since(infoDate.getText()));
            say("Đã cập nhật hồ sơ trên thẻ." + saveMember(infoId.getText(), infoName.getText().trim(), Profile.normalizePhone(infoPhone.getText()), java.time.LocalDate.parse(infoDate.getText())), true);
        }));
        infoPhone.addActionListener(e -> save.doClick());
        JButton changePhoto = Ui.secondary("Đổi ảnh…");
        changePhoto.addActionListener(e -> run(() -> {
            session.require(Session.Perm.CARD_PROFILE);
            requireReadCard();
            if (!service.pinVerified()) throw new IllegalStateException("Cần xác thực PIN của khách ở trang “Mã PIN” trước khi đổi ảnh.");
            java.nio.file.Path f = chooseImage();
            if (f == null) return;
            byte[] jpg = Photos.prepare(f);
            photos.save(infoId.getText(), jpg);
            showPhoto(infoPhotoView, jpg, 90, 120, "Chưa có ảnh");
            say("Đã cập nhật ảnh thành viên.", true);
        }));
        stylePhoto(infoPhotoView, 90, 120);
        Ui.RoundPanel form = Ui.card(new BorderLayout());
        JPanel c = cardColumn(form, "Thông tin thành viên", "Cần xác thực PIN ở trang “Mã PIN” trước. Mã thẻ và ngày đăng ký không sửa được.");
        c.add(Ui.block("Mã thẻ (chỉ đọc)", infoId)); c.add(Ui.block("Ngày đăng ký (chỉ đọc)", infoDate));
        c.add(Ui.block("Họ tên", infoName)); c.add(Ui.block("Số điện thoại", infoPhone));
        JPanel pr = new JPanel(new BorderLayout(Ui.S3, 0)); pr.setOpaque(false);
        pr.add(infoPhotoView, BorderLayout.WEST); pr.add(changePhoto, BorderLayout.CENTER);
        c.add(Ui.block("Ảnh thành viên", pr));
        c.add(Ui.buttonRow(read, save));
        return twoColumn(form, previewColumn(infoPreview, "Hồ sơ đang lưu trên thẻ"));
    }

    /** Chỉ ghi khi thẻ đang chọn đúng là thẻ vừa đọc hồ sơ: tránh ghi dữ liệu của khách A lên thẻ của khách B. */
    private void requireReadCard() throws Exception {
        needCard();
        if (infoId.getText().isEmpty()) throw new IllegalStateException("Bấm “Đọc hồ sơ từ thẻ” trước.");
        if (!infoId.getText().equals(service.cardId())) { clearCardForms(); throw new IllegalStateException("Thẻ đang chọn khác thẻ vừa đọc hồ sơ. Hãy đọc lại hồ sơ."); }
    }

    private JComponent techPage() {
        JButton readEnc = Ui.primary("Đọc dữ liệu mã hóa"), auth = Ui.primary("Xác thực thẻ"), fake = Ui.secondary("Thử thẻ giả");
        readEnc.setEnabled(session.can(Session.Perm.TECH_VIEW));
        readEnc.setToolTipText(readEnc.isEnabled() ? null : "Chỉ quản trị được xem dữ liệu mã hóa trên thẻ");
        readEnc.addActionListener(e -> run(() -> {
            session.require(Session.Perm.TECH_VIEW);
            needCard();
            byte[] d = service.encryptedData();
            aesOut.setText("IV (16 byte, đổi mỗi lần ghi):\n" + hex(d, 0, 16)
                    + "\n\nCiphertext (80 byte) trong EEPROM:\n" + hex(d, 16, 80)
                    + "\n\nHồ sơ không được lưu dạng rõ. Khóa AES-128 sinh ngẫu nhiên trên thẻ và được bọc bằng khóa sinh từ PIN; không có lệnh nào đọc được khóa.");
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

        JButton demo = Ui.primary("So sánh trước / sau mã hóa"), open = Ui.secondary("Mở kênh với thẻ");
        demo.addActionListener(e -> run(() -> {
            String[] d = CardService.channelDemo();
            channelOut.setText("Lệnh sửa hồ sơ MẪU (Nguyễn Văn Mẫu, 0912345678) nếu gửi dạng rõ:\n" + d[0]
                    + "\n\nCùng lệnh đó khi đi qua kênh (84 = lệnh mã hóa; cuối gói là MAC 16 byte):\n" + d[1]
                    + "\n\nMẫu này dùng khóa phiên thử, không gửi xuống thẻ. Lệnh thật xem ở Nhật ký APDU bên dưới.");
            say("Đã tạo ví dụ so sánh.", true);
        }));
        open.addActionListener(e -> run(() -> {
            needCard(); boolean had = service.channelOpen(); service.ensureChannel(); refreshStatus();
            say(had ? "Kênh mã hóa đang mở sẵn." : "Đã mở kênh: bí mật phiên gửi bằng RSA, từ giờ dữ liệu đi bằng AES + MAC.", true);
        }));
        Ui.RoundPanel c = Ui.card(new BorderLayout());
        JPanel cc = cardColumn(c, "Kênh mã hóa thẻ – máy: RSA + AES + HMAC", null);
        cc.add(Ui.buttonRow(demo, open)); cc.add(Box.createVerticalStrut(Ui.S3)); cc.add(outputBox(channelOut));
        JPanel p = new JPanel(new BorderLayout(0, Ui.S4)); p.setOpaque(false);
        p.add(twoColumn(a, b), BorderLayout.NORTH); p.add(c, BorderLayout.CENTER);
        return p;
    }

    // ---------- Ảnh ----------
    private static void stylePhoto(JLabel l, int w, int h) {
        l.setPreferredSize(new Dimension(w, h)); l.setMinimumSize(new Dimension(w, h));
        l.setOpaque(true); l.setBackground(Color.WHITE); l.setForeground(Ui.MUTED); l.setFont(Ui.font(Ui.T_CAPTION, false));
        l.setBorder(BorderFactory.createLineBorder(Ui.BORDER));
        l.getAccessibleContext().setAccessibleName("Ảnh thành viên");
    }

    private static void showPhoto(JLabel l, byte[] jpeg, int w, int h, String empty) {
        if (jpeg == null) { l.setIcon(null); l.setText(empty); }
        else { l.setText(null); l.setIcon(Photos.icon(jpeg, w, h)); }
    }

    /** Hộp chọn ảnh JPG/PNG; null nếu người dùng hủy. */
    private java.nio.file.Path chooseImage() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Chọn ảnh thành viên");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Ảnh (jpg, jpeg, png)", "jpg", "jpeg", "png"));
        return fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION ? fc.getSelectedFile().toPath() : null;
    }

    // ---------- Quản trị: mở khóa thẻ ----------
    private JComponent unlockPage() {
        JButton read = Ui.secondary("Đọc thẻ cần mở khóa"), go = Ui.primary("Mở khóa thẻ");
        stylePhoto(unlockPhotoView, 180, 240);
        read.addActionListener(e -> run(() -> {
            session.require(Session.Perm.UNLOCK_CARD);
            needCard();
            refreshStatus();
            CardService.PinStatus st = service.pinStatus();
            if (!st.issued) throw new IllegalStateException("Thẻ chưa phát hành, không có gì để mở khóa.");
            unlockCardId = service.cardId();
            unlockConfirm.setSelected(false); unlockPw.setText("");
            Profile p = members != null ? members.find(unlockCardId) : null;
            byte[] ph = photos.find(unlockCardId);
            showPhoto(unlockPhotoView, ph, 180, 240, "Không có ảnh");
            String state = st.triesLeft == 0 ? "PIN đang BỊ KHÓA" : "PIN còn " + st.triesLeft + "/" + st.maxTries + " lần thử (chưa khóa)";
            unlockInfo.setText("<html><div style='width:300px'><b>" + unlockCardId + "</b><br>"
                    + (p != null ? p.name.replace("<", "&lt;") + "<br>" + p.phone : "Không có hồ sơ trong database (nếu dùng chế độ file thì không có tên/SĐT).")
                    + "<br><br>" + state + "</div></html>");
            if (ph == null) say("Thẻ " + unlockCardId + " chưa có ảnh nên không đối chiếu được. Bổ sung ảnh ở trang Hồ sơ (khách nhập PIN) trước khi mở khóa.", false);
        }));
        go.addActionListener(e -> run(() -> {
            session.require(Session.Perm.UNLOCK_CARD);
            needCard();
            if (unlockCardId == null) throw new IllegalStateException("Bấm “Đọc thẻ cần mở khóa” trước.");
            if (!unlockCardId.equals(service.cardId())) throw new IllegalStateException("Thẻ trong đầu đọc đã khác thẻ vừa đọc. Hãy đọc lại.");
            if (photos.find(unlockCardId) == null) throw new IllegalStateException("Thẻ chưa có ảnh: không thể đối chiếu người mở khóa.");
            if (!unlockConfirm.isSelected()) throw new IllegalStateException("Hãy đối chiếu ảnh với người đến mở khóa và đánh dấu xác nhận.");
            if (!auth.confirmPassword(session, new String(unlockPw.getPassword()))) { unlockPw.setText(""); throw new IllegalArgumentException("Mật khẩu xác nhận không đúng."); }
            if (shop != null) shop.requireActive(unlockCardId);
            service.unlock(session, users);
            if (shop != null) shop.audit(session, "Mở khóa thẻ", unlockCardId, "PIN về mặc định");
            unlockPw.setText(""); unlockConfirm.setSelected(false);
            refreshStatus();
            say("Đã mở khóa thẻ " + unlockCardId + ". PIN về mặc định " + ApduCommands.DEFAULT_PIN + "; khách phải đổi PIN ở trang “Mã PIN” trước khi dùng thẻ.", true);
        }));
        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(a, "Thẻ cần mở khóa", "Quản trị đối chiếu ảnh dưới đây với người đến mở khóa. Ảnh lấy từ hồ sơ lúc phát hành.");
        ac.add(Ui.buttonRow(read)); ac.add(Box.createVerticalStrut(Ui.S3));
        JPanel row = new JPanel(new BorderLayout(Ui.S4, 0)); row.setOpaque(false); row.setAlignmentX(0);
        row.add(unlockPhotoView, BorderLayout.WEST); row.add(unlockInfo, BorderLayout.CENTER);
        ac.add(row);
        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = cardColumn(b, "Xác nhận và mở khóa", "PUK của thẻ nằm trong két quản trị, chỉ mở được bằng phiên đăng nhập quản trị. Sau khi mở khóa, PIN về mặc định và khách tự đặt PIN mới (quản trị không biết PIN của khách).");
        unlockConfirm.setOpaque(false); unlockConfirm.setAlignmentX(0);
        bc.add(unlockConfirm); bc.add(Box.createVerticalStrut(Ui.S3));
        bc.add(Ui.block("Mật khẩu quản trị", unlockPw));
        bc.add(Ui.buttonRow(go));
        return twoColumn(a, b);
    }

    // ---------- Quản trị: tài khoản ----------
    private JComponent adminPage() {
        JButton create = Ui.primary("Tạo tài khoản"), toggle = Ui.secondary("Khóa / mở khóa"), reset = Ui.secondary("Đặt lại mật khẩu…");
        userList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        userList.setVisibleRowCount(10);
        userList.getAccessibleContext().setAccessibleName("Danh sách tài khoản");
        Runnable reload = () -> {
            userModel.clear();
            try {
                for (UserStore.User u : users.list())
                    userModel.addElement(u.username + "   ·   " + u.role.label + "   ·   " + (u.active ? "đang hoạt động" : "đã khóa"));
            } catch (IOException e) { userModel.addElement("Lỗi đọc danh sách: " + e.getMessage()); }
        };
        reload.run();
        create.addActionListener(e -> run(() -> {
            session.require(Session.Perm.MANAGE_USERS);
            if (!new String(newUserPw.getPassword()).equals(new String(newUserPw2.getPassword()))) throw new IllegalArgumentException("Hai lần nhập mật khẩu không khớp.");
            Session.Role role = newUserRole.getSelectedIndex() == 1 ? Session.Role.ADMIN : Session.Role.STAFF;
            String name = newUser.getText().trim();
            auth.createUser(session, name, new String(newUserPw.getPassword()), role);
            newUser.setText(""); newUserPw.setText(""); newUserPw2.setText("");
            reload.run();
            if (shop != null) shop.audit(session, "Tạo tài khoản", null, name + " (" + role.label + ")");
            say("Đã tạo tài khoản " + name + " (" + role.label + ").", true);
        }));
        toggle.addActionListener(e -> run(() -> {
            session.require(Session.Perm.MANAGE_USERS);
            int i = userList.getSelectedIndex();
            if (i < 0) throw new IllegalArgumentException("Hãy chọn một tài khoản trong danh sách.");
            UserStore.User u = users.list().get(i);
            auth.setActive(session, u.username, !u.active);
            reload.run();
            if (shop != null) shop.audit(session, u.active ? "Khóa tài khoản" : "Mở tài khoản", null, u.username);
            say((u.active ? "Đã khóa tài khoản " : "Đã mở khóa tài khoản ") + u.username + ".", true);
        }));

        reset.addActionListener(e -> run(() -> {
            int i = userList.getSelectedIndex();
            if (i < 0) throw new IllegalArgumentException("Hãy chọn một tài khoản trong danh sách.");
            String name = users.list().get(i).username;
            JPasswordField p1 = Ui.field(new JPasswordField(), "Mật khẩu mới"), p2 = Ui.field(new JPasswordField(), "Nhập lại");
            if (!ask("Đặt lại mật khẩu cho " + name, Ui.block("Mật khẩu mới", p1), Ui.block("Nhập lại mật khẩu mới", p2))) return;
            if (!java.util.Arrays.equals(p1.getPassword(), p2.getPassword())) throw new IllegalArgumentException("Hai lần nhập mật khẩu không khớp.");
            auth.resetPassword(session, name, new String(p1.getPassword()));
            if (shop != null) shop.audit(session, "Đặt lại mật khẩu", null, name);
            say("Đã đặt lại mật khẩu cho " + name + ".", true);
        }));

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = cardColumn(a, "Tài khoản", "Quản trị: toàn quyền. Nhân viên: phát hành thẻ, nạp tiền, mở/đóng phiên hát, báo mất thẻ; không mở khóa, thu hồi thẻ hay xem báo cáo.");
        JScrollPane sp = new JScrollPane(userList); sp.setAlignmentX(0); sp.setPreferredSize(new Dimension(300, 200));
        ac.add(sp); ac.add(Box.createVerticalStrut(Ui.S3));
        ac.add(Ui.buttonRow(toggle, reset));

        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = cardColumn(b, "Tạo tài khoản mới", "Tên đăng nhập: chữ thường, số, dấu . hoặc _ (3–30 ký tự).");
        bc.add(Ui.block("Tên đăng nhập", newUser)); bc.add(Ui.block("Vai trò", newUserRole));
        bc.add(Ui.block("Mật khẩu", newUserPw)); bc.add(Ui.block("Nhập lại mật khẩu", newUserPw2));
        bc.add(Ui.buttonRow(create));
        return twoColumn(a, b);
    }

    private static JComponent outputBox(JTextArea area) {
        JScrollPane sp = new JScrollPane(area);
        sp.setAlignmentX(0); sp.setPreferredSize(new Dimension(300, 210));
        sp.setBorder(BorderFactory.createLineBorder(Ui.BORDER, 1, true));
        return sp;
    }

    private void authenticate(boolean tamper) throws Exception {
        session.require(Session.Perm.VERIFY_CARD);
        needCard();
        CardService.AuthResult r = service.authenticateCard(tamper);
        rsaOut.setText("Mã thẻ: " + r.cardId + (tamper ? "\nChế độ: MÔ PHỎNG THẺ GIẢ (sửa 1 bit chữ ký)" : "")
                + (r.nonce == null ? "" : "\n\nThử thách (nonce 32 byte):\n" + hex(r.nonce, 0, r.nonce.length)
                + "\n\nChữ ký 256 byte:\n" + hex(r.signature, 0, r.signature.length))
                + "\n\nKết quả: " + r.message);
        if (!tamper) current.real = r.ok;
        setReal(r.ok ? "Hợp lệ" : "KHÔNG hợp lệ", r.ok ? Ui.OK : Ui.ERR); showSlots();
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

    static JComponent twoColumn(JComponent left, JComponent right) {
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

    /** Đầu đọc PC/SC (JCIDE hoặc đầu đọc thật) và các thẻ giả lập chạy bằng scripts\\sim.bat. */
    private void loadReaders() {
        List<String> names = new java.util.ArrayList<>(SocketTransport.available());
        String err = null;
        try { names.addAll(PcscTransport.readers()); } catch (IOException e) { err = "Lỗi PC/SC"; }
        Object keep = readerBox.getSelectedItem();
        switching = true;
        readerBox.removeAllItems();
        for (String n : names) readerBox.addItem(n);
        for (String n : slots.keySet()) if (!names.contains(n)) readerBox.addItem(n);
        if (keep != null) readerBox.setSelectedItem(keep);
        switching = false;
        if (current == null) setConn(readerBox.getItemCount() > 0 ? "Chưa kết nối" : err != null ? err : "Không có đầu đọc", readerBox.getItemCount() > 0 ? Ui.MUTED : Ui.ERR);
    }

    private void toggleConnection() throws Exception {
        String reader = (String) readerBox.getSelectedItem();
        if (reader == null) throw new IOException("Chưa chọn đầu đọc. Hãy chạy scripts\\sim.bat rồi bấm “Tìm lại”.");
        if (slots.containsKey(reader)) { slots.remove(reader).transport.close(); select(reader); say("Đã ngắt kết nối.", true); return; }
        connect(reader); select(reader);
        String warn = blockedNote();
        say(warn != null ? warn : "Đã kết nối thẻ.", warn == null);
    }

    private void connect(String reader) throws Exception {
        CardTransport t = reader.startsWith(SocketTransport.PREFIX) ? new SocketTransport(Integer.parseInt(reader.substring(SocketTransport.PREFIX.length()))) : new PcscTransport(reader);
        try {
            CardService cs = new CardService(t, (name, cmd, resp) -> SwingUtilities.invokeLater(() -> logApdu(slots.size() > 1 ? shortName(reader) + " · " + name : name, cmd, resp)), trust);
            Slot slot = new Slot(reader, t, cs);
            slots.put(reader, slot); updateSlot(slot);
        } catch (Exception e) { slots.remove(reader); t.close(); throw e; }
    }

    private static String shortName(String reader) { return reader.startsWith(SocketTransport.PREFIX) ? "Thẻ " + reader.substring(SocketTransport.PREFIX.length()) : reader; }

    /** Cắm tất cả thẻ giả lập đang chạy. */
    private void connectAll() throws Exception {
        loadReaders(); int n = 0;
        for (String r : SocketTransport.available()) if (!slots.containsKey(r)) { connect(r); n++; }
        if (slots.isEmpty()) throw new IOException("Không thấy thẻ giả lập nào. Hãy chạy scripts\\sim.bat trước.");
        if (current == null) select(slots.keySet().iterator().next()); else showSlots();
        say("Đang cắm " + slots.size() + " thẻ (mới thêm " + n + ").", true);
    }

    /** Xác thực RSA mọi thẻ đang cắm trong các luồng chạy song song: mỗi thẻ một nonce và một kết nối riêng. */
    private void checkAll() throws Exception {
        if (slots.isEmpty()) throw new IOException("Chưa cắm thẻ nào.");
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(slots.size());
        Map<Slot, java.util.concurrent.Future<Boolean>> jobs = new java.util.LinkedHashMap<>();
        long t0 = System.nanoTime();
        for (Slot x : slots.values()) if (!x.cardId.isEmpty()) jobs.put(x, pool.submit(() -> x.service.authenticateCard(false).ok));
        pool.shutdown();
        int ok = 0;
        for (Map.Entry<Slot, java.util.concurrent.Future<Boolean>> e : jobs.entrySet()) {
            try { e.getKey().real = e.getValue().get(); } catch (java.util.concurrent.ExecutionException ex) { e.getKey().real = false; }
            if (e.getKey().real) ok++;
        }
        if (current != null) refreshStatus();
        if (jobs.isEmpty()) throw new IllegalStateException("Các thẻ đang cắm đều là thẻ trống, chưa có gì để xác thực.");
        say(ok + "/" + jobs.size() + " thẻ là thẻ thật, xong trong " + (System.nanoTime() - t0) / 1_000_000 + " ms.", ok == jobs.size());
    }

    /** Chọn đầu đọc để thao tác. Dữ liệu của thẻ cũ trên màn hình bị xóa; phiên của thẻ cũ vẫn giữ nguyên. */
    private void select(String reader) {
        Slot next = reader == null ? null : slots.get(reader);
        boolean changed = next != current || next == null;
        current = next; service = next == null ? null : next.service;
        switching = true; if (reader != null) readerBox.setSelectedItem(reader); switching = false;
        connectBtn.setText(next == null ? "Kết nối thẻ" : "Ngắt kết nối");
        if (changed) clearCardForms();
        if (next == null) {
            setConn("Chưa kết nối", Ui.MUTED); setCard("–", Ui.MUTED); setAuth("Chưa xác thực", Ui.MUTED); setReal("Chưa kiểm", Ui.MUTED);
            rsaBadge.set("Chưa xác thực", Ui.MUTED); dots.clear(); triesText.setText("Chưa kết nối thẻ"); showSlots();
        } else run(this::refreshStatus);
    }

    /** Xóa mọi dữ liệu của thẻ đang hiện trên các trang. */
    private void clearCardForms() {
        for (JTextField f : new JTextField[] {infoId, infoDate, infoName, infoPhone, verifyPin, oldPin, newPin, newPin2, unlockPw}) f.setText("");
        infoPreview.set("", "", "", ""); showPhoto(infoPhotoView, null, 90, 120, "Chưa có ảnh"); showPhoto(unlockPhotoView, null, 180, 240, "Chưa đọc thẻ");
        unlockCardId = null; unlockConfirm.setSelected(false); aesOut.setText(""); rsaOut.setText(""); rsaBadge.set("Chưa xác thực", Ui.MUTED);
        for (Page p : extraPages.values()) p.cardChanged();
    }

    private void closeAll() { for (Slot x : slots.values()) x.transport.close(); slots.clear(); current = null; service = null; }

    /** Đọc lại mã thẻ và trạng thái (kể cả báo mất/thu hồi trong database) của một thẻ đang cắm. */
    private CardService.PinStatus updateSlot(Slot x) throws Exception {
        CardService.PinStatus s = x.service.pinStatus();
        x.cardId = s.issued ? x.service.cardId() : "";
        x.state = !s.issued ? "Thẻ trống" : s.triesLeft == 0 ? "Bị khóa PIN" : "Đã phát hành";
        if (s.issued && shop != null) {
            ShopStore.CardStatus st = shop.status(x.cardId);
            if (st == null) x.state = "Không có trong hệ thống"; else if (st != ShopStore.CardStatus.ACTIVE) x.state = st.label;
        }
        return s;
    }

    private String blockedNote() {
        return current != null && ("Báo mất".equals(current.state) || "Đã thu hồi".equals(current.state)) ? "Thẻ " + current.cardId + ": " + current.state.toLowerCase() + ". Không dùng được để hát hay thanh toán." : null;
    }

    /** Vẽ lại bảng và hàng nút các thẻ đang cắm. */
    private void showSlots() {
        switching = true;
        List<Object[]> rows = new java.util.ArrayList<>(); cardTabs.removeAll();
        for (Slot x : slots.values()) {
            rows.add(new Object[] {x.reader, x.cardId.isEmpty() ? "–" : x.cardId, x.state, x.service.pinVerified() ? "Đã nhập" : "Chưa nhập", x.real == null ? "Chưa kiểm" : x.real ? "Hợp lệ" : "KHÔNG hợp lệ"});
            JButton b = x == current ? Ui.primary("") : Ui.secondary("");
            b.setText(shortName(x.reader) + " · " + (x.cardId.isEmpty() ? "trống" : x.cardId.substring(10)) + (x.service.pinVerified() ? " ✓" : ""));
            b.setToolTipText(x.cardId.isEmpty() ? "Thẻ trống" : x.cardId + " – " + x.state);
            b.addActionListener(e -> select(x.reader)); cardTabs.add(b);
        }
        Ui.fill(cardTable, rows);
        cardTabs.setVisible(slots.size() > 1); cardTabs.revalidate(); cardTabs.repaint();
        switching = false;
    }

    void refreshStatus() throws Exception {
        CardService.PinStatus s = updateSlot(current);
        showSlots();
        setConn("Đã kết nối", Ui.OK);
        setReal(current.real == null ? "Chưa kiểm" : current.real ? "Hợp lệ" : "KHÔNG hợp lệ", current.real == null ? Ui.MUTED : current.real ? Ui.OK : Ui.ERR);
        if (!s.issued) { setCard("Thẻ trống", Ui.WARN); setAuth("Chưa đặt", "Phát hành thẻ để đặt PIN", Ui.MUTED); dots.clear(); triesText.setText("Thẻ chưa phát hành"); return; }
        setCard(current.state, "Đã phát hành".equals(current.state) ? Ui.OK : Ui.ERR);
        boolean pinOk = service.pinVerified();
        String tries = s.triesLeft == 0 ? "PIN đã bị khóa" : "Còn " + s.triesLeft + "/" + s.maxTries + " lần thử";
        setAuth(pinOk ? "Đã xác thực" : "Chưa xác thực", tries, pinOk ? Ui.OK : s.triesLeft == 0 ? Ui.ERR : Ui.MUTED);
        dots.set(s.triesLeft, s.maxTries);
        triesText.setText(tries + (s.mustChange ? " · cần đổi PIN mặc định" : ""));
    }

    // ---------- Hàm dùng chung ----------
    /** Thẻ đang chọn, hoặc báo lỗi nếu chưa cắm. */
    CardService card() throws IOException { needCard(); return service; }

    boolean connected() { return service != null; }

    /** Hộp thoại nhỏ gồm các ô nhập; true nếu người dùng bấm OK. */
    boolean ask(String title, JComponent... rows) {
        JPanel p = Ui.column(); p.setPreferredSize(null);
        for (JComponent x : rows) p.add(x);
        p.add(Box.createHorizontalStrut(340));
        return JOptionPane.showConfirmDialog(this, p, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION;
    }

    private void changePassword() throws Exception {
        JPasswordField o = Ui.field(new JPasswordField(), "Mật khẩu hiện tại"), p1 = Ui.field(new JPasswordField(), "Mật khẩu mới"), p2 = Ui.field(new JPasswordField(), "Nhập lại");
        if (!ask("Đổi mật khẩu của " + session.username, Ui.block("Mật khẩu hiện tại", o), Ui.block("Mật khẩu mới (tối thiểu " + AuthService.MIN_PASSWORD + " ký tự)", p1), Ui.block("Nhập lại mật khẩu mới", p2))) return;
        if (!java.util.Arrays.equals(p1.getPassword(), p2.getPassword())) throw new IllegalArgumentException("Hai lần nhập mật khẩu mới không khớp.");
        auth.changePassword(session, new String(o.getPassword()), new String(p1.getPassword()));
        if (shop != null) shop.audit(session, "Đổi mật khẩu", null, null);
        say("Đã đổi mật khẩu. Khóa của tài khoản được bọc lại bằng mật khẩu mới.", true);
    }

    private void needCard() throws IOException {
        if (service == null) throw new IOException("Chưa kết nối thẻ. Hãy bấm “Kết nối thẻ” ở thanh bên.");
    }

    /** Chạy một thao tác và hiện lỗi bằng tiếng Việt thay vì để ngoại lệ lọt ra. */
    void run(Action a) {
        busy(true);
        SwingUtilities.invokeLater(() -> {   // để thanh "Đang xử lý" kịp vẽ trước khi gọi thẻ
            try { a.run(); }
            catch (ApduException | IllegalArgumentException | IllegalStateException | SecurityException | IOException e) { say(e.getMessage(), false); }
            catch (Exception e) { say("Lỗi: " + e, false); }
            finally { busy(false); if (toastLabel.getText().equals(BUSY)) toast.setVisible(false); }
        });
    }

    private static final String BUSY = "Đang xử lý…";

    private void busy(boolean on) {
        setCursor(Cursor.getPredefinedCursor(on ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
        connectBtn.setEnabled(!on);
        if (on) {
            if (toastTimer != null) toastTimer.stop();
            toastLabel.setIcon(null); toastLabel.setText(BUSY); toastLabel.setForeground(Ui.MUTED);
            toast.tint(Color.WHITE, Ui.BORDER); toast.setVisible(true); toast.revalidate(); toast.paintImmediately(0, 0, toast.getWidth(), toast.getHeight());
        }
    }

    /** Banner thông báo tự ẩn sau 5 giây (lỗi: 9 giây). */
    void say(String msg, boolean ok) {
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

    /** Mã thẻ kế tiếp theo quy tắc (xem Profile.makeCardId); lỗi đọc danh sách thì để trống và báo ở thanh trạng thái. */
    private String nextId() {
        try { return trust.nextCardId(Profile.UNIT, java.time.LocalDate.now()); }
        catch (IOException | RuntimeException e) { return ""; }  // trống: bấm "Phát hành" sẽ báo mã không hợp lệ
    }
}
