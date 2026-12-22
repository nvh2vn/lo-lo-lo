package musicbox;

import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** Trang Ví: số dư và điểm trên thẻ, nạp tiền, nhật ký trên thẻ cạnh lịch sử trong database. */
final class WalletPage implements MainWindow.Page {
    private final MainWindow w;
    private final Ui.Metric balance = new Ui.Metric("Số dư trên thẻ", Ui.Glyph.WALLET), tier = new Ui.Metric("Hạng thành viên", Ui.Glyph.CARD), points = new Ui.Metric("Điểm", Ui.Glyph.CHART);
    private final JTextField amount = Ui.field(new JTextField(), "Số tiền, ví dụ 200000");
    private final JTable onCard = Ui.table("Số", "Thời gian", "Loại", "Số tiền", "Số dư sau"),
            inDb = Ui.table("Số", "Thời gian", "Loại", "Số tiền", "Số dư sau", "Nhân viên", "Trạng thái", "Biên nhận");
    private final JPanel view = new JPanel(new BorderLayout(0, Ui.S4));

    WalletPage(MainWindow w) {
        this.w = w;
        JPanel metrics = new JPanel(new java.awt.GridLayout(1, 3, Ui.S3, 0)); metrics.setOpaque(false);
        metrics.add(balance); metrics.add(tier); metrics.add(points);

        JButton read = Ui.secondary("Đọc ví từ thẻ"), topup = Ui.primary("Nạp tiền");
        read.addActionListener(e -> w.run(() -> { load(); w.say("Đã đọc ví từ thẻ.", true); }));
        topup.addActionListener(e -> w.run(this::topup));
        amount.addActionListener(e -> topup.doClick());
        JPanel quick = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, Ui.S1, 0)); quick.setOpaque(false); quick.setAlignmentX(0);
        for (long v : new long[] {100_000, 200_000, 500_000, 1_000_000}) {
            JButton b = Ui.link(Wallet.vnd(v)); b.addActionListener(e -> amount.setText(String.valueOf(v))); quick.add(b);
        }
        quick.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, quick.getPreferredSize().height));

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = MainWindow.cardColumn(a, "Nạp tiền", "Thu tiền mặt của khách rồi nạp vào thẻ. Lệnh nạp có mã xác thực của quầy nên khách không tự nạp được.");
        ac.add(Ui.block("Số tiền (1.000đ – 5.000.000đ)", amount)); ac.add(quick); ac.add(Box.createVerticalStrut(Ui.S3)); ac.add(Ui.buttonRow(topup, read));
        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = MainWindow.cardColumn(b, "Nhật ký trên thẻ (10 giao dịch gần nhất)", null);
        bc.add(Ui.scroll(onCard, 210));
        Ui.RoundPanel c = Ui.card(new BorderLayout());
        JPanel cc = MainWindow.cardColumn(c, "Lịch sử trong database", null);
        cc.add(Ui.scroll(inDb, 200));

        view.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, Ui.S4)); top.setOpaque(false);
        top.add(metrics, BorderLayout.NORTH); top.add(MainWindow.twoColumn(a, b), BorderLayout.CENTER);
        view.add(top, BorderLayout.NORTH); view.add(c, BorderLayout.CENTER);
        cardChanged();
    }

    @Override public JComponent view() { return view; }

    @Override public void shown() throws Exception { if (w.connected() && w.card().pinVerified()) load(); }

    @Override public void cardChanged() {
        balance.set("–", "Khách nhập PIN để xem", Ui.MUTED); tier.set("–", " ", Ui.MUTED); points.set("–", "10.000đ thanh toán = 1 điểm", Ui.MUTED);
        amount.setText(""); Ui.fill(onCard, new ArrayList<>()); Ui.fill(inDb, new ArrayList<>());
    }

    private void load() throws Exception {
        CardService card = w.card();
        show(card.wallet());
        List<Object[]> rows = new ArrayList<>();
        for (Wallet.Entry e : card.history()) rows.add(new Object[] {e.counter, ShopStore.stamp(e.at), Wallet.typeName(e.type), Wallet.vnd(e.amount), Wallet.vnd(e.balanceAfter)});
        Ui.fill(onCard, rows);
        Ui.fill(inDb, w.shop.store.transactions(card.cardId()));
    }

    private void show(Wallet v) {
        balance.set(Wallet.vnd(v.balance), "Giao dịch gần nhất: số " + v.counter, Ui.OK);
        Tier t = v.tier();
        tier.set(t.label, t.discountPercent == 0 ? "Chưa có ưu đãi" : "Giảm " + t.discountPercent + "% tiền giờ" + (t.vipAllowed() ? ", được mở phòng VIP" : ""), Ui.TEXT);
        String next = "Đã ở hạng cao nhất";
        for (Tier x : Tier.values()) if (x.minPoints > v.points) { next = "Còn " + (x.minPoints - v.points) + " điểm lên hạng " + x.label; break; }
        points.set(String.valueOf(v.points), next, Ui.TEXT);
    }

    private void topup() throws Exception {
        CardService card = w.card();
        long v = money(amount.getText());
        if (JOptionPane.showConfirmDialog(view, "Đã thu " + Wallet.vnd(v) + " tiền mặt và nạp vào thẻ " + card.cardId() + "?", "Nạp tiền", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Wallet after = w.shop.topup(w.session, card, v);
        amount.setText(""); load();
        w.say("Đã nạp " + Wallet.vnd(v) + ". Số dư mới: " + Wallet.vnd(after.balance) + ".", true);
    }

    /** "200.000" hoặc "200000đ" -> 200000. */
    static long money(String s) {
        String d = s.replaceAll("[\\s.,đ]", "");
        if (!d.matches("[0-9]{1,9}")) throw new IllegalArgumentException("Số tiền không hợp lệ. Ví dụ: 200000.");
        return Long.parseLong(d);
    }
}
