package musicbox;

import java.awt.BorderLayout;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;

/** Trang Phiên hát: tình trạng phòng, mở phiên, chốt giờ ra, thanh toán bằng thẻ. Quản trị sửa phòng và giá ở cuối trang. */
final class RoomPage implements MainWindow.Page {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final MainWindow w;
    private final JTable table = Ui.table("Phòng", "Loại", "Giá/giờ", "Tình trạng", "Khách", "Thẻ", "Giờ vào", "Giờ ra", "Tạm tính");
    private final JTextArea bill = new JTextArea(9, 30);
    private final JTextField name = Ui.field(new JTextField(), "Tên phòng"), rate = Ui.field(new JTextField(), "Giá một giờ, ví dụ 60000");
    private final JCheckBox vip = new JCheckBox("Phòng VIP (hạng Vàng trở lên)"), active = new JCheckBox("Đang phục vụ", true);
    private List<ShopStore.Room> rooms = new ArrayList<>();
    private Map<Integer, ShopStore.SingSession> open = new HashMap<>();
    private final JPanel view = new JPanel(new BorderLayout(0, Ui.S4));

    RoomPage(MainWindow w) {
        this.w = w;
        boolean admin = w.session.can(Session.Perm.MANAGE_ROOMS);
        JButton start = Ui.primary("Mở phiên cho thẻ đang chọn"), stop = Ui.secondary("Chốt giờ ra"), resume = Ui.secondary("Hát tiếp"), pay = Ui.primary("Thanh toán bằng thẻ"),
                reload = Ui.link("Làm mới"), custom = Ui.link("Chỉnh giờ ra…");
        start.addActionListener(e -> w.run(() -> {
            ShopStore.Room r = room();
            w.shop.openSession(w.session, w.card(), r.id); w.refreshStatus(); load();
            w.say("Đã mở " + r.name + " cho thẻ " + w.card().cardId() + ", giá " + Wallet.vnd(r.rate) + "/giờ.", true);
        }));
        stop.addActionListener(e -> w.run(() -> stop(LocalDateTime.now())));
        custom.setToolTipText("Chỉ quản trị; được ghi vào nhật ký thao tác");
        custom.addActionListener(e -> w.run(() -> {
            ShopStore.SingSession s = session();
            String v = (String) JOptionPane.showInputDialog(view, "Giờ vào " + s.start.format(FMT) + ". Nhập giờ ra (ngày/tháng/năm giờ:phút):", "Chỉnh giờ ra",
                    JOptionPane.PLAIN_MESSAGE, null, null, s.start.plusMinutes(61).format(FMT));
            if (v == null) return;
            try { stop(LocalDateTime.parse(v.trim(), FMT)); }
            catch (DateTimeParseException ex) { throw new IllegalArgumentException("Giờ ra phải có dạng 22/12/2026 21:30."); }
        }));
        resume.addActionListener(e -> w.run(() -> { w.shop.resume(w.session, session().id); load(); w.say("Đã bỏ giờ ra, tiếp tục tính giờ.", true); }));
        pay.addActionListener(e -> w.run(this::pay));
        reload.addActionListener(e -> w.run(this::load));
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) fillForm(); });

        bill.setEditable(false); bill.setFont(Ui.mono(13f)); bill.setBackground(Ui.BG); bill.setForeground(Ui.TEXT);
        bill.setBorder(BorderFactory.createEmptyBorder(Ui.S3, Ui.S3, Ui.S3, Ui.S3)); bill.setAlignmentX(0);
        bill.getAccessibleContext().setAccessibleName("Hóa đơn");

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = MainWindow.cardColumn(a, "Phòng và phiên đang mở", null);
        ac.add(Ui.scroll(table, 230)); ac.add(Box.createVerticalStrut(Ui.S3));
        ac.add(admin ? Ui.buttonRow(start, stop, resume, pay, custom, reload) : Ui.buttonRow(start, stop, resume, pay, reload));
        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = MainWindow.cardColumn(b, "Hóa đơn", "Tính theo phút, tối thiểu 30 phút, làm tròn lên 1.000đ, trừ ưu đãi hạng.");
        bc.add(bill);
        JComponent right;
        if (admin) {
            JButton save = Ui.primary("Lưu phòng đang chọn"), add = Ui.secondary("Thêm phòng mới");
            save.addActionListener(e -> w.run(() -> saveRoom(room().id))); add.addActionListener(e -> w.run(() -> saveRoom(null)));
            Ui.RoundPanel c = Ui.card(new BorderLayout());
            JPanel cc = MainWindow.cardColumn(c, "Quản lý phòng", "Đổi giá không ảnh hưởng phiên đang mở.");
            vip.setOpaque(false); active.setOpaque(false); vip.setAlignmentX(0); active.setAlignmentX(0);
            cc.add(Ui.pair(Ui.block("Tên phòng", name), Ui.block("Giá một giờ", rate)));
            cc.add(vip); cc.add(active); cc.add(Box.createVerticalStrut(Ui.S3)); cc.add(Ui.buttonRow(save, add));
            right = c;
        } else { right = new JPanel(); right.setOpaque(false); }
        view.setOpaque(false); view.add(a, BorderLayout.NORTH); view.add(MainWindow.twoColumn(b, right), BorderLayout.CENTER);
    }

    @Override public JComponent view() { return view; }
    @Override public void shown() throws Exception { load(); }
    @Override public void cardChanged() { bill.setText(""); }

    private void load() throws Exception {
        int keep = table.getSelectedRow();
        rooms = w.shop.store.rooms(); open = new HashMap<>();
        for (ShopStore.SingSession s : w.shop.store.openSessions()) open.put(s.roomId, s);
        List<Object[]> rows = new ArrayList<>(); LocalDateTime now = LocalDateTime.now();
        for (ShopStore.Room r : rooms) {
            ShopStore.SingSession s = open.get(r.id);
            rows.add(new Object[] {r.name, r.vip ? "VIP" : "Thường", Wallet.vnd(r.rate), !r.active ? "Ngưng" : s == null ? "Trống" : s.end == null ? "Đang hát" : "Chờ thanh toán",
                    s == null ? "" : s.member, s == null ? "" : s.cardId, s == null ? "" : s.start.format(FMT), s == null || s.end == null ? "" : s.end.format(FMT),
                    s == null ? "" : Wallet.vnd(ShopService.bill(s, now, Tier.MEMBER).total)});
        }
        Ui.fill(table, rows);
        if (keep >= 0 && keep < rows.size()) table.setRowSelectionInterval(keep, keep);
    }

    private ShopStore.Room room() {
        int i = table.getSelectedRow();
        if (i < 0 || i >= rooms.size()) throw new IllegalArgumentException("Hãy chọn một phòng trong bảng.");
        return rooms.get(i);
    }

    /** Phiên của phòng đang chọn; chưa chọn phòng thì lấy phiên của thẻ đang cắm. */
    private ShopStore.SingSession session() throws Exception {
        ShopStore.SingSession s = table.getSelectedRow() < 0 && w.connected() ? w.shop.store.openSessionOf(w.card().cardId()) : open.get(room().id);
        if (s == null) throw new IllegalStateException("Phòng này không có phiên đang mở.");
        return w.shop.store.openSession(s.id) == null ? s : w.shop.store.openSession(s.id);
    }

    private void stop(LocalDateTime end) throws Exception {
        int id = session().id;
        w.shop.stopClock(w.session, id, end); load();
        ShopStore.SingSession s = w.shop.store.openSession(id);
        boolean pin = w.connected() && w.card().pinVerified() && s.cardId.equals(w.card().cardId());
        Tier t = pin ? w.card().wallet().tier() : Tier.MEMBER;
        bill.setText(text(s, ShopService.bill(s, s.end, t), t) + (pin ? "" : "\n(Chưa tính ưu đãi hạng: khách chưa nhập PIN)"));
        w.say("Đã chốt giờ ra. " + (pin ? "Bấm “Thanh toán bằng thẻ”." : "Khách cắm thẻ và nhập PIN để thanh toán."), true);
    }

    private static String text(ShopStore.SingSession s, Fee f, Tier t) {
        return s.room + "  (" + Wallet.vnd(s.rate) + "/giờ)\nThẻ:       " + s.cardId + "\nVào:       " + s.start.format(FMT) + "\nRa:        " + s.end.format(FMT)
                + "\nTính tiền: " + f.minutes + " phút\nTiền giờ:  " + Wallet.vnd(f.gross) + "\nƯu đãi:    " + (f.discount > 0 ? "-" : "") + Wallet.vnd(f.discount) + " (" + t.label + ", " + t.discountPercent + "%)\nPHẢI TRẢ:  " + Wallet.vnd(f.total);
    }

    private void pay() throws Exception {
        ShopStore.SingSession s = session();
        ShopService.Payment p;
        try { p = w.shop.pay(w.session, w.card(), s.id); } finally { load(); }
        bill.setText(text(p.session, p.fee, p.before.tier()) + "\n\nSố dư còn: " + Wallet.vnd(p.after.balance) + "\nĐiểm:      " + p.before.points + " -> " + p.after.points + " (" + p.after.tier().label + ")"
                + "\nBiên nhận: " + (p.receiptOk ? "thẻ đã ký RSA, chữ ký hợp lệ" : "CHƯA có chữ ký của thẻ"));
        w.say("Đã thanh toán " + Wallet.vnd(p.fee.total) + ". Số dư còn " + Wallet.vnd(p.after.balance) + ".", true);
    }

    private void fillForm() {
        int i = table.getSelectedRow(); if (i < 0 || i >= rooms.size()) return;
        ShopStore.Room r = rooms.get(i); name.setText(r.name); rate.setText(String.valueOf(r.rate)); vip.setSelected(r.vip); active.setSelected(r.active);
    }

    private void saveRoom(Integer id) throws Exception {
        w.shop.saveRoom(w.session, id, name.getText(), vip.isSelected(), (int) WalletPage.money(rate.getText()), active.isSelected());
        load(); w.say("Đã lưu phòng " + name.getText().trim() + ".", true);
    }
}
