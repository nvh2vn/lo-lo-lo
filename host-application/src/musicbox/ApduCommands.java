package musicbox;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Nơi DUY NHẤT tạo APDU gửi xuống thẻ (xem bảng lệnh ở docs/apdu-spec.md). */
public final class ApduCommands {
    public static final byte[] APPLET_AID = {0x12, 0x34, 0x56, 0x78, (byte) 0x90, 0x00};
    static final int CLA = 0x80;
    static final int INS_INIT_CARD = 0x10, INS_GET_INFO = 0x11, INS_UPDATE_INFO = 0x12,
            INS_VERIFY_PIN = 0x20, INS_CHANGE_PIN = 0x21, INS_GET_PIN_TRIES = 0x22, INS_UNBLOCK_PIN = 0x23,
            INS_GET_CARD_ID = 0x13, INS_GET_ENCRYPTED_DATA = 0x14, INS_GENERATE_RSA_KEY = 0x70, INS_GET_PUBLIC_KEY = 0x71, INS_SIGN_CHALLENGE = 0x72, INS_OPEN_CHANNEL = 0x73,
            INS_TOPUP = 0x30, INS_PAY = 0x31, INS_GET_WALLET = 0x32, INS_GET_HISTORY = 0x33, INS_GET_RECEIPT = 0x34,
            INS_GET_FAVORITES = 0x40, INS_SET_FAVORITES = 0x41;
    public static final int PIN_LEN = 6, PUK_LEN = 8;
    /** PIN mặc định của thẻ mới phát hành; phải trùng DEFAULT_PIN trong applet. */
    public static final String DEFAULT_PIN = "123456";

    public static byte[] select() {
        return build(0x00, 0xA4, 0x04, APPLET_AID, -1); // ISO 7816-4 SELECT theo AID
    }
    /** Phát hành: mã thẻ (15) + hồ sơ (69) + PUK (8 chữ số) + khóa nạp tiền (16); applet tự đặt PIN mặc định và bắt khách đổi. */
    public static byte[] initCard(Profile p, String puk, byte[] topupKey) {
        if (!puk.matches("[0-9]{" + PUK_LEN + "}")) throw new IllegalArgumentException("PUK phải gồm đúng " + PUK_LEN + " chữ số.");
        return build(CLA, INS_INIT_CARD, 0, join(p.memberId.getBytes(StandardCharsets.US_ASCII), p.toBytes(),
                puk.getBytes(StandardCharsets.US_ASCII), topupKey), -1);
    }
    public static byte[] getInfo() { return build(CLA, INS_GET_INFO, 0, null, 0); }
    public static byte[] updateInfo(String name, String phone) {
        return build(CLA, INS_UPDATE_INFO, 0, Profile.updateBytes(name, phone), -1);
    }
    public static byte[] verifyPin(String pin) { return build(CLA, INS_VERIFY_PIN, 0, pinBytes(pin), -1); }
    public static byte[] changePin(String oldPin, String newPin) {
        return build(CLA, INS_CHANGE_PIN, 0, join(pinBytes(oldPin), pinBytes(newPin)), -1);
    }
    public static byte[] unblockPin(String puk) {
        if (!puk.matches("[0-9]{" + PUK_LEN + "}")) throw new IllegalArgumentException("PUK phải gồm đúng " + PUK_LEN + " chữ số.");
        return build(CLA, INS_UNBLOCK_PIN, 0, puk.getBytes(StandardCharsets.US_ASCII), -1);
    }
    public static byte[] getPinTries() { return build(CLA, INS_GET_PIN_TRIES, 0, null, 0); }

    public static byte[] getCardId() { return build(CLA, INS_GET_CARD_ID, 0, null, 0); }
    public static byte[] getEncryptedData() { return build(CLA, INS_GET_ENCRYPTED_DATA, 0, null, 0); }
    public static byte[] generateRsaKey() { return build(CLA, INS_GENERATE_RSA_KEY, 0, null, -1); }
    /** exponent=false: đọc modulus (P1=0); true: đọc exponent (P1=1). */
    public static byte[] getPublicKey(boolean exponent) { return build(CLA, INS_GET_PUBLIC_KEY, exponent ? 1 : 0, null, 0); }
    public static byte[] signChallenge(byte[] nonce) { return build(CLA, INS_SIGN_CHALLENGE, 0, nonce, 0); }

    /** Gửi bí mật phiên (đã mã hóa RSA, 256 byte) làm hai nửa vì một APDU ngắn chỉ chứa tối đa 255 byte. */
    public static byte[] openChannel(byte[] rsa, int half) {
        return build(CLA, INS_OPEN_CHANNEL, half, java.util.Arrays.copyOfRange(rsa, half * 128, half * 128 + 128), half == 0 ? -1 : 0);
    }

    // ----- Ví -----
    public static byte[] getWallet() { return build(CLA, INS_GET_WALLET, 0, null, 0); }
    public static byte[] getHistory() { return build(CLA, INS_GET_HISTORY, 0, null, 0); }
    public static byte[] getReceipt() { return build(CLA, INS_GET_RECEIPT, 0, null, 0); }
    /** body = Wallet.topupBody(...), mac = 16 byte đầu của HMAC với khóa nạp của thẻ. */
    public static byte[] topup(byte[] body, byte[] mac) { return build(CLA, INS_TOPUP, 0, join(body, mac), 0); }
    public static byte[] pay(int counter, long amount, java.time.LocalDateTime at) {
        return build(CLA, INS_PAY, 0, join(Wallet.number(counter, 2), Wallet.number(amount, 4), Wallet.time(at)), 0);
    }

    // ----- Bài hát yêu thích -----
    public static byte[] getFavorites() { return build(CLA, INS_GET_FAVORITES, 0, null, 0); }
    public static byte[] setFavorites(byte[] block) { return build(CLA, INS_SET_FAVORITES, 0, block, -1); }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    static byte[] pinBytes(String pin) {
        if (!pin.matches("[0-9]{6}")) throw new IllegalArgumentException("PIN phải gồm đúng 6 chữ số.");
        return pin.getBytes(StandardCharsets.US_ASCII);
    }

    /** CLA INS P1 P2 [Lc Data] [Le]; le < 0 nghĩa là không có Le. */
    private static byte[] build(int cla, int ins, int p1, byte[] data, int le) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(cla); o.write(ins); o.write(p1); o.write(0);
        if (data != null) { o.write(data.length); o.write(data, 0, data.length); }
        if (le >= 0) o.write(le);
        return o.toByteArray();
    }

    /** Ý nghĩa tiếng Việt của status word. */
    public static String describe(int sw) {
        if ((sw & 0xFFF0) == 0x63C0) return "PIN sai, còn " + (sw & 0x0F) + " lần thử";
        if ((sw & 0xFFF0) == 0x63D0) return "PUK sai, còn " + (sw & 0x0F) + " lần thử";
        switch (sw) {
            case 0x9000: return "Thành công";
            case 0x6983: return "PIN đã bị khóa";
            case 0x6984: return "PUK đã bị khóa: thẻ không mở khóa được nữa";
            case 0x6982: return "Chưa xác thực PIN";
            case 0x6986: return "Phải đổi PIN mặc định trước khi dùng thẻ";
            case 0x6987: return "Chưa mở kênh mã hóa với thẻ";
            case 0x6988: return "Dữ liệu trên kênh mã hóa bị sai hoặc bị sửa, thẻ đã đóng kênh";
            case 0x6A83: return "Thẻ chưa có giao dịch nào";
            case 0x6A84: return "Số tiền ngoài giới hạn (1.000đ – 5.000.000đ mỗi lần, số dư tối đa 10.000.000đ)";
            case 0x6A90: return "Số dư trên thẻ không đủ";
            case 0x6A91: return "Mã xác thực nạp tiền sai: thẻ từ chối nạp";
            case 0x6A92: return "Sai số thứ tự giao dịch (lệnh cũ bị gửi lại)";
            case 0x6985: return "Điều kiện chưa thỏa (thẻ chưa phát hành, hoặc đã phát hành rồi)";
            case 0x6700: return "Sai độ dài dữ liệu";
            case 0x6A80: return "Dữ liệu không hợp lệ (mã thẻ/SĐT sai quy tắc, hoặc PIN mới quá yếu)";
            case 0x6A82: return "Không tìm thấy applet";
            case 0x6A86: return "Sai tham số P1/P2";
            case 0x6D00: return "Lệnh (INS) không được hỗ trợ";
            case 0x6E00: return "CLA không được hỗ trợ";
            default: return "Lỗi không rõ";
        }
    }
}
