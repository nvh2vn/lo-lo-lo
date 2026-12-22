package musicbox;

import java.awt.BorderLayout;
import javax.swing.*;

/** Trang Khách hàng: tìm kiếm, báo mất, thu hồi, khôi phục và chuyển số dư sang thẻ cấp lại. */
final class MemberPage implements MainWindow.Page {
    private final MainWindow w;
    private final JTextField search = Ui.field(new JTextField(), "Mã thẻ, họ tên hoặc số điện thoại");
    private final JTable table = Ui.table("Mã thẻ", "Họ tên", "SĐT", "Trạng thái", "Số dư gần nhất", "Hạng (điểm)", "Ngày đăng ký");
    private final JPanel view = new JPanel(new BorderLayout());

    MemberPage(MainWindow w) {
        this.w = w;
        boolean admin = w.session.can(Session.Perm.CARD_ADMIN);
        JButton find = Ui.secondary("Tìm"), lost = Ui.primary("Báo mất thẻ…"), revoke = Ui.secondary("Thu hồi…"), restore = Ui.secondary("Khôi phục…"), move = Ui.primary("Chuyển số dư sang thẻ đang cắm");
        find.addActionListener(e -> w.run(this::shown)); search.addActionListener(e -> find.doClick());
        lost.addActionListener(e -> w.run(() -> status(ShopStore.CardStatus.LOST, "Báo mất thẻ")));
        revoke.addActionListener(e -> w.run(() -> status(ShopStore.CardStatus.REVOKED, "Thu hồi thẻ")));
        restore.addActionListener(e -> w.run(() -> status(ShopStore.CardStatus.ACTIVE, "Khôi phục thẻ")));
        move.addActionListener(e -> w.run(this::transfer));
        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel c = MainWindow.cardColumn(a, "Khách hàng và thẻ", null);
        JPanel row = new JPanel(new BorderLayout(Ui.S2, 0)); row.setOpaque(false); row.add(search, BorderLayout.CENTER); row.add(find, BorderLayout.EAST);
        c.add(Ui.block("Tìm kiếm", row)); c.add(Ui.scroll(table, 360)); c.add(Box.createVerticalStrut(Ui.S3));
        c.add(admin ? Ui.buttonRow(lost, revoke, restore, move) : Ui.buttonRow(lost));
        c.add(Box.createVerticalStrut(Ui.S3));
        c.add(Ui.paragraph("Cấp lại thẻ mất: báo mất thẻ cũ → phát hành thẻ mới, khách đổi và nhập PIN → chọn thẻ cũ trong bảng rồi chuyển số dư. Mỗi thẻ mất chỉ chuyển được một lần.", 760));
        view.setOpaque(false); view.add(a, BorderLayout.NORTH);
    }

    @Override public JComponent view() { return view; }
    @Override public void shown() throws Exception { Ui.fill(table, w.shop.store.members(search.getText())); }

    private String chosen() {
        String id = Ui.selected(table, 0);
        if (id == null) throw new IllegalArgumentException("Hãy chọn một thẻ trong bảng.");
        return id;
    }

    private void status(ShopStore.CardStatus st, String title) throws Exception {
        String id = chosen();
        String reason = JOptionPane.showInputDialog(view, title + " " + id + ".\nLý do:", title, JOptionPane.PLAIN_MESSAGE);
        if (reason == null) return;
        w.shop.setStatus(w.session, id, st, reason);
        shown(); if (w.connected()) w.refreshStatus();
        w.say(title + " " + id + ": xong.", true);
    }

    private void transfer() throws Exception {
        String old = chosen(); CardService card = w.card();
        if (JOptionPane.showConfirmDialog(view, "Chuyển số dư và điểm của thẻ " + old + " sang thẻ " + card.cardId() + "?\nChỉ làm được một lần.", "Cấp lại thẻ", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Wallet v = w.shop.transfer(w.session, card, old);
        shown(); w.say("Đã chuyển. Thẻ mới có " + Wallet.vnd(v.balance) + " và " + v.points + " điểm.", true);
    }
}
