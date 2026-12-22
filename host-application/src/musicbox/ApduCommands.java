package musicbox;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Nơi DUY NHẤT tạo APDU gửi xuống thẻ (xem bảng lệnh ở docs/apdu-spec.md). */
public final class ApduCommands {
    public static final byte[] APPLET_AID = {0x12, 0x34, 0x56, 0x78, (byte) 0x90, 0x00};
    static final int CLA = 0x80;
    static final int INS_INIT_CARD = 0x10, INS_GET_INFO = 0x11, INS_UPDATE_INFO = 0x12,
            INS_VERIFY_PIN = 0x20, INS_CHANGE_PIN = 0x21, INS_GET_PIN_TRIES = 0x22, INS_UNBLOCK_PIN = 0x23,
            INS_GET_CARD_ID = 0x13, INS_GET_ENCRYPTED_DATA = 0x14, INS_GENERATE_RSA_KEY = 0x70, INS_GET_PUBLIC_KEY = 0x71, INS_SIGN_CHALLENGE = 0x72;
    public static final int PIN_LEN = 6, PUK_LEN = 8;
    /** PIN mặc định của thẻ mới phát hành; phải trùng DEFAULT_PIN trong applet. */
    public static final String DEFAULT_PIN = "123456";

    public static byte[] select() {
        return build(0x00, 0xA4, 0x04, APPLET_AID, -1); // ISO 7816-4 SELECT theo AID
    }
    /** Phát hành: hồ sơ (77) + PUK quản trị (8 chữ số); applet tự đặt PIN mặc định và bắt khách đổi. */
    public static byte[] initCard(Profile p, String puk) {
        if (!puk.matches("[0-9]{" + PUK_LEN + "}")) throw new IllegalArgumentException("PUK phải gồm đúng " + PUK_LEN + " chữ số.");
        byte[] prof = p.toBytes(), d = new byte[prof.length + PUK_LEN];
        System.arraycopy(prof, 0, d, 0, prof.length);
        System.arraycopy(puk.getBytes(StandardCharsets.US_ASCII), 0, d, prof.length, PUK_LEN);
        return build(CLA, INS_INIT_CARD, 0, d, -1);
    }
    public static byte[] getInfo() { return build(CLA, INS_GET_INFO, 0, null, 0); }
    public static byte[] updateInfo(String name, String phone) {
        return build(CLA, INS_UPDATE_INFO, 0, Profile.updateBytes(name, phone), -1);
    }
    public static byte[] verifyPin(String pin) { return build(CLA, INS_VERIFY_PIN, 0, pinBytes(pin), -1); }
    public static byte[] changePin(String oldPin, String newPin) {
        byte[] d = new byte[2 * PIN_LEN];
        System.arraycopy(pinBytes(oldPin), 0, d, 0, PIN_LEN);
        System.arraycopy(pinBytes(newPin), 0, d, PIN_LEN, PIN_LEN);
        return build(CLA, INS_CHANGE_PIN, 0, d, -1);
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
