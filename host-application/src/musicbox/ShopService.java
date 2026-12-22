package musicbox;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

/**
 * Quy tắc nghiệp vụ của quán: nạp tiền, phiên hát, thanh toán, khóa/cấp lại thẻ, báo cáo. Quyền được kiểm ở đây, không chỉ ẩn nút.
 *
 * Thứ tự của mọi giao dịch tiền: ghi PENDING vào database -> gửi lệnh cho thẻ -> thẻ xác nhận -> DONE.
 * Mất kết nối giữa chừng thì không gửi lại lệnh; lần sau đọc nhật ký trên thẻ để biết lệnh đã chạy hay chưa (reconcile).
 */
public final class ShopService {
    public final ShopStore store;
    private final TrustStore trust;

    public ShopService(ShopStore store, TrustStore trust) { this.store = store; this.trust = trust; }

    // ---------- Kiểm tra thẻ ----------
    /** Thẻ báo mất hoặc đã thu hồi thì không dùng được, kể cả nhập đúng PIN. */
    public void requireActive(String cardId) throws IOException {
        String[] s = store.cardStatus(cardId);
        if (s == null) throw new IllegalStateException("Thẻ " + cardId + " không có trong hệ thống.");
        ShopStore.CardStatus st = ShopStore.CardStatus.valueOf(s[0]);
        if (st != ShopStore.CardStatus.ACTIVE) throw new IllegalStateException("Thẻ " + cardId + " không dùng được: " + st.label.toLowerCase() + (s[1] == null ? "" : " (" + s[1] + ")") + ".");
    }

    public ShopStore.CardStatus status(String cardId) throws IOException {
        String[] s = store.cardStatus(cardId); return s == null ? null : ShopStore.CardStatus.valueOf(s[0]);
    }

    /** Thẻ thật, đang hoạt động và khách đã nhập PIN; đối soát giao dịch dở trước khi làm giao dịch mới. Trả mã thẻ. */
    private String ready(CardService card) throws IOException, ApduException {
        String id = card.cardId();
        requireActive(id);
        if (!card.pinVerified()) throw new IllegalStateException("Khách cần nhập PIN ở trang “Mã PIN” trước.");
        reconcile(card, id);
        return id;
    }

    // ---------- Giao dịch ----------
    public Wallet topup(Session by, CardService card, long amount) throws IOException, ApduException {
        by.require(Session.Perm.WALLET);
        String id = ready(card);
        Wallet w = card.wallet();
        if (amount < Wallet.MIN_TXN || amount > Wallet.MAX_TXN)
            throw new IllegalArgumentException("Mỗi lần nạp từ " + Wallet.vnd(Wallet.MIN_TXN) + " đến " + Wallet.vnd(Wallet.MAX_TXN) + ".");
        if (w.balance + amount > Wallet.MAX_BALANCE)
            throw new IllegalArgumentException("Số dư tối đa là " + Wallet.vnd(Wallet.MAX_BALANCE) + ". Thẻ đang có " + Wallet.vnd(w.balance) + ".");
        ShopStore.Txn t = txn(id, w, Wallet.TOPUP, amount, by);
        byte[] key = by.topupKey(id);
        Wallet after = run(t, () -> card.topup(key, Wallet.TOPUP, t.counter, amount, 0, t.at));
        audit(by, "Nạp tiền", id, Wallet.vnd(amount) + ", số dư " + Wallet.vnd(after.balance));
        return after;
    }

    private static ShopStore.Txn txn(String cardId, Wallet w, int type, long amount, Session by) {
        ShopStore.Txn t = new ShopStore.Txn();
        t.cardId = cardId; t.counter = w.counter + 1; t.type = type; t.amount = amount; t.username = by.username; t.at = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        return t;
    }

    private interface CardCall { Wallet run() throws IOException, ApduException; }

    private Wallet run(ShopStore.Txn t, CardCall call) throws IOException, ApduException {
        t.id = store.insertPending(t);
        Wallet after;
        try { after = call.run(); }
        catch (ApduException e) { store.dropPending(t.id); throw e; }     // thẻ trả lời từ chối: chắc chắn chưa trừ/cộng tiền
        catch (IOException e) { throw new IOException("Mất kết nối khi thẻ đang ghi (" + e.getMessage() + "). Chưa rõ thẻ đã ghi hay chưa: hãy nối lại thẻ và nhập PIN, phần mềm sẽ tự đối soát.", e); }
        store.complete(t, after.balance, after.points);
        return after;
    }

    /** Đối soát giao dịch PENDING của thẻ với nhật ký trên thẻ. Trả câu tóm tắt, hoặc null nếu không có gì dở dang. Cần đã nhập PIN. */
    public String reconcile(CardService card, String cardId) throws IOException, ApduException {
        List<ShopStore.Txn> list = store.pending(cardId);
        if (list.isEmpty()) return null;
        Wallet w = card.wallet(); List<Wallet.Entry> log = card.history();
        int done = 0, dropped = 0;
        for (ShopStore.Txn t : list) {
            if (t.counter > w.counter) { store.dropPending(t.id); dropped++; continue; }
            Wallet.Entry e = null;
            for (Wallet.Entry x : log) if (x.counter == t.counter) e = x;
            if (e == null || e.type != t.type || e.amount != t.amount)
                throw new IllegalStateException("Giao dịch số " + t.counter + " trong database không khớp nhật ký trên thẻ. Cần quản trị kiểm tra.");
            store.complete(t, e.balanceAfter, w.points); done++;
        }
        store.audit(LocalDateTime.now(), list.get(0).username, "Đối soát", cardId, done + " giao dịch thẻ đã ghi, " + dropped + " giao dịch thẻ chưa ghi");
        return "Đã đối soát sau khi mất kết nối: " + done + " giao dịch thẻ đã ghi, " + dropped + " giao dịch thẻ chưa ghi (đã hủy).";
    }

    // ---------- Phiên hát ----------
    public void openSession(Session by, CardService card, int roomId) throws IOException, ApduException {
        by.require(Session.Perm.ROOM_SESSION);
        CardService.AuthResult r = card.authenticateCard(false);
        if (!r.ok) throw new IllegalStateException(r.message);
        requireActive(r.cardId);
        ShopStore.Room room = store.room(roomId);
        if (room == null || !room.active) throw new IllegalStateException("Phòng này đang ngưng phục vụ.");
        if (room.vip) {
            if (!card.pinVerified()) throw new IllegalStateException("Phòng VIP dành cho hạng Vàng trở lên: khách cần nhập PIN để đọc hạng trên thẻ.");
            Wallet w = card.wallet();
            if (!w.tier().vipAllowed()) throw new IllegalStateException("Phòng VIP dành cho hạng Vàng trở lên. Khách đang ở hạng " + w.tier().label + " (" + w.points + " điểm).");
        }
        store.insertSession(roomId, r.cardId, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS), room.rate, by.username);
        audit(by, "Mở phiên hát", r.cardId, room.name);
    }

    /** Chốt giờ ra: khách có nạp thêm tiền cũng không bị tính thêm phút. */
    public void stopClock(Session by, int sessionId, LocalDateTime end) throws IOException {
        by.require(Session.Perm.ROOM_SESSION);
        ShopStore.SingSession s = open(sessionId);
        if (Math.abs(ChronoUnit.SECONDS.between(end, LocalDateTime.now())) > 60) {   // giờ ra khác giờ thực: chỉ quản trị, có ghi nhật ký
            by.require(Session.Perm.MANAGE_ROOMS);
            audit(by, "Chỉnh giờ ra", s.cardId, s.room + ": " + ShopStore.stamp(end));
        }
        if (end.isBefore(s.start)) throw new IllegalArgumentException("Giờ ra không được trước giờ vào.");
        store.setSessionEnd(sessionId, end.truncatedTo(ChronoUnit.SECONDS));
    }

    /** Khách đổi ý, hát tiếp: bỏ giờ ra đã chốt. */
    public void resume(Session by, int sessionId) throws IOException {
        by.require(Session.Perm.ROOM_SESSION);
        open(sessionId);
        store.setSessionEnd(sessionId, null);
    }

    private ShopStore.SingSession open(int id) throws IOException {
        ShopStore.SingSession s = store.openSession(id);
        if (s == null) throw new IllegalStateException("Phiên hát này đã được thanh toán.");
        return s;
    }

    /** Hóa đơn tạm tính theo hạng hiện tại (hạng trước lần thanh toán này). */
    public static Fee bill(ShopStore.SingSession s, LocalDateTime now, Tier tier) { return new Fee(s.rate, s.start, s.end != null ? s.end : now, tier); }

    public static final class Payment {
        public final Fee fee; public final Wallet before, after; public final boolean receiptOk; public final ShopStore.SingSession session;
        Payment(Fee f, Wallet b, Wallet a, boolean r, ShopStore.SingSession s) { fee = f; before = b; after = a; receiptOk = r; session = s; }
    }

    /** Thanh toán phiên đã chốt giờ bằng tiền trên thẻ, thẻ ký biên nhận. Thiếu tiền thì phiên vẫn mở. */
    public Payment pay(Session by, CardService card, int sessionId) throws IOException, ApduException {
        by.require(Session.Perm.ROOM_SESSION);
        String id = ready(card);
        ShopStore.SingSession s = open(sessionId);
        if (!s.cardId.equals(id)) throw new IllegalStateException("Phiên này mở bằng thẻ " + s.cardId + ", thẻ đang chọn là " + id + ".");
        if (s.end == null) throw new IllegalStateException("Bấm “Chốt giờ ra” trước khi thanh toán.");
        Wallet w = card.wallet();
        Fee fee = bill(s, s.end, w.tier());
        if (fee.total > Wallet.MAX_TXN) throw new IllegalStateException("Hóa đơn " + Wallet.vnd(fee.total) + " vượt mức một lần thanh toán bằng thẻ (" + Wallet.vnd(Wallet.MAX_TXN) + ").");
        if (w.balance < fee.total) throw new IllegalStateException("Thẻ còn " + Wallet.vnd(w.balance) + ", cần " + Wallet.vnd(fee.total) + ". Nạp thêm ít nhất " + Wallet.vnd(fee.total - w.balance) + " rồi thanh toán lại; giờ ra đã được giữ.");
        store.setSessionBill(sessionId, fee);
        ShopStore.Txn t = txn(id, w, Wallet.PAY, fee.total, by); t.sessionId = sessionId;
        Wallet after = run(t, () -> card.pay(t.counter, fee.total, t.at));
        audit(by, "Thanh toán", id, s.room + ", " + fee.minutes + " phút, " + Wallet.vnd(fee.total));
        return new Payment(fee, w, after, signReceipt(card, t), s);
    }

    /** Biên nhận: thẻ ký giao dịch vừa rồi, máy kiểm bằng khóa công khai đã đăng ký rồi mới lưu. Tiền đã trừ xong nên lỗi ở đây chỉ báo, không hủy. */
    private boolean signReceipt(CardService card, ShopStore.Txn t) {
        try {
            Wallet.Entry e = card.history().get(0);
            byte[] sig = card.receipt();
            boolean ok = e.counter == t.counter && CardService.verifyReceipt(trust.get(t.cardId), t.cardId, e.raw(), sig);
            if (ok) store.saveReceipt(t.id, Base64.getEncoder().encodeToString(sig));
            return ok;
        } catch (IOException | ApduException e) { return false; }
    }

    // ---------- Khóa, khôi phục, cấp lại thẻ ----------
    /** Báo mất: nhân viên làm được. Thu hồi và khôi phục: chỉ quản trị. */
    public void setStatus(Session by, String cardId, ShopStore.CardStatus st, String reason) throws IOException {
        by.require(st == ShopStore.CardStatus.LOST ? Session.Perm.REPORT_LOST : Session.Perm.CARD_ADMIN);
        ShopStore.CardStatus now = status(cardId);
        if (now == null) throw new IllegalStateException("Không có thẻ " + cardId + ".");
        if (now == st) throw new IllegalStateException("Thẻ " + cardId + " đã ở trạng thái “" + st.label + "”.");
        if (now == ShopStore.CardStatus.REVOKED) by.require(Session.Perm.CARD_ADMIN);
        if (reason == null || reason.trim().isEmpty()) throw new IllegalArgumentException("Hãy nhập lý do.");
        if (st == ShopStore.CardStatus.ACTIVE && store.transferred(cardId)) throw new IllegalStateException("Số dư thẻ này đã chuyển sang thẻ mới, không khôi phục được.");
        store.setCardStatus(cardId, st, reason.trim(), by.username, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        audit(by, st == ShopStore.CardStatus.ACTIVE ? "Khôi phục thẻ" : st.label, cardId, reason.trim());
    }

    /**
     * Cấp lại thẻ mất: chuyển số dư và điểm (theo database) của thẻ cũ sang thẻ mới đang cắm. Chỉ quản trị, mỗi thẻ cũ một lần.
     * Phiên hát đang mở của thẻ cũ cũng chuyển sang thẻ mới.
     */
    public Wallet transfer(Session by, CardService newCard, String oldId) throws IOException, ApduException {
        by.require(Session.Perm.CARD_ADMIN);
        String id = ready(newCard);
        if (oldId.equals(id)) throw new IllegalArgumentException("Thẻ cũ và thẻ mới phải khác nhau.");
        ShopStore.CardStatus st = status(oldId);
        if (st == null) throw new IllegalStateException("Không có thẻ " + oldId + ".");
        if (st == ShopStore.CardStatus.ACTIVE) throw new IllegalStateException("Hãy báo mất thẻ " + oldId + " trước khi chuyển số dư.");
        if (store.openSessionOf(oldId) != null && store.openSessionOf(id) != null) throw new IllegalStateException("Cả hai thẻ đang có phiên hát mở. Thanh toán phiên của thẻ mới trước.");
        long[] last = store.lastBalance(oldId);
        Wallet w = newCard.wallet();
        if (w.balance + last[0] > Wallet.MAX_BALANCE) throw new IllegalStateException("Số dư sau khi chuyển vượt " + Wallet.vnd(Wallet.MAX_BALANCE) + ".");
        ShopStore.Txn t = txn(id, w, Wallet.TRANSFER, last[0], by); t.refCard = oldId;
        byte[] key = by.topupKey(id);
        Wallet after = run(t, () -> newCard.topup(key, Wallet.TRANSFER, t.counter, last[0], (int) last[1], t.at));
        audit(by, "Chuyển số dư", id, "từ thẻ " + oldId + ": " + Wallet.vnd(last[0]) + ", " + last[1] + " điểm");
        return after;
    }

    // ---------- Phòng, bài hát, báo cáo ----------
    public void saveRoom(Session by, Integer id, String name, boolean vip, int rate, boolean active) throws IOException {
        by.require(Session.Perm.MANAGE_ROOMS);
        name = name.trim();
        if (name.isEmpty() || name.length() > 50) throw new IllegalArgumentException("Tên phòng từ 1 đến 50 ký tự.");
        if (rate < 1000 || rate > 10_000_000) throw new IllegalArgumentException("Giá một giờ từ 1.000đ đến 10.000.000đ.");
        if (id != null && !active) for (ShopStore.SingSession s : store.openSessions()) if (s.roomId == id) throw new IllegalStateException("Phòng đang có khách, chưa ngưng được.");
        store.saveRoom(id, name, vip, rate, active);
        audit(by, id == null ? "Thêm phòng" : "Sửa phòng", null, name + ", " + Wallet.vnd(rate) + "/giờ" + (vip ? ", VIP" : "") + (active ? "" : ", ngưng"));
    }

    public void addSong(Session by, String title, String artist) throws IOException {
        by.require(Session.Perm.MANAGE_ROOMS);
        if (title.trim().isEmpty() || artist.trim().isEmpty() || title.length() > 100 || artist.length() > 100) throw new IllegalArgumentException("Nhập tên bài và tác giả/ca sĩ (tối đa 100 ký tự).");
        store.addSong(title.trim(), artist.trim());
    }

    public List<Object[]> revenue(Session by, String group, LocalDate from, LocalDate to) throws IOException {
        by.require(Session.Perm.REPORTS);
        if (to.isBefore(from)) throw new IllegalArgumentException("Ngày kết thúc phải sau ngày bắt đầu.");
        return store.revenue(group, from, to);
    }

    /** {doanh thu, tiền nạp}: tiền nạp là tiền khách trả trước nên không tính vào doanh thu. */
    public long[] totals(Session by, LocalDate from, LocalDate to) throws IOException {
        by.require(Session.Perm.REPORTS);
        return new long[] {store.total(Wallet.PAY, from, to), store.total(Wallet.TOPUP, from, to)};
    }

    public List<Object[]> auditLog(Session by) throws IOException { by.require(Session.Perm.REPORTS); return store.auditLog(); }

    /** Nhật ký chỉ để tra cứu: lỗi ghi nhật ký không được làm hỏng thao tác đã xong trên thẻ. */
    public void audit(Session by, String action, String cardId, String detail) {
        try { store.audit(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS), by.username, action, cardId, detail); }
        catch (IOException e) { System.err.println("Không ghi được nhật ký thao tác: " + e.getMessage()); }
    }

    /** CSV UTF-8 có BOM để Excel mở đúng tiếng Việt; ô bắt đầu bằng = + - @ được thêm dấu ' để Excel không chạy thành công thức. */
    public static String csv(String[] header, List<Object[]> rows) {
        StringBuilder b = new StringBuilder("\ufeff").append(String.join(",", header)).append("\r\n");
        for (Object[] r : rows) {
            for (int i = 0; i < r.length; i++) {
                String v = String.valueOf(r[i]);
                if (r[i] instanceof String && v.matches("[=+\\-@].*")) v = "'" + v;
                b.append(i > 0 ? "," : "").append('"').append(v.replace("\"", "\"\"")).append('"');
            }
            b.append("\r\n");
        }
        return b.toString();
    }
}
