package smart_card;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.*;

/**
 * Applet thẻ thành viên Music Box.
 *
 * BA LOẠI KHÓA:
 *  1. Cặp khóa RSA-2048 sinh trên thẻ: ký thử thách (chứng minh thẻ thật) và mở bí mật phiên do host gửi
 *     (từ đó dữ liệu trao đổi thẻ - host được mã hóa AES + MAC).
 *  2. Khóa dữ liệu DEK (AES-128 ngẫu nhiên): mã hóa hồ sơ, ví, lịch sử trong EEPROM.
 *  3. Khóa bọc KEK sinh từ PIN (hàm dẫn xuất SHA-256 lặp nhiều vòng, có salt): mã hóa DEK. KEK không được lưu.
 *     DEK còn một bản bọc bằng khóa sinh từ PUK quản trị, để quên PIN không mất dữ liệu.
 *
 * Kiến thức môn học: vòng đời applet, EEPROM/RAM transient, giao dịch nguyên tử, không có kiểu int, APDU.
 *
 * LỆNH THƯỜNG (CLA = 80):
 *   13 GET_CARD_ID, 14 GET_ENCRYPTED_DATA (demo), 22 GET_PIN_TRIES,
 *   70 GENERATE_RSA_KEY, 71 GET_PUBLIC_KEY, 72 SIGN_CHALLENGE, 73 OPEN_CHANNEL
 * LỆNH QUA KÊNH MÃ HÓA (CLA = 84; dữ liệu = AES-CBC || MAC 16 byte):
 *   10 INIT_CARD, 11 GET_INFO, 12 UPDATE_INFO, 20 VERIFY_PIN, 21 CHANGE_PIN, 23 UNBLOCK_PIN,
 *   30 TOPUP, 31 PAY, 32 GET_WALLET, 33 GET_HISTORY, 34 GET_RECEIPT, 40 GET_FAVORITES, 41 SET_FAVORITES
 * Chi tiết: docs/apdu-spec.md
 */
public class smart_card extends Applet {

    // ----- Mã lệnh -----
    private static final byte CLA_APP = (byte) 0x80;
    private static final byte CLA_SECURE = (byte) 0x84;
    private static final byte INS_INIT_CARD = (byte) 0x10;
    private static final byte INS_GET_INFO = (byte) 0x11;
    private static final byte INS_UPDATE_INFO = (byte) 0x12;
    private static final byte INS_GET_CARD_ID = (byte) 0x13;
    private static final byte INS_GET_ENCRYPTED_DATA = (byte) 0x14; // không dùng 6x/9x: bị cấm làm INS trên T=0
    private static final byte INS_VERIFY_PIN = (byte) 0x20;
    private static final byte INS_CHANGE_PIN = (byte) 0x21;
    private static final byte INS_GET_PIN_TRIES = (byte) 0x22;
    private static final byte INS_UNBLOCK_PIN = (byte) 0x23;
    private static final byte INS_TOPUP = (byte) 0x30;
    private static final byte INS_PAY = (byte) 0x31;
    private static final byte INS_GET_WALLET = (byte) 0x32;
    private static final byte INS_GET_HISTORY = (byte) 0x33;
    private static final byte INS_GET_RECEIPT = (byte) 0x34;
    private static final byte INS_GET_FAVORITES = (byte) 0x40;
    private static final byte INS_SET_FAVORITES = (byte) 0x41;
    private static final byte INS_GENERATE_RSA_KEY = (byte) 0x70;
    private static final byte INS_GET_PUBLIC_KEY = (byte) 0x71;
    private static final byte INS_SIGN_CHALLENGE = (byte) 0x72;
    private static final byte INS_OPEN_CHANNEL = (byte) 0x73;

    /** true: bản demo có lệnh GET_ENCRYPTED_DATA. Đặt false thì lệnh trả 6D00. */
    private static final boolean DEBUG_BUILD = true;

    // ----- Status word tự định nghĩa (ngoài ISO7816) -----
    private static final short SW_PIN_BLOCKED = (short) 0x6983;
    private static final short SW_PIN_WRONG_BASE = (short) 0x63C0; // 63Cx, x = số lần thử còn lại
    private static final short SW_PUK_WRONG_BASE = (short) 0x63D0; // 63Dx, x = số lần thử PUK còn lại
    private static final short SW_PUK_BLOCKED = (short) 0x6984;    // PUK hết lượt: thẻ không mở khóa được nữa
    private static final short SW_PIN_CHANGE_REQUIRED = (short) 0x6986; // PIN vẫn là PIN mặc định: phải CHANGE_PIN trước
    private static final short SW_CHANNEL_REQUIRED = (short) 0x6987;    // chưa mở kênh mã hóa
    private static final short SW_CHANNEL_MAC = (short) 0x6988;         // MAC của kênh sai (kênh bị đóng)
    private static final short SW_LIMIT = (short) 0x6A84;               // vượt giới hạn tiền
    private static final short SW_NOT_ENOUGH = (short) 0x6A90;          // không đủ số dư
    private static final short SW_TOPUP_MAC = (short) 0x6A91;           // mã xác thực nạp tiền sai
    private static final short SW_TXN_COUNTER = (short) 0x6A92;         // sai số thứ tự giao dịch (lệnh cũ gửi lại)

    // ----- Độ dài mật mã -----
    private static final short BLOCK = 16;
    private static final short HASH_LEN = 32;
    private static final short HMAC_BLOCK = 64;
    private static final short MAC_LEN = 16;
    private static final short RSA_BYTES = 256;     // RSA-2048
    private static final short RSA_HALF = 128;      // Lc tối đa 255 nên gói 256 byte phải gửi làm hai nửa
    private static final short SECRET_LEN = 32;
    private static final short NONCE_LEN = 32;
    /** Số vòng lặp SHA-256 khi dẫn xuất khóa từ PIN/PUK. */
    private static final short KDF_ROUNDS = 500;

    // Nhãn tách mục đích, để giá trị tính cho việc này không dùng được cho việc khác
    private static final byte[] TAG_AUTH = { 'M', 'B', 'O', 'X', 'A', 'U', 'T', 'H' };
    private static final byte[] TAG_RECEIPT = { 'M', 'B', 'O', 'X', 'R', 'C', 'P', 'T' };
    private static final byte[] TAG_TOPUP = { 'M', 'B', 'O', 'X', 'T', 'O', 'P', 'U' };
    private static final byte[] TAG_ENC = { 'M', 'B', 'O', 'X', 'S', 'E', 'N', 'C' };
    private static final byte[] TAG_MAC = { 'M', 'B', 'O', 'X', 'S', 'M', 'A', 'C' };
    private static final short TAG_LEN = 8;
    /** DigestInfo của SHA-256 trong chuẩn PKCS#1 v1.5 (RFC 8017), để host kiểm bằng SHA256withRSA chuẩn. */
    private static final byte[] SHA256_PREFIX = { 0x30, 0x31, 0x30, 0x0d, 0x06, 0x09, 0x60, (byte) 0x86, 0x48, 0x01,
            0x65, 0x03, 0x04, 0x02, 0x01, 0x05, 0x00, 0x04, 0x20 };

    // ----- PIN / PUK -----
    private static final byte PIN_LEN = 6;
    private static final byte PIN_MAX_TRIES = 3;
    /** PUK quản trị: 8 chữ số, 5 lần thử. Chỉ quản trị đọc được PUK trong CSDL (đã niêm phong). */
    private static final byte PUK_LEN = 8;
    private static final byte PUK_MAX_TRIES = 5;
    /** PIN mặc định đặt sẵn lúc phát hành ("123456"). Khách phải đổi trước khi dùng thẻ. */
    private static final byte[] DEFAULT_PIN = { '1', '2', '3', '4', '5', '6' };

    // ----- Mã thẻ: đơn vị (2 chữ hoa + 2 số) + ngày cấp YYMMDD + thứ tự (4 số) + số kiểm tra Luhn -----
    private static final short ID_LEN = 15;
    private static final short ID_DIGITS_OFF = 4;   // từ đây trở đi là 11 chữ số

    // ----- Hồ sơ (69 byte rõ, đệm 00 thành 80 byte để mã hóa) -----
    private static final short MAX_NAME_LEN = 48;   // tên UTF-8, tối đa 48 byte
    private static final short NAME_LEN_OFF = 0;
    private static final short PHONE_LEN_OFF = 49;
    private static final short DATE_OFF = 65;       // ngày đăng ký: năm (2 byte) + tháng + ngày
    private static final short PROFILE_LEN = 69;
    private static final short PROFILE_ENC = 80;
    private static final short UPDATE_LEN = DATE_OFF; // UPDATE_INFO gửi đoạn [0 .. DATE_OFF): tên + SĐT
    private static final short TOPUP_KEY_LEN = 16;

    // ----- Ví: 1 khối AES = số dư(4) | số thứ tự giao dịch(2) | điểm(2) | vị trí ghi nhật ký(1) | 0 -----
    private static final short W_BALANCE = 0;
    private static final short W_COUNTER = 4;
    private static final short W_POINTS = 6;
    private static final short W_HEAD = 8;
    private static final short WALLET_VIEW = 8;     // phần trả cho host: số dư + số thứ tự + điểm
    private static final short AMOUNT_LEN = 4;
    private static final short TIME_LEN = 5;        // YY MM DD hh mm (host gửi, thẻ không có đồng hồ)
    // Bản ghi nhật ký: số thứ tự(2) | loại(1) | số tiền(4) | số dư sau(4) | thời gian(5) = 16 byte
    private static final short LOG_SIZE = 10;
    private static final short TOPUP_BODY = 14;     // loại(1) | số thứ tự(2) | số tiền(4) | thời gian(5) | điểm(2)
    private static final byte TYPE_TOPUP = 1;
    private static final byte TYPE_PAY = 2;
    private static final byte TYPE_TRANSFER = 3;    // chuyển số dư từ thẻ bị mất
    // Số tiền 4 byte không dấu, big-endian (Java Card không có int nên tính trên từng byte)
    private static final byte[] MIN_TXN = { 0x00, 0x00, 0x03, (byte) 0xE8 };                // 1.000
    private static final byte[] MAX_TXN = { 0x00, 0x4C, 0x4B, 0x40 };                       // 5.000.000
    private static final byte[] MAX_BALANCE = { 0x00, (byte) 0x98, (byte) 0x96, (byte) 0x80 }; // 10.000.000
    private static final byte[] POINT_UNIT = { 0x00, 0x00, 0x27, 0x10 };                    // 10.000đ = 1 điểm
    private static final short MAX_SHORT = (short) 0x7FFF;

    // ----- Bài hát yêu thích: 1 khối AES = số bài(1) | 5 mã bài x 2 byte -----
    private static final short FAV_MAX = 5;

    // ----- Trạng thái thẻ (vòng đời: BLANK -> ISSUED) -----
    private static final byte STATE_BLANK = 0;
    private static final byte STATE_ISSUED = 1;

    // ===== EEPROM (persistent) =====
    private final OwnerPIN pin;         // OwnerPIN: đếm lần sai và tự khóa do JCRE quản lý
    private final OwnerPIN adminPin;    // PUK quản trị
    private final byte[] cardId;        // mã thẻ để rõ: xác thực RSA cần đọc trước khi nhập PIN
    private final byte[] saltPin;
    private final byte[] wrapPin;       // AES(KEK từ PIN, DEK)
    private final byte[] saltPuk;
    private final byte[] wrapPuk;       // AES(KEK từ PUK, DEK)
    private final byte[] encProfile;    // IV(16) || AES(DEK, hồ sơ)
    private final byte[] encWallet;     // IV(16) || AES(DEK, ví)
    private final byte[] encLog;        // LOG_SIZE x (IV(16) || AES(DEK, bản ghi))
    private final byte[] encFav;        // IV(16) || AES(DEK, bài yêu thích)
    private final byte[] encTopupKey;   // IV(16) || AES(DEK, khóa nạp tiền)
    private byte state;
    private boolean mustChangePin;      // true từ lúc phát hành tới khi CHANGE_PIN thành công
    private boolean rsaReady;
    private final KeyPair rsaPair;

    // ===== RAM (transient, tự xóa khi bỏ chọn applet hoặc rút thẻ) =====
    private final AESKey dek;           // khóa dữ liệu đã mở (chỉ có sau khi nhập đúng PIN)
    private final AESKey kek;           // khóa bọc, dùng xong xóa ngay
    private final AESKey sessionEnc;    // khóa mã hóa của kênh
    private final byte[] sessionMac;    // khóa MAC của kênh (32 byte)
    private final byte[] raw;           // DEK dạng byte trong lúc bọc/mở, dùng xong xóa ngay
    private final byte[] work;          // bản rõ / khối RSA
    private final byte[] out;           // bản mã chờ ghi EEPROM, dữ liệu gửi ra
    private final byte[] hash;          // kết quả băm
    private final byte[] pad;           // khối đệm HMAC / IV
    private final byte[] flags;         // [F_CHANNEL] kênh đã mở, [F_HALF] đã nhận nửa đầu gói RSA
    private final short[] nums;         // [N_COUNT] số đếm lệnh trong kênh, [N_LEN] độ dài dữ liệu lệnh đã giải mã
    private static final short F_CHANNEL = 0;
    private static final short F_HALF = 1;
    private static final short N_COUNT = 0;
    private static final short N_LEN = 1;

    private final Cipher aes;
    private final Cipher rsaRaw;        // ký (tự dựng khối PKCS#1)
    private final Cipher rsaPkcs;       // mở bí mật phiên
    private final MessageDigest sha;
    private final RandomData random;

    public static void install(byte[] bArray, short bOffset, byte bLength) {
        new smart_card().register(bArray, (short) (bOffset + 1), bArray[bOffset]);
    }

    /** Cấp phát toàn bộ bộ nhớ ở đây; không new trong process() vì EEPROM không thu hồi được. */
    private smart_card() {
        pin = new OwnerPIN(PIN_MAX_TRIES, PIN_LEN);
        adminPin = new OwnerPIN(PUK_MAX_TRIES, PUK_LEN);
        cardId = new byte[ID_LEN];
        saltPin = new byte[BLOCK];
        wrapPin = new byte[BLOCK];
        saltPuk = new byte[BLOCK];
        wrapPuk = new byte[BLOCK];
        encProfile = new byte[(short) (BLOCK + PROFILE_ENC)];
        encWallet = new byte[(short) (2 * BLOCK)];
        encLog = new byte[(short) (LOG_SIZE * 2 * BLOCK)];
        encFav = new byte[(short) (2 * BLOCK)];
        encTopupKey = new byte[(short) (2 * BLOCK)];
        state = STATE_BLANK;
        rsaPair = new KeyPair(KeyPair.ALG_RSA, KeyBuilder.LENGTH_RSA_2048); // chưa sinh khóa, chỉ cấp phát

        dek = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT, KeyBuilder.LENGTH_AES_128, false);
        kek = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT, KeyBuilder.LENGTH_AES_128, false);
        sessionEnc = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT, KeyBuilder.LENGTH_AES_128, false);
        sessionMac = JCSystem.makeTransientByteArray(HASH_LEN, JCSystem.CLEAR_ON_DESELECT);
        raw = JCSystem.makeTransientByteArray(BLOCK, JCSystem.CLEAR_ON_DESELECT);
        work = JCSystem.makeTransientByteArray(RSA_BYTES, JCSystem.CLEAR_ON_DESELECT);
        out = JCSystem.makeTransientByteArray(RSA_BYTES, JCSystem.CLEAR_ON_DESELECT);
        hash = JCSystem.makeTransientByteArray(HASH_LEN, JCSystem.CLEAR_ON_DESELECT);
        pad = JCSystem.makeTransientByteArray(HMAC_BLOCK, JCSystem.CLEAR_ON_DESELECT);
        flags = JCSystem.makeTransientByteArray((short) 2, JCSystem.CLEAR_ON_DESELECT);
        nums = JCSystem.makeTransientShortArray((short) 2, JCSystem.CLEAR_ON_DESELECT);

        aes = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
        rsaRaw = Cipher.getInstance(Cipher.ALG_RSA_NOPAD, false);
        rsaPkcs = Cipher.getInstance(Cipher.ALG_RSA_PKCS1, false);
        sha = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        random = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
    }

    /** Khi applet bị bỏ chọn: xóa trạng thái đã nhập PIN. Khóa phiên và DEK nằm ở RAM nên JCRE tự xóa. */
    public void deselect() {
        pin.reset();
        adminPin.reset();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) {
            closeChannel();
            return;
        }
        byte[] buf = apdu.getBuffer();
        byte cla = buf[ISO7816.OFFSET_CLA];
        byte ins = buf[ISO7816.OFFSET_INS];
        if (cla != CLA_APP && cla != CLA_SECURE) {
            ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        }
        // chỉ GET_PUBLIC_KEY (0 = modulus, 1 = exponent) và OPEN_CHANNEL (nửa 0, nửa 1) dùng P1
        byte maxP1 = (byte) (ins == INS_GET_PUBLIC_KEY || ins == INS_OPEN_CHANNEL ? 1 : 0);
        if (buf[ISO7816.OFFSET_P1] < 0 || buf[ISO7816.OFFSET_P1] > maxP1 || buf[ISO7816.OFFSET_P2] != 0) {
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
        if (ins != INS_OPEN_CHANNEL) {
            flags[F_HALF] = 0;
        }
        if (cla == CLA_SECURE) {
            unwrapCommand(apdu);
            processSecure(apdu, ins);
        } else {
            processPlain(apdu, ins);
        }
    }

    /** Lệnh không chứa bí mật: chạy được khi chưa có kênh mã hóa. */
    private void processPlain(APDU apdu, byte ins) {
        switch (ins) {
        case INS_GET_CARD_ID:
            getCardId(apdu);
            break;
        case INS_GET_ENCRYPTED_DATA:
            getEncryptedData(apdu);
            break;
        case INS_GET_PIN_TRIES:
            getPinTries(apdu);
            break;
        case INS_GENERATE_RSA_KEY:
            generateRsaKey();
            break;
        case INS_GET_PUBLIC_KEY:
            getPublicKey(apdu);
            break;
        case INS_SIGN_CHALLENGE:
            signChallenge(apdu);
            break;
        case INS_OPEN_CHANNEL:
            openChannel(apdu);
            break;
        case INS_INIT_CARD:
        case INS_GET_INFO:
        case INS_UPDATE_INFO:
        case INS_VERIFY_PIN:
        case INS_CHANGE_PIN:
        case INS_UNBLOCK_PIN:
        case INS_TOPUP:
        case INS_PAY:
        case INS_GET_WALLET:
        case INS_GET_HISTORY:
        case INS_GET_RECEIPT:
        case INS_GET_FAVORITES:
        case INS_SET_FAVORITES:
            ISOException.throwIt(SW_CHANNEL_REQUIRED);
            break;
        default:
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    /** Lệnh có dữ liệu nhạy cảm: dữ liệu đã được giải mã vào buffer APDU, độ dài ở nums[N_LEN]. */
    private void processSecure(APDU apdu, byte ins) {
        switch (ins) {
        case INS_INIT_CARD:
            initCard(apdu);
            break;
        case INS_GET_INFO:
            getInfo(apdu);
            break;
        case INS_UPDATE_INFO:
            updateInfo(apdu);
            break;
        case INS_VERIFY_PIN:
            verifyPin(apdu);
            break;
        case INS_CHANGE_PIN:
            changePin(apdu);
            break;
        case INS_UNBLOCK_PIN:
            unblockPin(apdu);
            break;
        case INS_TOPUP:
            topup(apdu);
            break;
        case INS_PAY:
            pay(apdu);
            break;
        case INS_GET_WALLET:
            getWallet(apdu);
            break;
        case INS_GET_HISTORY:
            getHistory(apdu);
            break;
        case INS_GET_RECEIPT:
            getReceipt(apdu);
            break;
        case INS_GET_FAVORITES:
            getFavorites(apdu);
            break;
        case INS_SET_FAVORITES:
            setFavorites(apdu);
            break;
        default:
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    // ================= Phát hành và hồ sơ =================

    /**
     * INIT_CARD (84 10): mã thẻ(15) + hồ sơ(69) + PUK(8) + khóa nạp tiền(16) = 108 byte.
     * Thẻ phải BLANK và đã sinh khóa RSA. PIN = PIN mặc định, bắt buộc đổi.
     * DEK sinh ngẫu nhiên trên thẻ, bọc hai bản: bằng PIN và bằng PUK.
     * Mọi thứ được ghi trong MỘT giao dịch nguyên tử: mất điện giữa chừng thì thẻ vẫn trống.
     */
    private void initCard(APDU apdu) {
        if (state != STATE_BLANK || !rsaReady) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        requireLength((short) (ID_LEN + PROFILE_LEN + PUK_LEN + TOPUP_KEY_LEN));
        byte[] buf = apdu.getBuffer();
        short prof = (short) (ISO7816.OFFSET_CDATA + ID_LEN);
        short puk = (short) (prof + PROFILE_LEN);
        short topupKey = (short) (puk + PUK_LEN);
        checkCardId(buf, ISO7816.OFFSET_CDATA);
        checkTextField(buf[(short) (prof + NAME_LEN_OFF)], MAX_NAME_LEN);
        checkPhone(buf, (short) (prof + PHONE_LEN_OFF));
        checkDate(buf, (short) (prof + DATE_OFF));
        checkDigits(buf, puk, PUK_LEN);

        JCSystem.beginTransaction();
        random.generateData(raw, (short) 0, BLOCK);
        dek.setKey(raw, (short) 0);
        wrapDek(DEFAULT_PIN, (short) 0, PIN_LEN, saltPin, wrapPin);
        wrapDek(buf, puk, PUK_LEN, saltPuk, wrapPuk);
        Util.arrayFillNonAtomic(work, (short) 0, PROFILE_ENC, (byte) 0);
        Util.arrayCopyNonAtomic(buf, prof, work, (short) 0, PROFILE_LEN);
        store(encProfile, (short) 0, PROFILE_ENC);
        Util.arrayCopyNonAtomic(buf, topupKey, work, (short) 0, TOPUP_KEY_LEN);
        store(encTopupKey, (short) 0, BLOCK);
        Util.arrayFillNonAtomic(work, (short) 0, BLOCK, (byte) 0);
        store(encWallet, (short) 0, BLOCK);     // số dư 0, số thứ tự 0, điểm 0
        store(encFav, (short) 0, BLOCK);
        Util.arrayCopy(buf, ISO7816.OFFSET_CDATA, cardId, (short) 0, ID_LEN);
        pin.update(DEFAULT_PIN, (short) 0, PIN_LEN);
        adminPin.update(buf, puk, PUK_LEN);
        mustChangePin = true;
        state = STATE_ISSUED;
        JCSystem.commitTransaction();
        forgetDek();
        clearWork();
    }

    /** GET_INFO (84 11): trả mã thẻ(15) + hồ sơ(69). Cần đã nhập PIN và đã đổi PIN mặc định. */
    private void getInfo(APDU apdu) {
        requireAuthenticated();
        load(encProfile, (short) 0, PROFILE_ENC);
        Util.arrayCopyNonAtomic(work, (short) 0, out, ID_LEN, PROFILE_LEN);
        Util.arrayCopyNonAtomic(cardId, (short) 0, out, (short) 0, ID_LEN);
        clearWork();
        reply(apdu, (short) (ID_LEN + PROFILE_LEN));
    }

    /** UPDATE_INFO (84 12): tên + SĐT (65 byte). Mã thẻ và ngày đăng ký không sửa được. Mỗi lần ghi dùng IV mới. */
    private void updateInfo(APDU apdu) {
        requireAuthenticated();
        requireLength(UPDATE_LEN);
        byte[] buf = apdu.getBuffer();
        checkTextField(buf[ISO7816.OFFSET_CDATA], MAX_NAME_LEN);
        checkPhone(buf, (short) (ISO7816.OFFSET_CDATA + PHONE_LEN_OFF));
        load(encProfile, (short) 0, PROFILE_ENC);
        Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, work, (short) 0, UPDATE_LEN);
        JCSystem.beginTransaction();
        store(encProfile, (short) 0, PROFILE_ENC);
        JCSystem.commitTransaction();
        clearWork();
    }

    // ================= PIN / PUK =================

    /** VERIFY_PIN (84 20): PIN(6). Đúng thì tính KEK từ PIN và mở DEK vào RAM. Sai: 63Cx, hết lượt: 6983. */
    private void verifyPin(APDU apdu) {
        requireIssued();
        requireLength(PIN_LEN);
        byte[] buf = apdu.getBuffer();
        checkPinAttempt(buf, ISO7816.OFFSET_CDATA);
        unwrapDek(buf, ISO7816.OFFSET_CDATA, PIN_LEN, saltPin, wrapPin);
        Util.arrayFillNonAtomic(raw, (short) 0, BLOCK, (byte) 0);
    }

    /**
     * CHANGE_PIN (84 21): PIN cũ(6) + PIN mới(6). Mở DEK bằng PIN cũ, bọc lại bằng PIN mới với salt mới;
     * hồ sơ không phải mã hóa lại. PIN và bản bọc đổi trong cùng một giao dịch. Đổi xong phải nhập lại PIN mới.
     */
    private void changePin(APDU apdu) {
        requireIssued();
        requireLength((short) (2 * PIN_LEN));
        byte[] buf = apdu.getBuffer();
        short oldOff = ISO7816.OFFSET_CDATA;
        short newOff = (short) (oldOff + PIN_LEN);
        checkDigits(buf, newOff, PIN_LEN);
        checkPinAttempt(buf, oldOff);   // PIN cũ sai vẫn bị tính lần thử
        checkNewPin(buf, oldOff, newOff);
        unwrapDek(buf, oldOff, PIN_LEN, saltPin, wrapPin);
        JCSystem.beginTransaction();
        wrapDek(buf, newOff, PIN_LEN, saltPin, wrapPin);
        pin.update(buf, newOff, PIN_LEN); // update() cũng xóa cờ validated và đặt lại bộ đếm
        mustChangePin = false;
        JCSystem.commitTransaction();
        forgetDek();
    }

    /**
     * UNBLOCK_PIN (84 23): PUK(8). Dùng khi khách quên PIN: mở DEK bằng PUK, bọc lại bằng PIN mặc định, bắt đổi PIN.
     * Dữ liệu không mất, và quản trị không bao giờ biết PIN cũ. Sai: 63Dx; hết lượt: 6984.
     */
    private void unblockPin(APDU apdu) {
        requireIssued();
        requireLength(PUK_LEN);
        byte[] buf = apdu.getBuffer();
        checkDigits(buf, ISO7816.OFFSET_CDATA, PUK_LEN);
        if (adminPin.getTriesRemaining() == 0) {
            ISOException.throwIt(SW_PUK_BLOCKED);
        }
        if (!adminPin.check(buf, ISO7816.OFFSET_CDATA, PUK_LEN)) {
            short left = adminPin.getTriesRemaining();
            if (left == 0) {
                ISOException.throwIt(SW_PUK_BLOCKED);
            }
            ISOException.throwIt((short) (SW_PUK_WRONG_BASE + left));
        }
        unwrapDek(buf, ISO7816.OFFSET_CDATA, PUK_LEN, saltPuk, wrapPuk);
        JCSystem.beginTransaction();
        wrapDek(DEFAULT_PIN, (short) 0, PIN_LEN, saltPin, wrapPin);
        pin.resetAndUnblock();
        pin.update(DEFAULT_PIN, (short) 0, PIN_LEN);
        mustChangePin = true;
        JCSystem.commitTransaction();
        adminPin.reset(); // quyền PUK chỉ dùng cho đúng lệnh này
        forgetDek();
    }

    /** GET_PIN_TRIES (80 22): trả [còn lại, tối đa, trạng thái thẻ, 1 nếu phải đổi PIN]. Không cần PIN. */
    private void getPinTries(APDU apdu) {
        out[0] = pin.getTriesRemaining();
        out[1] = PIN_MAX_TRIES;
        out[2] = state;
        out[3] = (byte) (mustChangePin ? 1 : 0);
        sendPlain(apdu, (short) 4);
    }

    // ================= Ví =================

    /** GET_WALLET (84 32): số dư(4) + số thứ tự giao dịch(2) + điểm(2). */
    private void getWallet(APDU apdu) {
        requireAuthenticated();
        load(encWallet, (short) 0, BLOCK);
        replyWallet(apdu);
    }

    /**
     * TOPUP (84 30): loại(1) + số thứ tự(2) + số tiền(4) + thời gian(5) + điểm(2) + mã xác thực(16) = 30 byte.
     * Điểm khác 0 chỉ khi chuyển từ thẻ bị mất (TRANSFER); nạp tiền thường không được điểm.
     * Mã xác thực = HMAC-SHA256(khóa nạp của thẻ, nhãn || mã thẻ || 14 byte đầu), chỉ quầy có khóa mới tính được:
     * người cầm thẻ và biết PIN vẫn không tự nạp tiền được.
     */
    private void topup(APDU apdu) {
        requireAuthenticated();
        requireLength((short) (TOPUP_BODY + MAC_LEN));
        byte[] buf = apdu.getBuffer();
        short d = ISO7816.OFFSET_CDATA;
        short macOff = (short) (d + TOPUP_BODY);
        load(encTopupKey, (short) 0, BLOCK);
        Util.arrayFillNonAtomic(work, BLOCK, (short) (HASH_LEN - BLOCK), (byte) 0);
        hmacStart(work);
        sha.update(TAG_TOPUP, (short) 0, TAG_LEN);
        sha.update(cardId, (short) 0, ID_LEN);
        sha.doFinal(buf, d, TOPUP_BODY, hash, (short) 0);
        hmacFinish(work);
        clearWork();
        if (Util.arrayCompare(hash, (short) 0, buf, macOff, MAC_LEN) != 0) {
            ISOException.throwIt(SW_TOPUP_MAC);
        }
        byte type = buf[d];
        short points = Util.getShort(buf, (short) (d + 12));
        if ((type != TYPE_TOPUP && type != TYPE_TRANSFER) || points < 0 || (type == TYPE_TOPUP && points != 0)) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        short amount = (short) (d + 3);
        load(encWallet, (short) 0, BLOCK);
        checkCounter(buf, (short) (d + 1));
        if (type == TYPE_TOPUP) {
            checkAmount(buf, amount);
        }
        add(work, W_BALANCE, buf, amount);
        if (compare(work, W_BALANCE, MAX_BALANCE, (short) 0) > 0) {
            clearWork();
            ISOException.throwIt(SW_LIMIT);
        }
        points = (short) (points + Util.getShort(work, W_POINTS));
        Util.setShort(work, W_POINTS, points < 0 ? MAX_SHORT : points);
        commitTxn(apdu, type, amount);
    }

    /**
     * PAY (84 31): số thứ tự(2) + số tiền(4) + thời gian(5) = 11 byte. Trừ tiền và cộng điểm (10.000đ = 1 điểm).
     * Số dư, điểm, số thứ tự và nhật ký ghi trong cùng một giao dịch: rút thẻ giữa chừng thì không mất tiền.
     */
    private void pay(APDU apdu) {
        requireAuthenticated();
        requireLength((short) (2 + AMOUNT_LEN + TIME_LEN));
        byte[] buf = apdu.getBuffer();
        short d = ISO7816.OFFSET_CDATA;
        short amount = (short) (d + 2);
        load(encWallet, (short) 0, BLOCK);
        checkCounter(buf, d);
        checkAmount(buf, amount);
        if (compare(work, W_BALANCE, buf, amount) < 0) {
            clearWork();
            ISOException.throwIt(SW_NOT_ENOUGH);
        }
        subtract(work, W_BALANCE, buf, amount);
        // điểm = số tiền chia 10.000, chia bằng cách trừ dần (tối đa 500 lần)
        Util.arrayCopyNonAtomic(buf, amount, hash, (short) 0, AMOUNT_LEN);
        short points = Util.getShort(work, W_POINTS);
        while (compare(hash, (short) 0, POINT_UNIT, (short) 0) >= 0) {
            subtract(hash, (short) 0, POINT_UNIT, (short) 0);
            if (points < MAX_SHORT) {
                points++;
            }
        }
        Util.setShort(work, W_POINTS, points);
        commitTxn(apdu, TYPE_PAY, amount);
    }

    /** Ghi ví mới (đang ở work[0..16)) và một bản ghi nhật ký; số tiền và thời gian nằm liền nhau trong buffer từ amount. */
    private void commitTxn(APDU apdu, byte type, short amount) {
        byte[] buf = apdu.getBuffer();
        short counter = (short) (Util.getShort(work, W_COUNTER) + 1);
        Util.setShort(work, W_COUNTER, counter);
        short head = work[W_HEAD];
        work[W_HEAD] = (byte) (head == (short) (LOG_SIZE - 1) ? 0 : head + 1);
        Util.arrayCopyNonAtomic(work, (short) 0, hash, (short) 0, BLOCK);   // giữ ví để trả lời
        JCSystem.beginTransaction();
        store(encWallet, (short) 0, BLOCK);
        Util.setShort(work, (short) 0, counter);
        work[2] = type;
        Util.arrayCopyNonAtomic(buf, amount, work, (short) 3, AMOUNT_LEN);
        Util.arrayCopyNonAtomic(hash, W_BALANCE, work, (short) 7, AMOUNT_LEN);
        Util.arrayCopyNonAtomic(buf, (short) (amount + AMOUNT_LEN), work, (short) 11, TIME_LEN);
        store(encLog, (short) (head * 2 * BLOCK), BLOCK);
        JCSystem.commitTransaction();
        Util.arrayCopyNonAtomic(hash, (short) 0, work, (short) 0, BLOCK);
        replyWallet(apdu);
    }

    /** GET_HISTORY (84 33): tối đa 10 bản ghi x 16 byte, mới nhất trước. Thẻ chưa có giao dịch thì trả 1 byte 00. */
    private void getHistory(APDU apdu) {
        requireAuthenticated();
        load(encWallet, (short) 0, BLOCK);
        short n = Util.getShort(work, W_COUNTER);
        if (n > LOG_SIZE) {
            n = LOG_SIZE;
        }
        short slot = work[W_HEAD];
        for (short i = 0; i < n; i++) {
            slot = (short) (slot == 0 ? LOG_SIZE - 1 : slot - 1);
            load(encLog, (short) (slot * 2 * BLOCK), BLOCK);
            Util.arrayCopyNonAtomic(work, (short) 0, out, (short) (i * BLOCK), BLOCK);
        }
        clearWork();
        if (n == 0) {
            out[0] = 0;
            reply(apdu, (short) 1);
        } else {
            reply(apdu, (short) (n * BLOCK));
        }
    }

    /**
     * GET_RECEIPT (84 34): thẻ ký RSA lên bản ghi giao dịch gần nhất: SHA-256("MBOXRCPT" || mã thẻ || bản ghi 16 byte).
     * Chữ ký 256 byte không phải bí mật và tự chứng minh tính đúng, nên trả dạng rõ.
     */
    private void getReceipt(APDU apdu) {
        requireAuthenticated();
        load(encWallet, (short) 0, BLOCK);
        if (Util.getShort(work, W_COUNTER) == 0) {
            ISOException.throwIt(ISO7816.SW_RECORD_NOT_FOUND);
        }
        short slot = (short) (work[W_HEAD] == 0 ? LOG_SIZE - 1 : work[W_HEAD] - 1);
        load(encLog, (short) (slot * 2 * BLOCK), BLOCK);
        sha.reset();
        sha.update(TAG_RECEIPT, (short) 0, TAG_LEN);
        sha.update(cardId, (short) 0, ID_LEN);
        sha.doFinal(work, (short) 0, BLOCK, hash, (short) 0);
        signHash();
        sendPlain(apdu, RSA_BYTES);
    }

    /** Số thứ tự gửi lên phải đúng bằng số hiện tại + 1: gửi lại lệnh cũ sẽ bị từ chối, không trừ/nạp hai lần. */
    private void checkCounter(byte[] buf, short off) {
        short now = Util.getShort(work, W_COUNTER);
        if (now == MAX_SHORT) {
            ISOException.throwIt(ISO7816.SW_FILE_FULL);
        }
        if (Util.getShort(buf, off) != (short) (now + 1)) {
            clearWork();
            ISOException.throwIt(SW_TXN_COUNTER);
        }
    }

    private void checkAmount(byte[] buf, short off) {
        if (compare(buf, off, MIN_TXN, (short) 0) < 0 || compare(buf, off, MAX_TXN, (short) 0) > 0) {
            clearWork();
            ISOException.throwIt(SW_LIMIT);
        }
    }

    private void replyWallet(APDU apdu) {
        Util.arrayCopyNonAtomic(work, (short) 0, out, (short) 0, WALLET_VIEW);
        clearWork();
        reply(apdu, WALLET_VIEW);
    }

    // ----- Số 4 byte không dấu -----

    /** So sánh từng byte không dấu: < 0, 0, > 0. */
    private static short compare(byte[] a, short aOff, byte[] b, short bOff) {
        for (short i = 0; i < AMOUNT_LEN; i++) {
            short x = (short) (a[(short) (aOff + i)] & 0xFF);
            short y = (short) (b[(short) (bOff + i)] & 0xFF);
            if (x != y) {
                return (short) (x - y);
            }
        }
        return 0;
    }

    /** a = a + b, có nhớ. Tràn 4 byte thì từ chối. */
    private static void add(byte[] a, short aOff, byte[] b, short bOff) {
        short carry = 0;
        for (short i = (short) (AMOUNT_LEN - 1); i >= 0; i--) {
            short s = (short) ((a[(short) (aOff + i)] & 0xFF) + (b[(short) (bOff + i)] & 0xFF) + carry);
            a[(short) (aOff + i)] = (byte) s;
            carry = (short) (s >> 8);
        }
        if (carry != 0) {
            ISOException.throwIt(SW_LIMIT);
        }
    }

    /** a = a - b, có mượn. Người gọi phải bảo đảm a >= b. */
    private static void subtract(byte[] a, short aOff, byte[] b, short bOff) {
        short borrow = 0;
        for (short i = (short) (AMOUNT_LEN - 1); i >= 0; i--) {
            short s = (short) ((a[(short) (aOff + i)] & 0xFF) - (b[(short) (bOff + i)] & 0xFF) - borrow);
            borrow = (short) (s < 0 ? 1 : 0);
            a[(short) (aOff + i)] = (byte) s;
        }
    }

    // ================= Bài hát yêu thích =================

    /** GET_FAVORITES (84 40): số bài(1) + 5 mã bài x 2 byte. */
    private void getFavorites(APDU apdu) {
        requireAuthenticated();
        load(encFav, (short) 0, BLOCK);
        short n = (short) (1 + 2 * FAV_MAX);
        Util.arrayCopyNonAtomic(work, (short) 0, out, (short) 0, n);
        reply(apdu, n);
    }

    /** SET_FAVORITES (84 41): cùng bố cục với GET_FAVORITES. */
    private void setFavorites(APDU apdu) {
        requireAuthenticated();
        short n = (short) (1 + 2 * FAV_MAX);
        requireLength(n);
        byte[] buf = apdu.getBuffer();
        checkTextField(buf[ISO7816.OFFSET_CDATA], FAV_MAX);
        Util.arrayFillNonAtomic(work, (short) 0, BLOCK, (byte) 0);
        Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, work, (short) 0, n);
        JCSystem.beginTransaction();
        store(encFav, (short) 0, BLOCK);
        JCSystem.commitTransaction();
    }

    // ================= RSA =================

    /** GET_CARD_ID (80 13): 15 byte mã thẻ. Không cần PIN. */
    private void getCardId(APDU apdu) {
        requireIssued();
        Util.arrayCopyNonAtomic(cardId, (short) 0, out, (short) 0, ID_LEN);
        sendPlain(apdu, ID_LEN);
    }

    /**
     * GET_ENCRYPTED_DATA (80 14): IV(16) + bản mã hồ sơ(80). Chỉ bản demo.
     * Cố ý KHÔNG trả salt và bản bọc DEK: có chúng thì dò được 1 triệu PIN ngoài thẻ.
     */
    private void getEncryptedData(APDU apdu) {
        if (!DEBUG_BUILD) {
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
        requireIssued();
        short n = (short) (BLOCK + PROFILE_ENC);
        Util.arrayCopyNonAtomic(encProfile, (short) 0, out, (short) 0, n);
        sendPlain(apdu, n);
    }

    /** GENERATE_RSA_KEY (80 70): sinh cặp khóa RSA-2048 trên thẻ, chỉ khi thẻ còn trống. Khóa riêng không có lệnh xuất. */
    private void generateRsaKey() {
        if (state != STATE_BLANK) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        closeChannel();
        rsaPair.genKeyPair();
        rsaReady = true;
    }

    /** GET_PUBLIC_KEY (80 71 P1): P1=0 modulus (256 byte), P1=1 exponent. Khóa công khai không bí mật. */
    private void getPublicKey(APDU apdu) {
        requireRsa();
        RSAPublicKey pub = (RSAPublicKey) rsaPair.getPublic();
        short n = apdu.getBuffer()[ISO7816.OFFSET_P1] == 0 ? pub.getModulus(out, (short) 0) : pub.getExponent(out, (short) 0);
        sendPlain(apdu, n);
    }

    /** SIGN_CHALLENGE (80 72): nonce(32) -> chữ ký của SHA-256("MBOXAUTH" || nonce). Không cần PIN: kiểm thẻ thật trước khi nhập PIN. */
    private void signChallenge(APDU apdu) {
        requireRsa();
        receivePlain(apdu, NONCE_LEN);
        sha.reset();
        sha.update(TAG_AUTH, (short) 0, TAG_LEN);
        sha.doFinal(apdu.getBuffer(), ISO7816.OFFSET_CDATA, NONCE_LEN, hash, (short) 0);
        signHash();
        sendPlain(apdu, RSA_BYTES);
    }

    /** Ký hash[0..32) theo PKCS#1 v1.5 vào out. API 2.2.2 không có SHA256withRSA nên thẻ tự dựng khối rồi dùng RSA NOPAD. */
    private void signHash() {
        short prefixLen = (short) SHA256_PREFIX.length;
        short fill = (short) (RSA_BYTES - 3 - prefixLen - HASH_LEN);
        work[0] = 0x00;
        work[1] = 0x01;
        Util.arrayFillNonAtomic(work, (short) 2, fill, (byte) 0xFF);
        work[(short) (2 + fill)] = 0x00;
        Util.arrayCopyNonAtomic(SHA256_PREFIX, (short) 0, work, (short) (3 + fill), prefixLen);
        Util.arrayCopyNonAtomic(hash, (short) 0, work, (short) (RSA_BYTES - HASH_LEN), HASH_LEN);
        rsaRaw.init(rsaPair.getPrivate(), Cipher.MODE_ENCRYPT);
        rsaRaw.doFinal(work, (short) 0, RSA_BYTES, out, (short) 0);
        clearWork();
    }

    // ================= Kênh mã hóa thẻ - host =================

    /**
     * OPEN_CHANNEL (80 73 P1): bí mật phiên 32 byte do host sinh, mã hóa RSA (PKCS#1 v1.5) bằng khóa công khai của thẻ.
     * Simulator JCIDE không hỗ trợ OAEP. Gói giải mã sai thì thẻ KHÔNG báo lỗi mà dùng bí mật ngẫu nhiên: kẻ dò không biết
     * gói đúng hay sai định dạng (chống tấn công dò phần đệm), còn kênh mở ra cũng không ai dùng được.
     * P1=0: 128 byte đầu; P1=1: 128 byte sau. Thẻ giải mã bằng khóa riêng, góp thêm 16 byte ngẫu nhiên rồi dẫn xuất:
     *   K_enc = SHA-256("MBOXSENC" || bí mật || ngẫu nhiên)[0..16),  K_mac = SHA-256("MBOXSMAC" || bí mật || ngẫu nhiên)
     * Trả: ngẫu nhiên(16) || HMAC(K_mac, ngẫu nhiên)[0..16), để host biết thẻ thật sự có khóa riêng.
     */
    private void openChannel(APDU apdu) {
        requireRsa();
        receivePlain(apdu, RSA_HALF);
        byte[] buf = apdu.getBuffer();
        if (buf[ISO7816.OFFSET_P1] == 0) {
            closeChannel();
            Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, out, (short) 0, RSA_HALF);
            flags[F_HALF] = 1;
            return;
        }
        if (flags[F_HALF] != 1) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        flags[F_HALF] = 0;
        Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, out, RSA_HALF, RSA_HALF);
        short n = 0;
        try {
            rsaPkcs.init(rsaPair.getPrivate(), Cipher.MODE_DECRYPT);
            n = rsaPkcs.doFinal(out, (short) 0, RSA_BYTES, work, (short) 0);
        } catch (CryptoException e) {
            n = 0;
        }
        if (n != SECRET_LEN) {
            random.generateData(work, (short) 0, SECRET_LEN);
        }
        random.generateData(work, SECRET_LEN, BLOCK);
        short seedLen = (short) (SECRET_LEN + BLOCK);
        sha.reset();
        sha.update(TAG_ENC, (short) 0, TAG_LEN);
        sha.doFinal(work, (short) 0, seedLen, hash, (short) 0);
        sessionEnc.setKey(hash, (short) 0);
        sha.reset();
        sha.update(TAG_MAC, (short) 0, TAG_LEN);
        sha.doFinal(work, (short) 0, seedLen, sessionMac, (short) 0);
        Util.arrayCopyNonAtomic(work, SECRET_LEN, out, (short) 0, BLOCK);
        hmacStart(sessionMac);
        sha.doFinal(out, (short) 0, BLOCK, hash, (short) 0);
        hmacFinish(sessionMac);
        Util.arrayCopyNonAtomic(hash, (short) 0, out, BLOCK, MAC_LEN);
        clearWork();
        nums[N_COUNT] = 0;
        flags[F_CHANNEL] = 1;
        sendPlain(apdu, (short) (BLOCK + MAC_LEN));
    }

    private void closeChannel() {
        flags[F_CHANNEL] = 0;
        Util.arrayFillNonAtomic(sessionMac, (short) 0, HASH_LEN, (byte) 0);
        pin.reset();
        forgetDek();
    }

    /**
     * Mở gói lệnh: dữ liệu = [bản mã AES-CBC] || MAC. MAC tính trên 'C' || số đếm || CLA INS P1 P2 || bản mã.
     * Kiểm MAC TRƯỚC khi giải mã. Sai MAC (bị sửa, gửi lại, sai thứ tự) thì đóng kênh.
     */
    private void unwrapCommand(APDU apdu) {
        if (flags[F_CHANNEL] != 1) {
            ISOException.throwIt(SW_CHANNEL_REQUIRED);
        }
        byte[] buf = apdu.getBuffer();
        short len = (short) (receive(apdu) - MAC_LEN);
        short d = ISO7816.OFFSET_CDATA;
        if (nums[N_COUNT] == MAX_SHORT) {
            closeChannel();
            ISOException.throwIt(SW_CHANNEL_REQUIRED);
        }
        nums[N_COUNT]++;
        if (len < 0 || (short) (len % BLOCK) != 0) {
            closeChannel();
            ISOException.throwIt(SW_CHANNEL_MAC);
        }
        channelMac((byte) 'C', buf, ISO7816.OFFSET_CLA, (short) 4, buf, d, len);
        if (Util.arrayCompare(hash, (short) 0, buf, (short) (d + len), MAC_LEN) != 0) {
            closeChannel();
            ISOException.throwIt(SW_CHANNEL_MAC);
        }
        if (len > 0) {
            channelIv((byte) 'C');
            aes.init(sessionEnc, Cipher.MODE_DECRYPT, pad, (short) 0, BLOCK);
            aes.doFinal(buf, d, len, work, (short) 0);
            // bỏ đệm 80 00 ... 00
            do {
                len--;
            } while (len > 0 && work[len] == 0);
            if (work[len] != (byte) 0x80) {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
            Util.arrayCopyNonAtomic(work, (short) 0, buf, d, len);
            clearWork();
        }
        nums[N_LEN] = len;
    }

    /** Gửi out[0..len) qua kênh: bản mã || MAC (nhãn 'R' để không lấy lệnh giả làm phản hồi). */
    private void reply(APDU apdu, short len) {
        out[len++] = (byte) 0x80;
        while ((short) (len % BLOCK) != 0) {
            out[len++] = 0;
        }
        channelIv((byte) 'R');
        aes.init(sessionEnc, Cipher.MODE_ENCRYPT, pad, (short) 0, BLOCK);
        aes.doFinal(out, (short) 0, len, work, (short) 0);
        Util.arrayCopyNonAtomic(work, (short) 0, out, (short) 0, len);
        channelMac((byte) 'R', apdu.getBuffer(), ISO7816.OFFSET_CLA, (short) 4, out, (short) 0, len);
        Util.arrayCopyNonAtomic(hash, (short) 0, out, len, MAC_LEN);
        clearWork();
        sendPlain(apdu, (short) (len + MAC_LEN));
    }

    /** IV của mỗi gói = AES(K_enc, nhãn || số đếm): không lặp lại vì số đếm luôn tăng. Kết quả ở pad[0..16). */
    private void channelIv(byte direction) {
        Util.arrayFillNonAtomic(pad, (short) 0, BLOCK, (byte) 0);
        pad[0] = direction;
        Util.setShort(pad, (short) 1, nums[N_COUNT]);
        aes.init(sessionEnc, Cipher.MODE_ENCRYPT);
        aes.doFinal(pad, (short) 0, BLOCK, pad, BLOCK);
        Util.arrayCopyNonAtomic(pad, BLOCK, pad, (short) 0, BLOCK);
    }

    private void channelMac(byte direction, byte[] head, short headOff, short headLen, byte[] data, short off, short len) {
        hmacStart(sessionMac);
        hash[0] = direction;
        Util.setShort(hash, (short) 1, nums[N_COUNT]);
        sha.update(hash, (short) 0, (short) 3);
        sha.update(head, headOff, headLen);
        sha.doFinal(data, off, len, hash, (short) 0);
        hmacFinish(sessionMac);
    }

    // ================= HMAC-SHA256 (khóa 32 byte) =================

    private void hmacStart(byte[] key) {
        hmacPad(key, (byte) 0x36);
    }

    /** hash[0..32) đang là kết quả vòng trong; tính vòng ngoài, kết quả cũng ở hash. */
    private void hmacFinish(byte[] key) {
        hmacPad(key, (byte) 0x5C);
        sha.doFinal(hash, (short) 0, HASH_LEN, hash, (short) 0);
    }

    private void hmacPad(byte[] key, byte value) {
        Util.arrayFillNonAtomic(pad, (short) 0, HMAC_BLOCK, value);
        for (short i = 0; i < HASH_LEN; i++) {
            pad[i] ^= key[i];
        }
        sha.reset();
        sha.update(pad, (short) 0, HMAC_BLOCK);
    }

    // ================= Bọc khóa dữ liệu bằng PIN / PUK =================

    /** Hàm dẫn xuất khóa: H = SHA-256(salt || PIN), lặp H = SHA-256(H || salt || PIN); KEK = 16 byte đầu. */
    private void deriveKek(byte[] secret, short off, short len, byte[] salt) {
        sha.reset();
        sha.update(salt, (short) 0, BLOCK);
        sha.doFinal(secret, off, len, hash, (short) 0);
        for (short i = 1; i < KDF_ROUNDS; i++) {
            sha.update(hash, (short) 0, HASH_LEN);
            sha.update(salt, (short) 0, BLOCK);
            sha.doFinal(secret, off, len, hash, (short) 0);
        }
        kek.setKey(hash, (short) 0);
        Util.arrayFillNonAtomic(hash, (short) 0, HASH_LEN, (byte) 0);
    }

    /** Sinh salt mới, bọc DEK (đang ở raw) bằng khóa sinh từ secret rồi ghi EEPROM. Gọi trong giao dịch. */
    private void wrapDek(byte[] secret, short off, short len, byte[] salt, byte[] wrapped) {
        random.generateData(out, (short) 0, BLOCK);
        Util.arrayCopy(out, (short) 0, salt, (short) 0, BLOCK);
        deriveKek(secret, off, len, salt);
        aes.init(kek, Cipher.MODE_ENCRYPT); // DEK đúng một khối ngẫu nhiên nên không cần IV
        aes.doFinal(raw, (short) 0, BLOCK, out, (short) 0);
        Util.arrayCopy(out, (short) 0, wrapped, (short) 0, BLOCK);
        kek.clearKey();
    }

    /** Mở DEK vào raw và dek. */
    private void unwrapDek(byte[] secret, short off, short len, byte[] salt, byte[] wrapped) {
        deriveKek(secret, off, len, salt);
        aes.init(kek, Cipher.MODE_DECRYPT);
        aes.doFinal(wrapped, (short) 0, BLOCK, raw, (short) 0);
        dek.setKey(raw, (short) 0);
        kek.clearKey();
    }

    private void forgetDek() {
        Util.arrayFillNonAtomic(raw, (short) 0, BLOCK, (byte) 0);
        dek.clearKey();
    }

    // ================= Đọc/ghi dữ liệu mã hóa trong EEPROM =================

    /** Mã hóa work[0..len) bằng DEK với IV ngẫu nhiên mới, ghi IV || bản mã vào target. Gọi trong giao dịch. */
    private void store(byte[] target, short off, short len) {
        random.generateData(out, (short) 0, BLOCK);
        aes.init(dek, Cipher.MODE_ENCRYPT, out, (short) 0, BLOCK);
        aes.doFinal(work, (short) 0, len, out, BLOCK);
        Util.arrayCopy(out, (short) 0, target, off, (short) (BLOCK + len));
    }

    /** Giải mã một vùng EEPROM vào work[0..len). Bản rõ chỉ nằm trong RAM. */
    private void load(byte[] source, short off, short len) {
        aes.init(dek, Cipher.MODE_DECRYPT, source, off, BLOCK);
        aes.doFinal(source, (short) (off + BLOCK), len, work, (short) 0);
    }

    private void clearWork() {
        Util.arrayFillNonAtomic(work, (short) 0, RSA_BYTES, (byte) 0);
    }

    // ================= Hàm dùng chung =================

    /** So PIN bằng OwnerPIN.check; sai thì ném 63Cx hoặc 6983 nếu hết lượt, và quên DEK đang mở. */
    private void checkPinAttempt(byte[] buf, short off) {
        if (pin.getTriesRemaining() == 0) {
            ISOException.throwIt(SW_PIN_BLOCKED);
        }
        if (!pin.check(buf, off, PIN_LEN)) {
            forgetDek();
            short left = pin.getTriesRemaining();
            if (left == 0) {
                ISOException.throwIt(SW_PIN_BLOCKED);
            }
            ISOException.throwIt((short) (SW_PIN_WRONG_BASE + left));
        }
    }

    private void requireIssued() {
        if (state != STATE_ISSUED) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    private void requireRsa() {
        if (!rsaReady) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
    }

    private void requireAuthenticated() {
        requireIssued();
        if (!pin.isValidated()) {
            ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        }
        if (mustChangePin) {
            ISOException.throwIt(SW_PIN_CHANGE_REQUIRED);
        }
    }

    /** Độ dài dữ liệu (đã giải mã) của lệnh trong kênh phải đúng bằng expected. */
    private void requireLength(short expected) {
        if (nums[N_LEN] != expected) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
    }

    /** Nhận đủ Lc byte dữ liệu vào buffer APDU (Bài 4: setIncomingAndReceive có thể chỉ trả một phần). */
    private short receive(APDU apdu) {
        byte[] buf = apdu.getBuffer();
        short lc = (short) (buf[ISO7816.OFFSET_LC] & 0x00FF);
        short got = apdu.setIncomingAndReceive();
        while (got < lc) {
            got += apdu.receiveBytes((short) (ISO7816.OFFSET_CDATA + got));
        }
        return lc;
    }

    private void receivePlain(APDU apdu, short expected) {
        if ((short) (apdu.getBuffer()[ISO7816.OFFSET_LC] & 0x00FF) != expected) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        receive(apdu);
    }

    private void sendPlain(APDU apdu, short len) {
        apdu.setOutgoing();
        apdu.setOutgoingLength(len);
        apdu.sendBytesLong(out, (short) 0, len);
    }

    /**
     * PIN mới bị từ chối (6A80) nếu: trùng PIN mặc định, trùng PIN cũ, 6 chữ số giống nhau (000000),
     * hoặc dãy liên tiếp tăng/giảm (123456, 654321).
     */
    private void checkNewPin(byte[] buf, short oldOff, short newOff) {
        if (Util.arrayCompare(buf, newOff, DEFAULT_PIN, (short) 0, PIN_LEN) == 0
                || Util.arrayCompare(buf, newOff, buf, oldOff, PIN_LEN) == 0) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        boolean same = true;
        boolean up = true;
        boolean down = true;
        for (short i = 1; i < PIN_LEN; i++) {
            short diff = (short) (buf[(short) (newOff + i)] - buf[(short) (newOff + i - 1)]);
            same = same && diff == 0;
            up = up && diff == 1;
            down = down && diff == -1;
        }
        if (same || up || down) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    /** n byte từ off phải đều là ký tự '0'-'9', nếu không 6A80. */
    private void checkDigits(byte[] buf, short off, short n) {
        for (short i = 0; i < n; i++) {
            byte c = buf[(short) (off + i)];
            if (c < (byte) '0' || c > (byte) '9') {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
        }
    }

    /**
     * SĐT Việt Nam đã chuẩn hóa: đúng 10 chữ số, bắt đầu 0, chữ số thứ hai thuộc {3,5,7,8,9}.
     * lenOff là vị trí byte độ dài, SĐT nằm ngay sau đó trong khối cố định 15 byte.
     */
    private void checkPhone(byte[] buf, short lenOff) {
        if (buf[lenOff] != 10) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        short p = (short) (lenOff + 1);
        for (short i = 0; i < 10; i++) {
            byte c = buf[(short) (p + i)];
            if (c < (byte) '0' || c > (byte) '9') {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
        }
        byte second = buf[(short) (p + 1)];
        if (buf[p] != (byte) '0' || second == (byte) '0' || second == (byte) '1' || second == (byte) '2' || second == (byte) '4' || second == (byte) '6') {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    private void checkTextField(byte len, short max) {
        if (len < 0 || len > max) { // len là byte có dấu: giá trị âm tức là > 127
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    private void checkDate(byte[] buf, short off) {
        byte month = buf[(short) (off + 2)];
        byte day = buf[(short) (off + 3)];
        if (month < 1 || month > 12 || day < 1 || day > 31) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    /** Mã thẻ: 2 chữ hoa + 2 số (đơn vị), YYMMDD (ngày cấp), 4 số thứ tự khác 0000, số kiểm tra Luhn trên 11 chữ số cuối. */
    private void checkCardId(byte[] buf, short off) {
        for (short i = 0; i < 2; i++) {
            byte c = buf[(short) (off + i)];
            if (c < (byte) 'A' || c > (byte) 'Z') {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
        }
        checkDigits(buf, (short) (off + 2), (short) (ID_LEN - 2));
        short month = twoDigits(buf, (short) (off + 6));
        short day = twoDigits(buf, (short) (off + 8));
        if (month < 1 || month > 12 || day < 1 || day > 31
                || (twoDigits(buf, (short) (off + 10)) == 0 && twoDigits(buf, (short) (off + 12)) == 0)) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        short sum = 0;
        for (short i = 0; i < (short) (ID_LEN - ID_DIGITS_OFF); i++) {  // i = 0 là chữ số cuối (số kiểm tra)
            short d = (short) (buf[(short) (off + ID_LEN - 1 - i)] - '0');
            if ((i & 1) == 1) {
                d = (short) (d * 2);
                if (d > 9) {
                    d = (short) (d - 9);
                }
            }
            sum = (short) (sum + d);
        }
        if ((short) (sum % 10) != 0) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    private static short twoDigits(byte[] buf, short off) {
        return (short) ((buf[off] - '0') * 10 + buf[(short) (off + 1)] - '0');
    }
}
