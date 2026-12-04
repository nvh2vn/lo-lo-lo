package musicbox;

import java.awt.*;
import java.io.IOException;
import java.util.List;
import java.nio.file.Paths;
import java.util.Random;
import javax.swing.*;
import javax.swing.Timer;

/** Giao diện Swing: UI -> CardService -> CardTransport. Mọi APDU hiện trong bảng nhật ký phía dưới. */
public final class MainWindow extends JFrame {
    private interface Action { void run() throws Exception; }

    private static final String[][] PAGES = {
        {"overview", "Tổng quan", "Giới thiệu hệ thống và cách dùng"},
        {"issue", "Phát hành thẻ", "Ghi hồ sơ và đặt PIN cho thẻ trống"},
        {"pin", "Mã PIN", "Xác thực, đổi PIN và theo dõi số lần thử"},
        {"profile", "Hồ sơ thành viên", "Đọc và cập nhật thông tin trên thẻ"},
        {"tech", "Bảo mật thẻ", "Dữ liệu mã hóa AES và xác thực thẻ bằng RSA"}};

    // Kết nối
    private final JComboBox<String> readerBox = new JComboBox<>();
    private final JButton connectBtn = Ui.primary("Kết nối thẻ");
    private final Ui.Pill connPill = new Ui.Pill("Chưa kết nối"), cardPill = new Ui.Pill("Thẻ: –"),
            authPill = new Ui.Pill("PIN: chưa xác thực"), realPill = new Ui.Pill("Thẻ thật: chưa kiểm");
    // Khung chung
    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pageHost = new JPanel(pageLayout);
    private final JLabel pageTitle = Ui.label("", 24f, true, Ui.TEXT), pageSub = Ui.label("", 13f, false, Ui.MUTED);
    private final JLabel toastLabel = new JLabel();
    private final Ui.RoundPanel toast = new Ui.RoundPanel(new BorderLayout(), Color.WHITE, 14);
    private Timer toastTimer;
    private final JTextArea log = new JTextArea(8, 60);
    private final JScrollPane logPane = new JScrollPane(log);
    // Phát hành
    private final JTextField issueId = Ui.field(new JTextField(), "MB000001"), issueName = Ui.field(new JTextField(), "Nguyễn Văn A"),
            issuePhone = Ui.field(new JTextField(), "0912345678");
    private final JPasswordField issuePin = Ui.field(new JPasswordField(), "6 chữ số"), issuePin2 = Ui.field(new JPasswordField(), "Nhập lại PIN");
    private final Ui.CardView issuePreview = new Ui.CardView();
    // PIN
    private final JPasswordField verifyPin = Ui.field(new JPasswordField(), "Nhập PIN 6 số"), oldPin = Ui.field(new JPasswordField(), "PIN hiện tại"),
            newPin = Ui.field(new JPasswordField(), "PIN mới (6 số)"), newPin2 = Ui.field(new JPasswordField(), "Nhập lại PIN mới");
    private final Ui.Dots dots = new Ui.Dots();
    private final JLabel triesText = Ui.label("Chưa kết nối thẻ", 13f, false, Ui.MUTED);
    // Hồ sơ
    private final JTextField infoId = Ui.field(new JTextField(), ""), infoDate = Ui.field(new JTextField(), ""),
            infoName = Ui.field(new JTextField(), "Họ tên"), infoPhone = Ui.field(new JTextField(), "Số điện thoại");
    private final Ui.CardView infoPreview = new Ui.CardView();

    // Bảo mật thẻ
    private final JTextArea aesOut = techArea(), rsaOut = techArea();

    private TrustStore trust;
    private CardService service;
    private CardTransport transport;
    private boolean authenticated;
    private final ButtonGroup navGroup = new ButtonGroup();

    public MainWindow() {
        super("Music Box – Quản lý thẻ thông minh");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1020, 700));
        infoId.setEditable(false); infoDate.setEditable(false);
        issueId.setText(randomId());
        try { trust = new TrustStore(Paths.get("data", "trusted-cards.properties")); }
        catch (IOException e) { throw new IllegalStateException("Không đọc được danh sách khóa tin cậy: " + e.getMessage(), e); }
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        log.setBackground(new Color(0x0F172A)); log.setForeground(new Color(0xA7F3D0)); log.setCaretColor(Color.WHITE);
        log.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        logPane.setBorder(BorderFactory.createEmptyBorder());

        pageHost.setOpaque(false);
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
        pack();
        setLocationRelativeTo(null);
    }

    // ---------- Bố cục khung ----------
    private JComponent sidebar() {
        JPanel s = new JPanel(); s.setBackground(Ui.SIDEBAR); s.setLayout(new BoxLayout(s, BoxLayout.Y_AXIS));
        s.setBorder(BorderFactory.createEmptyBorder(26, 18, 22, 18));
        s.setPreferredSize(new Dimension(250, 0));
        JLabel brand = Ui.label("Music Box", 21f, true, Color.WHITE);
        JLabel tag = Ui.label("Hệ thống thẻ thông minh", 12f, false, new Color(0x9CA3AF));
        brand.setAlignmentX(0); tag.setAlignmentX(0);
        s.add(brand); s.add(Box.createVerticalStrut(2)); s.add(tag); s.add(Box.createVerticalStrut(30));
        for (String[] p : PAGES) {
            JToggleButton b = new Ui.NavButton(p[1]);
            b.setAlignmentX(0);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            b.addActionListener(e -> show(p[0]));
            navGroup.add(b); s.add(b); s.add(Box.createVerticalStrut(4));
            if (p[0].equals("overview")) b.setSelected(true);
        }
        s.add(Box.createVerticalGlue());
        JLabel rl = Ui.label("ĐẦU ĐỌC THẺ", 11f, true, new Color(0x9CA3AF)); rl.setAlignmentX(0);
        s.add(rl); s.add(Box.createVerticalStrut(8));
        readerBox.setAlignmentX(0); readerBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        readerBox.putClientProperty("FlatLaf.style", "arc:12");
        s.add(readerBox); s.add(Box.createVerticalStrut(10));
        connectBtn.setAlignmentX(0); connectBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        s.add(connectBtn);
        return s;
    }

    private JComponent mainArea() {
        JPanel m = new JPanel(new BorderLayout(0, 14)); m.setBackground(Ui.BG);
        m.setBorder(BorderFactory.createEmptyBorder(24, 28, 16, 28));

        JPanel titles = Ui.column(); pageTitle.setAlignmentX(0); pageSub.setAlignmentX(0);
        titles.add(pageTitle); titles.add(Box.createVerticalStrut(2)); titles.add(pageSub);
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); pills.setOpaque(false);
        pills.add(connPill); pills.add(cardPill); pills.add(authPill); pills.add(realPill);
        JPanel header = new JPanel(new BorderLayout()); header.setOpaque(false);
        header.add(titles, BorderLayout.WEST); header.add(pills, BorderLayout.EAST);

        toastLabel.setFont(toastLabel.getFont().deriveFont(Font.BOLD, 13f));
        toast.setBorder(BorderFactory.createEmptyBorder(11, 16, 11, 16));
        toast.add(toastLabel); toast.setVisible(false);
        JPanel top = new JPanel(new BorderLayout(0, 12)); top.setOpaque(false);
        top.add(header, BorderLayout.NORTH); top.add(toast, BorderLayout.SOUTH);

        JCheckBox logToggle = new JCheckBox("Hiện nhật ký APDU", true);
        logToggle.setOpaque(false);
        logToggle.addActionListener(e -> logPane.setVisible(logToggle.isSelected()));
        JPanel bottom = new JPanel(new BorderLayout()); bottom.setOpaque(false);
        JPanel lw = new JPanel(new BorderLayout()); lw.setOpaque(false); lw.add(logToggle, BorderLayout.WEST);
        bottom.add(lw, BorderLayout.NORTH); bottom.add(logPane, BorderLayout.CENTER);
        logPane.setPreferredSize(new Dimension(0, 170));

        m.add(top, BorderLayout.NORTH); m.add(pageHost, BorderLayout.CENTER); m.add(bottom, BorderLayout.SOUTH);
        return m;
    }

    private void show(String key) {
        pageLayout.show(pageHost, key);
        for (String[] p : PAGES) if (p[0].equals(key)) { pageTitle.setText(p[1]); pageSub.setText(p[2]); }
    }

    // ---------- Các trang ----------
    private JComponent overviewPage() {
        Ui.RoundPanel hero = new Ui.RoundPanel(new BorderLayout(), Ui.ACCENT_DARK, 24);
        hero.setBorder(BorderFactory.createEmptyBorder(26, 30, 26, 30));
        JPanel t = Ui.column();
        t.add(Ui.label("Thẻ thành viên cho Music Box", 22f, true, Color.WHITE));
        t.add(Box.createVerticalStrut(8));
        t.add(Ui.label("<html>Hồ sơ khách nằm ngay trên thẻ Java Card, mã hóa AES và bảo vệ bằng PIN.<br>Thẻ chứng minh mình là thẻ thật bằng chữ ký RSA. Phần mềm gửi lệnh APDU tới thẻ qua PC/SC.</html>", 14f, false, new Color(0xDDD6FE)));
        hero.add(t, BorderLayout.CENTER);

        JPanel steps = new JPanel(new GridLayout(1, 3, 16, 0)); steps.setOpaque(false);
        steps.add(stepCard("1", "Kết nối", "Bật simulator JCIDE, chọn đầu đọc ở thanh bên rồi bấm “Kết nối thẻ”."));
        steps.add(stepCard("2", "Phát hành", "Nhập mã thẻ, họ tên, SĐT và đặt PIN 6 số cho thẻ trống."));
        steps.add(stepCard("3", "Sử dụng", "Xác thực PIN để đọc/sửa hồ sơ. Sai PIN 3 lần thẻ tự khóa."));

        Ui.RoundPanel later = Ui.card(new BorderLayout());
        JPanel lt = Ui.column();
        lt.add(Ui.label("Sắp có", 15f, true, Ui.TEXT)); lt.add(Box.createVerticalStrut(6));
        lt.add(Ui.label("<html>Cơ sở dữ liệu thành viên và phòng · Nạp tiền, thanh toán theo giờ hát ·<br>Điểm thưởng, hạng thành viên · Báo cáo doanh thu</html>", 13f, false, Ui.MUTED));
        later.add(lt);

        JPanel p = new JPanel(new BorderLayout(0, 16)); p.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, 16)); stack.setOpaque(false);
        JPanel laterWrap = new JPanel(new BorderLayout()); laterWrap.setOpaque(false); laterWrap.add(later, BorderLayout.NORTH);
        stack.add(steps, BorderLayout.NORTH); stack.add(laterWrap, BorderLayout.CENTER);
        p.add(hero, BorderLayout.NORTH); p.add(stack, BorderLayout.CENTER);
        return p;
    }

    private JComponent stepCard(String n, String title, String body) {
        Ui.RoundPanel c = Ui.card(new BorderLayout(0, 8));
        c.add(Ui.label(n, 28f, true, Ui.ACCENT), BorderLayout.NORTH);
        JPanel t = Ui.column();
        t.add(Ui.label(title, 16f, true, Ui.TEXT)); t.add(Box.createVerticalStrut(4));
        t.add(Ui.label("<html><div style='width:210px'>" + body + "</div></html>", 13f, false, Ui.MUTED));
        c.add(t, BorderLayout.CENTER);
        return c;
    }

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
            say("Đã phát hành thẻ, sinh khóa AES/RSA trên thẻ và đăng ký khóa công khai. Sang “Mã PIN” để xác thực.", true);
        }));

        Ui.RoundPanel form = Ui.card(new BorderLayout());
        JPanel c = Ui.column();
        JPanel idRow = new JPanel(new BorderLayout(8, 0)); idRow.setOpaque(false);
        idRow.add(issueId, BorderLayout.CENTER); idRow.add(gen, BorderLayout.EAST);
        c.add(Ui.block("MÃ THẺ (8 KÝ TỰ)", idRow));
        c.add(Ui.block("HỌ TÊN", issueName)); c.add(Ui.block("SỐ ĐIỆN THOẠI", issuePhone));
        c.add(Ui.block("PIN (6 CHỮ SỐ)", issuePin)); c.add(Ui.block("NHẬP LẠI PIN", issuePin2));
        go.setAlignmentX(0); c.add(go);
        form.add(c);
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

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = Ui.column();
        ac.add(Ui.label("Xác thực PIN", 17f, true, Ui.TEXT)); ac.add(Box.createVerticalStrut(14));
        ac.add(Ui.block("SỐ LẦN THỬ CÒN LẠI", dotsRow()));
        ac.add(Ui.block("MÃ PIN", verifyPin));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); btns.setOpaque(false); btns.setAlignmentX(0);
        btns.add(verify); btns.add(refresh); ac.add(btns);
        a.add(ac);

        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = Ui.column();
        bc.add(Ui.label("Đổi PIN", 17f, true, Ui.TEXT)); bc.add(Box.createVerticalStrut(14));
        bc.add(Ui.block("PIN HIỆN TẠI", oldPin)); bc.add(Ui.block("PIN MỚI", newPin)); bc.add(Ui.block("NHẬP LẠI PIN MỚI", newPin2));
        change.setAlignmentX(0); bc.add(change);
        b.add(bc);
        return twoColumn(a, b);
    }

    private JComponent dotsRow() {
        JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); r.setOpaque(false);
        r.add(dots); r.add(Box.createHorizontalStrut(10)); r.add(triesText);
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
            say("Đã đọc hồ sơ từ thẻ.", true);
        }));
        save.addActionListener(e -> run(() -> {
            needCard();
            service.updateProfile(infoName.getText().trim(), infoPhone.getText().trim());
            infoPreview.set(infoId.getText(), infoName.getText().trim(), infoPhone.getText().trim(), since(infoDate.getText()));
            say("Đã cập nhật hồ sơ trên thẻ.", true);
        }));
        Ui.RoundPanel form = Ui.card(new BorderLayout());
        JPanel c = Ui.column();
        c.add(Ui.block("MÃ THẺ (CHỈ ĐỌC)", infoId)); c.add(Ui.block("NGÀY ĐĂNG KÝ (CHỈ ĐỌC)", infoDate));
        c.add(Ui.block("HỌ TÊN", infoName)); c.add(Ui.block("SỐ ĐIỆN THOẠI", infoPhone));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); btns.setOpaque(false); btns.setAlignmentX(0);
        btns.add(read); btns.add(save); c.add(btns);
        form.add(c);
        JLabel hint = Ui.label("<html>Cần xác thực PIN ở tab “Mã PIN” trước.<br>Mã thẻ và ngày đăng ký không sửa được.</html>", 13f, false, Ui.MUTED);
        JPanel right = previewColumn(infoPreview, "Hồ sơ đang lưu trên thẻ");
        right.add(Box.createVerticalStrut(14)); right.add(hint);
        return twoColumn(form, right);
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
        JPanel ac = Ui.column();
        ac.add(Ui.label("Mã hóa hồ sơ: AES-128-CBC", 17f, true, Ui.TEXT)); ac.add(Box.createVerticalStrut(6));
        ac.add(Ui.label("<html><div style='width:270px'>Thẻ mã hóa hồ sơ trước khi ghi vào EEPROM, mỗi lần ghi dùng IV ngẫu nhiên mới.</div></html>", 13f, false, Ui.MUTED));
        ac.add(Box.createVerticalStrut(14)); readEnc.setAlignmentX(0); ac.add(readEnc); ac.add(Box.createVerticalStrut(14));
        JScrollPane sp = new JScrollPane(aesOut); sp.setAlignmentX(0); sp.setPreferredSize(new Dimension(300, 280)); ac.add(sp);
        a.add(ac);

        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = Ui.column();
        bc.add(Ui.label("Xác thực thẻ: RSA-2048", 17f, true, Ui.TEXT)); bc.add(Box.createVerticalStrut(6));
        bc.add(Ui.label("<html><div style='width:270px'>Máy gửi thử thách ngẫu nhiên, thẻ ký bằng khóa riêng, máy kiểm bằng khóa công khai đã đăng ký lúc phát hành.</div></html>", 13f, false, Ui.MUTED));
        bc.add(Box.createVerticalStrut(14));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); btns.setOpaque(false); btns.setAlignmentX(0);
        btns.add(auth); btns.add(fake); bc.add(btns); bc.add(Box.createVerticalStrut(14));
        JScrollPane sp2 = new JScrollPane(rsaOut); sp2.setAlignmentX(0); sp2.setPreferredSize(new Dimension(300, 280)); bc.add(sp2);
        b.add(bc);
        return twoColumn(a, b);
    }

    private void authenticate(boolean tamper) throws Exception {
        needCard();
        CardService.AuthResult r = service.authenticateCard(tamper);
        rsaOut.setText("Mã thẻ: " + r.cardId + (tamper ? "\nChế độ: MÔ PHỎNG THẺ GIẢ (sửa 1 bit chữ ký)" : "")
                + (r.nonce == null ? "" : "\n\nThử thách (nonce 32 byte):\n" + hex(r.nonce, 0, r.nonce.length)
                + "\n\nChữ ký 256 byte:\n" + hex(r.signature, 0, r.signature.length))
                + "\n\nKết quả: " + r.message);
        realPill.set(r.ok ? "Thẻ thật: hợp lệ" : "Thẻ thật: KHÔNG hợp lệ", r.ok ? Ui.OK : Ui.ERR);
        say(r.message, r.ok);
    }

    private static JTextArea techArea() {
        JTextArea t = new JTextArea(); t.setEditable(false); t.setLineWrap(true);
        t.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        t.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        return t;
    }

    private static String hex(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append(String.format("%02X", b[off + i])).append(i % 16 == 15 ? "\n" : " ");
        return sb.toString().trim();
    }

    private static JPanel previewColumn(Ui.CardView v, String caption) {
        JPanel p = Ui.column();
        JLabel l = Ui.label(caption, 13f, true, Ui.MUTED); l.setAlignmentX(0); v.setAlignmentX(0);
        p.add(l); p.add(Box.createVerticalStrut(10)); p.add(v);
        return p;
    }

    private static JComponent twoColumn(JComponent left, JComponent right) {
        JPanel p = new JPanel(new GridLayout(1, 2, 20, 0)); p.setOpaque(false);
        JPanel l = new JPanel(new BorderLayout()); l.setOpaque(false); l.add(left, BorderLayout.NORTH);
        JPanel r = new JPanel(new BorderLayout()); r.setOpaque(false); r.add(right, BorderLayout.NORTH);
        p.add(l); p.add(r);
        return p;
    }

    // ---------- Kết nối và trạng thái ----------
    private void loadReaders() {
        try {
            List<String> names = PcscTransport.readers();
            readerBox.removeAllItems();
            for (String n : names) readerBox.addItem(n);
            if (names.isEmpty()) connPill.set("Không có đầu đọc", Ui.ERR); else connPill.set("Chưa kết nối", Ui.MUTED);
        } catch (IOException e) { connPill.set("Lỗi PC/SC", Ui.ERR); }
    }

    private void toggleConnection() throws Exception {
        if (service != null) { disconnect(); say("Đã ngắt kết nối.", true); return; }
        if (readerBox.getSelectedItem() == null) throw new IOException("Chưa chọn đầu đọc.");
        transport = new PcscTransport((String) readerBox.getSelectedItem());
        try {
            service = new CardService(transport, (name, cmd, resp) ->
                    log.append("[" + name + "]\n  >> " + cmd + "\n  << " + resp + "\n"), trust);
        } catch (Exception e) { transport.close(); transport = null; throw e; }
        connectBtn.setText("Ngắt kết nối");
        refreshStatus();
        say("Đã kết nối thẻ.", true);
    }

    private void disconnect() {
        if (transport != null) transport.close();
        transport = null; service = null; authenticated = false;
        connectBtn.setText("Kết nối thẻ");
        connPill.set("Chưa kết nối", Ui.MUTED); cardPill.set("Thẻ: –", Ui.MUTED); authPill.set("PIN: chưa xác thực", Ui.MUTED); realPill.set("Thẻ thật: chưa kiểm", Ui.MUTED);
        dots.set(3, 3); triesText.setText("Chưa kết nối thẻ");
    }

    private void refreshStatus() throws Exception {
        CardService.PinStatus s = service.pinStatus();
        connPill.set("Đã kết nối", Ui.OK);
        if (!s.issued) { cardPill.set("Thẻ trống", Ui.WARN); authPill.set("PIN: chưa đặt", Ui.MUTED); dots.set(s.maxTries, s.maxTries); triesText.setText("Thẻ chưa phát hành"); return; }
        cardPill.set(s.triesLeft == 0 ? "Thẻ bị khóa" : "Đã phát hành", s.triesLeft == 0 ? Ui.ERR : Ui.OK);
        authPill.set(authenticated ? "PIN: đã xác thực" : "PIN: chưa xác thực", authenticated ? Ui.OK : Ui.MUTED);
        dots.set(s.triesLeft, s.maxTries);
        triesText.setText(s.triesLeft == 0 ? "PIN đã bị khóa" : "Còn " + s.triesLeft + "/" + s.maxTries + " lần");
    }

    // ---------- Hàm dùng chung ----------
    private void needCard() throws IOException {
        if (service == null) throw new IOException("Chưa kết nối thẻ. Hãy bấm “Kết nối thẻ” ở thanh bên.");
    }

    /** Chạy một thao tác và hiện lỗi bằng tiếng Việt thay vì để ngoại lệ lọt ra. */
    private void run(Action a) {
        try { a.run(); }
        catch (ApduException | IllegalArgumentException | IllegalStateException | IOException e) { say(e.getMessage(), false); }
        catch (Exception e) { say("Lỗi: " + e, false); }
    }

    /** Banner thông báo tự ẩn sau 5 giây. */
    private void say(String msg, boolean ok) {
        Color c = ok ? Ui.OK : Ui.ERR;
        toastLabel.setText((ok ? "✓  " : "✕  ") + msg); toastLabel.setForeground(c);
        toast.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 0, c), BorderFactory.createEmptyBorder(11, 16, 11, 16)));
        toast.setVisible(true);
        if (toastTimer != null) toastTimer.stop();
        toastTimer = new Timer(5000, e -> toast.setVisible(false)); toastTimer.setRepeats(false); toastTimer.start();
        toast.revalidate(); toast.repaint();
    }

    /** "2026-12-03" -> "12/2026". */
    private static String since(String iso) { return iso.length() >= 7 ? iso.substring(5, 7) + "/" + iso.substring(0, 4) : ""; }

    private static String randomId() { return String.format("MB%06d", new Random().nextInt(1_000_000)); }
}
