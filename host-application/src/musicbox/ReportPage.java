package musicbox;

import java.awt.BorderLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** Trang Báo cáo (quản trị): doanh thu theo ngày, tháng, phòng; xuất CSV; nhật ký thao tác. */
final class ReportPage implements MainWindow.Page {
    private static final String[] GROUPS = {"day", "month", "room"}, HEAD = {"Nhóm", "Số lượt thanh toán", "Doanh thu (đồng)"};
    private final MainWindow w;
    private final JTextField from = Ui.field(new JTextField(LocalDate.now().withDayOfMonth(1).toString()), "2026-12-01"), to = Ui.field(new JTextField(LocalDate.now().toString()), "2026-12-31");
    private final JComboBox<String> group = new JComboBox<>(new String[] {"Theo ngày", "Theo tháng", "Theo phòng"});
    private final Ui.Metric revenue = new Ui.Metric("Doanh thu (đã thanh toán)", Ui.Glyph.CHART), topups = new Ui.Metric("Tiền khách nạp trước", Ui.Glyph.WALLET), count = new Ui.Metric("Lượt thanh toán", Ui.Glyph.ROOM);
    private final JTable table = Ui.table("Nhóm", "Số lượt", "Doanh thu"), audit = Ui.table("Thời gian", "Tài khoản", "Thao tác", "Thẻ", "Chi tiết");
    private List<Object[]> rows = new ArrayList<>();
    private final JPanel view = new JPanel(new BorderLayout(0, Ui.S4));

    ReportPage(MainWindow w) {
        this.w = w;
        JButton go = Ui.primary("Xem báo cáo"), csv = Ui.secondary("Xuất CSV…");
        go.addActionListener(e -> w.run(this::shown)); csv.addActionListener(e -> w.run(this::export)); group.addActionListener(e -> w.run(this::shown));
        JPanel metrics = new JPanel(new java.awt.GridLayout(1, 3, Ui.S3, 0)); metrics.setOpaque(false); metrics.add(revenue); metrics.add(topups); metrics.add(count);
        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = MainWindow.cardColumn(a, "Doanh thu", "Tiền nạp là tiền khách trả trước nên để riêng, không tính vào doanh thu.");
        ac.add(Ui.pair(Ui.block("Từ ngày (năm-tháng-ngày)", from), Ui.block("Đến ngày", to))); ac.add(Ui.block("Nhóm", group));
        ac.add(Ui.scroll(table, 220)); ac.add(Box.createVerticalStrut(Ui.S3)); ac.add(Ui.buttonRow(go, csv));
        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = MainWindow.cardColumn(b, "Nhật ký thao tác (200 dòng gần nhất)", null);
        bc.add(Ui.scroll(audit, 260));
        view.setOpaque(false); view.add(metrics, BorderLayout.NORTH); view.add(a, BorderLayout.CENTER); view.add(b, BorderLayout.SOUTH);
    }

    @Override public JComponent view() { return view; }

    @Override public void shown() throws Exception {
        LocalDate f, t;
        try { f = LocalDate.parse(from.getText().trim()); t = LocalDate.parse(to.getText().trim()); }
        catch (DateTimeParseException e) { throw new IllegalArgumentException("Ngày phải có dạng 2026-12-31."); }
        rows = w.shop.revenue(w.session, GROUPS[group.getSelectedIndex()], f, t);
        long[] sum = w.shop.totals(w.session, f, t); int n = 0;
        List<Object[]> shown = new ArrayList<>();
        for (Object[] r : rows) { n += (Integer) r[1]; shown.add(new Object[] {r[0], r[1], Wallet.vnd((Long) r[2])}); }
        Ui.fill(table, shown); Ui.fill(audit, w.shop.auditLog(w.session));
        revenue.set(Wallet.vnd(sum[0]), f + " đến " + t, Ui.OK); topups.set(Wallet.vnd(sum[1]), "Không tính vào doanh thu", Ui.TEXT); count.set(String.valueOf(n), "Trong khoảng ngày đã chọn", Ui.TEXT);
    }

    private void export() throws Exception {
        shown();
        JFileChooser fc = new JFileChooser(); fc.setSelectedFile(new java.io.File("doanh-thu.csv"));
        if (fc.showSaveDialog(view) != JFileChooser.APPROVE_OPTION) return;
        java.nio.file.Path p = fc.getSelectedFile().toPath();
        if (Files.exists(p) && JOptionPane.showConfirmDialog(view, "Ghi đè " + p.getFileName() + "?", "Xuất CSV", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        Files.write(p, ShopService.csv(HEAD, rows).getBytes(StandardCharsets.UTF_8));
        w.say("Đã xuất " + rows.size() + " dòng ra " + p + ".", true);
    }
}
