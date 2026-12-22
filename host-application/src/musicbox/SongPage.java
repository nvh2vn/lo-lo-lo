package musicbox;

import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** Trang Bài hát: danh mục trong database; tối đa 5 bài yêu thích lưu (mã hóa) trên thẻ. */
final class SongPage implements MainWindow.Page {
    private final MainWindow w;
    private final JTextField search = Ui.field(new JTextField(), "Tìm tên bài hoặc tác giả"), title = Ui.field(new JTextField(), "Tên bài"), artist = Ui.field(new JTextField(), "Tác giả / ca sĩ");
    private final JTable all = Ui.table("Mã", "Tên bài", "Tác giả / ca sĩ"), fav = Ui.table("Mã", "Tên bài", "Tác giả / ca sĩ");
    private final List<Integer> ids = new ArrayList<>();
    private boolean loaded;
    private final JComponent view;

    SongPage(MainWindow w) {
        this.w = w;
        JButton find = Ui.secondary("Tìm"), add = Ui.primary("Thêm vào yêu thích"), read = Ui.secondary("Đọc từ thẻ"), remove = Ui.secondary("Bỏ bài đã chọn"), save = Ui.primary("Lưu lên thẻ"), create = Ui.secondary("Thêm vào danh mục");
        find.addActionListener(e -> w.run(this::shown)); search.addActionListener(e -> find.doClick());
        read.addActionListener(e -> w.run(() -> { load(); w.say(ids.isEmpty() ? "Thẻ chưa lưu bài yêu thích nào." : "Đã đọc " + ids.size() + " bài yêu thích từ thẻ.", true); }));
        add.addActionListener(e -> w.run(() -> {
            String id = Ui.selected(all, 0);
            if (id == null) throw new IllegalArgumentException("Hãy chọn một bài trong danh mục.");
            if (!loaded) load();
            if (ids.contains(Integer.valueOf(id))) throw new IllegalArgumentException("Bài này đã có trong danh sách yêu thích.");
            if (ids.size() == CardService.MAX_FAVORITES) throw new IllegalArgumentException("Thẻ lưu tối đa " + CardService.MAX_FAVORITES + " bài. Hãy bỏ bớt một bài.");
            ids.add(Integer.valueOf(id)); draw(); w.say("Đã thêm. Bấm “Lưu lên thẻ” để ghi.", true);
        }));
        remove.addActionListener(e -> w.run(() -> {
            String id = Ui.selected(fav, 0);
            if (id == null) throw new IllegalArgumentException("Hãy chọn một bài trong danh sách yêu thích.");
            ids.remove(Integer.valueOf(id)); draw();
        }));
        save.addActionListener(e -> w.run(() -> { w.card(); if (!loaded) load(); w.card().setFavorites(ids); w.say("Đã lưu " + ids.size() + " bài yêu thích lên thẻ.", true); }));
        create.addActionListener(e -> w.run(() -> { w.shop.addSong(w.session, title.getText(), artist.getText()); title.setText(""); artist.setText(""); shown(); w.say("Đã thêm bài vào danh mục.", true); }));

        Ui.RoundPanel a = Ui.card(new BorderLayout());
        JPanel ac = MainWindow.cardColumn(a, "Danh mục bài hát", null);
        JPanel row = new JPanel(new BorderLayout(Ui.S2, 0)); row.setOpaque(false); row.add(search, BorderLayout.CENTER); row.add(find, BorderLayout.EAST);
        ac.add(Ui.block("Tìm kiếm", row)); ac.add(Ui.scroll(all, 260)); ac.add(Box.createVerticalStrut(Ui.S3)); ac.add(Ui.buttonRow(add));
        if (w.session.can(Session.Perm.MANAGE_ROOMS)) {
            ac.add(Box.createVerticalStrut(Ui.S4)); ac.add(Ui.divider()); ac.add(Box.createVerticalStrut(Ui.S4));
            ac.add(Ui.pair(Ui.block("Tên bài mới", title), Ui.block("Tác giả / ca sĩ", artist))); ac.add(Ui.buttonRow(create));
        }
        Ui.RoundPanel b = Ui.card(new BorderLayout());
        JPanel bc = MainWindow.cardColumn(b, "Bài yêu thích trên thẻ", "Khách nhập PIN trước. Tối đa 5 bài, lưu mã hóa trên thẻ nên đi cơ sở nào cũng có.");
        bc.add(Ui.scroll(fav, 190)); bc.add(Box.createVerticalStrut(Ui.S3)); bc.add(Ui.buttonRow(read, remove, save));
        view = MainWindow.twoColumn(a, b);
    }

    @Override public JComponent view() { return view; }
    @Override public void shown() throws Exception { Ui.fill(all, w.shop.store.songs(search.getText())); }
    @Override public void cardChanged() { ids.clear(); loaded = false; Ui.fill(fav, new ArrayList<>()); }

    private void load() throws Exception { List<Integer> l = w.card().favorites(); ids.clear(); ids.addAll(l); loaded = true; draw(); }

    private void draw() throws Exception {
        List<Object[]> rows = new ArrayList<>(), songs = w.shop.store.songs("");
        for (int id : ids) {
            Object[] row = {id, "(không còn trong danh mục)", ""};
            for (Object[] s : songs) if (s[0].equals(id)) row = s;
            rows.add(row);
        }
        Ui.fill(fav, rows);
    }
}
