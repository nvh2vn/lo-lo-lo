package smart_card;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.*;

/**
 * Applet thẻ thành viên Music Box - P1: hồ sơ + PIN; P2: hồ sơ mã hóa AES-128-CBC; P3: xác thực thẻ bằng RSA-2048.
 *
 * Kiến thức môn học:
 *  - Vòng đời applet (Bài 2): install() -> register() -> select -> process() -> deselect.
 *  - Dữ liệu bền vững (field/mảng tạo bằng new) nằm trong EEPROM, ghi chậm, còn khi mất điện (Bài 1).
 *  - Không có kiểu int: mọi độ dài/offset dùng short, ép kiểu (short) khi cộng (Bài 3).
 *  - Mỗi lệnh = một APDU: CLA INS P1 P2 Lc Data (Bài 1, Bài 4).
 *
 * Bảng lệnh (CLA = 0x80, P1 = P2 = 0):
 *   10 INIT_CARD      phát hành thẻ (chỉ khi thẻ còn trống, chỉ một lần); PIN đặt sẵn = PIN mặc định, khách phải đổi;
 *                     kèm PUK quản trị 8 số (để quản trị mở khóa thẻ, xem docs/apdu-spec.md)
 *   11 GET_INFO       đọc hồ sơ (cần đã nhập đúng PIN)
 *   12 UPDATE_INFO    sửa tên + số điện thoại (cần đã nhập đúng PIN)
 *   20 VERIFY_PIN     nhập PIN
 *   21 CHANGE_PIN     đổi PIN (gửi PIN cũ + PIN mới); PIN mới không được yếu / trùng PIN mặc định / trùng PIN cũ
 *   22 GET_PIN_TRIES  số lần thử còn lại, số lần tối đa, trạng thái thẻ, cờ "phải đổi PIN"
 *   23 UNBLOCK_PIN    mở khóa thẻ bằng PUK quản trị: PIN về mặc định, khách phải đặt PIN mới
 *   13 GET_CARD_ID    đọc mã thẻ 8 byte (không cần PIN, để host biết dùng khóa công khai nào)
 *   14 GET_ENCRYPTED_DATA  (chỉ bản demo) đọc IV + ciphertext của hồ sơ
 *   70 GENERATE_RSA_KEY    sinh cặp khóa RSA (một lần, ngay sau INIT_CARD trong cùng phiên phát hành)
 *   71 GET_PUBLIC_KEY      đọc khóa công khai (P1=0 modulus, P1=1 exponent)
 *   72 SIGN_CHALLENGE      ký thử thách (nonce 32 byte) để chứng minh là thẻ thật
 *
 * Bộ nhớ: hồ sơ KHÔNG lưu dạng rõ trong EEPROM, chỉ lưu IV + ciphertext. Bản rõ chỉ tồn tại tạm trong
 * mảng transient (RAM) và được xóa ngay sau khi dùng. Khóa AES sinh ngẫu nhiên trên thẻ, không có lệnh nào xuất khóa.
 */
public class smart_card extends Applet {

    // ----- Mã lệnh -----
    private static final byte CLA_APP = (byte) 0x80;
    private static final byte INS_INIT_CARD = (byte) 0x10;
    private static final byte INS_GET_INFO = (byte) 0x11;
    private static final byte INS_UPDATE_INFO = (byte) 0x12;
    private static final byte INS_VERIFY_PIN = (byte) 0x20;
    private static final byte INS_CHANGE_PIN = (byte) 0x21;
    private static final byte INS_GET_PIN_TRIES = (byte) 0x22;
    private static final byte INS_UNBLOCK_PIN = (byte) 0x23;

    private static final byte INS_GET_CARD_ID = (byte) 0x13;
    private static final byte INS_GET_ENCRYPTED_DATA = (byte) 0x14; // không dùng 6x/9x: bị cấm làm INS trên T=0
    private static final byte INS_GENERATE_RSA_KEY = (byte) 0x70;
    private static final byte INS_GET_PUBLIC_KEY = (byte) 0x71;
    private static final byte INS_SIGN_CHALLENGE = (byte) 0x72;

    /** true: bản demo có lệnh GET_ENCRYPTED_DATA. Bản cuối đặt false (lệnh trả 6D00). */
    private static final boolean DEBUG_BUILD = true;

    // ----- AES / RSA -----
    private static final short IV_LEN = 16;
    private static final short ENC_LEN = 80;        // 77 byte hồ sơ đệm 00 cho đủ 5 khối AES 16 byte (độ dài hồ sơ cố định nên đệm 0 không mơ hồ)
    private static final short RSA_BYTES = 256;     // RSA-2048
    private static final short NONCE_LEN = 32;
    private static final short OUT_LEN = 256;       // lớn nhất: modulus / chữ ký 256 byte
    /** Thẻ ký SHA-256( "MBOXAUTH" || nonce ): tiền tố chống dùng chữ ký này cho mục đích khác. */
    private static final byte[] AUTH_TAG = { 'M', 'B', 'O', 'X', 'A', 'U', 'T', 'H' };
    /** DigestInfo của SHA-256 trong chuẩn PKCS#1 v1.5 (RFC 8017), để host kiểm bằng SHA256withRSA chuẩn. */
    private static final byte[] SHA256_PREFIX = { 0x30, 0x31, 0x30, 0x0d, 0x06, 0x09, 0x60, (byte) 0x86, 0x48, 0x01,
            0x65, 0x03, 0x04, 0x02, 0x01, 0x05, 0x00, 0x04, 0x20 };

    // ----- Status word tự định nghĩa (ngoài ISO7816) -----
    private static final short SW_PIN_BLOCKED = (short) 0x6983;
    private static final short SW_PIN_WRONG_BASE = (short) 0x63C0; // 63Cx, x = số lần thử còn lại
    private static final short SW_PUK_WRONG_BASE = (short) 0x63D0; // 63Dx, x = số lần thử PUK còn lại
    private static final short SW_PUK_BLOCKED = (short) 0x6984;    // PUK hết lượt: thẻ không mở khóa được nữa
    private static final short SW_PIN_CHANGE_REQUIRED = (short) 0x6986; // PIN vẫn là PIN mặc định: phải CHANGE_PIN trước

    // ----- PIN -----
    private static final byte PIN_LEN = 6;
    private static final byte PIN_MAX_TRIES = 3;
    /** PUK quản trị: 8 chữ số, 5 lần thử. Chỉ quản trị đọc được PUK trong CSDL (đã niêm phong), nhân viên thì không. */
    private static final byte PUK_LEN = 8;
    private static final byte PUK_MAX_TRIES = 5;
    /** PIN mặc định đặt sẵn lúc phát hành ("123456"). Khách phải đổi trước khi đọc/sửa hồ sơ. */
    private static final byte[] DEFAULT_PIN = { '1', '2', '3', '4', '5', '6' };

    // ----- Bố cục hồ sơ trong EEPROM (77 byte) -----
    private static final short MAX_NAME_LEN = 48;   // tên UTF-8, tối đa 48 byte
    private static final short MAX_PHONE_LEN = 15;
    private static final short ID_OFF = 0;          // mã thẻ/mã thành viên, 8 byte ASCII
    private static final short ID_LEN = 8;
    private static final short NAME_LEN_OFF = 8;    // 1 byte độ dài tên thật
    private static final short NAME_OFF = 9;        // 48 byte (đệm 00)
    private static final short PHONE_LEN_OFF = 57;  // 1 byte độ dài số điện thoại
    private static final short PHONE_OFF = 58;      // 15 byte (đệm 00)
    private static final short DATE_OFF = 73;       // ngày đăng ký: năm (2 byte) + tháng + ngày
    private static final short PROFILE_LEN = 77;
    // UPDATE_INFO gửi đúng đoạn [NAME_LEN_OFF .. DATE_OFF) của hồ sơ
    private static final short UPDATE_LEN = (short) (DATE_OFF - NAME_LEN_OFF); // 65

    // ----- Trạng thái thẻ (vòng đời: BLANK -> ISSUED) -----
    private static final byte STATE_BLANK = 0;
    private static final byte STATE_ISSUED = 1;

    private final OwnerPIN pin;     // OwnerPIN: đếm lần sai và tự khóa do JCRE quản lý
    private final OwnerPIN adminPin; // PUK quản trị (chưa dùng cho tới lệnh UNBLOCK_PIN)
    private final byte[] cipherProfile; // persistent: hồ sơ đã mã hóa (80 byte)
    private final byte[] iv;            // persistent: IV của lần ghi gần nhất (16 byte)
    private byte state;                 // persistent
    private boolean mustChangePin;      // persistent: true từ lúc phát hành tới khi CHANGE_PIN thành công
    private boolean rsaReady;           // persistent: đã sinh khóa RSA chưa (chỉ một lần)

    private final AESKey aesKey;        // persistent, không bao giờ xuất ra ngoài
    private final Cipher aes;
    private final RandomData random;
    private final KeyPair rsaPair;
    private final Cipher rsa;
    private final MessageDigest sha;
    private final byte[] work;          // transient (RAM): bản rõ hồ sơ / khối ký RSA, xóa sau khi dùng
    private final byte[] out;           // transient (RAM): IV||ciphertext, khóa công khai, chữ ký
    private final byte[] session;       // transient: session[0] = 1 nếu INIT_CARD vừa chạy trong phiên này

    public static void install(byte[] bArray, short bOffset, byte bLength) {
        new smart_card().register(bArray, (short) (bOffset + 1), bArray[bOffset]);
    }

    /** Cấp phát toàn bộ bộ nhớ ở đây; không new trong process() vì EEPROM không thu hồi được. */
    private smart_card() {
        pin = new OwnerPIN(PIN_MAX_TRIES, PIN_LEN);
        adminPin = new OwnerPIN(PUK_MAX_TRIES, PUK_LEN);
        cipherProfile = new byte[ENC_LEN];
        iv = new byte[IV_LEN];
        state = STATE_BLANK;
        aesKey = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        aes = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
        random = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
        rsaPair = new KeyPair(KeyPair.ALG_RSA, KeyBuilder.LENGTH_RSA_2048); // chưa sinh khóa, chỉ cấp phát
        rsa = Cipher.getInstance(Cipher.ALG_RSA_NOPAD, false);
        sha = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        work = JCSystem.makeTransientByteArray(RSA_BYTES, JCSystem.CLEAR_ON_DESELECT);
        out = JCSystem.makeTransientByteArray(OUT_LEN, JCSystem.CLEAR_ON_DESELECT);
        session = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
    }

    /** Khi applet bị bỏ chọn: xóa trạng thái "đã nhập PIN" (cờ validated). */
    public void deselect() {
        pin.reset();
        adminPin.reset();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) {
            return;
        }
        byte[] buf = apdu.getBuffer();
        if (buf[ISO7816.OFFSET_CLA] != CLA_APP) {
            ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        }
        // chỉ GET_PUBLIC_KEY dùng P1 (0 = modulus, 1 = exponent)
        byte maxP1 = (byte) (buf[ISO7816.OFFSET_INS] == INS_GET_PUBLIC_KEY ? 1 : 0);
        if (buf[ISO7816.OFFSET_P1] < 0 || buf[ISO7816.OFFSET_P1] > maxP1 || buf[ISO7816.OFFSET_P2] != 0) {
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
        switch (buf[ISO7816.OFFSET_INS]) {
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
        case INS_GET_PIN_TRIES:
            getPinTries(apdu);
            break;
        case INS_UNBLOCK_PIN:
            unblockPin(apdu);
            break;
        case INS_GET_CARD_ID:
            getCardId(apdu);
            break;
        case INS_GET_ENCRYPTED_DATA:
            getEncryptedData(apdu);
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
        default:
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    /**
     * INIT_CARD (80 10 00 00 55): Data = hồ sơ(77 byte) + PUK(8 chữ số) = 85 byte.
     * PIN được đặt là PIN mặc định, mustChangePin = true; PUK vào adminPin.
     * Điều kiện: thẻ đang BLANK. Trả: 9000 | 6985 (đã phát hành) | 6700 | 6A80 (dữ liệu sai).
     * Ghi PIN + hồ sơ + đổi trạng thái trong MỘT giao dịch nguyên tử: mất điện giữa chừng thì không có gì được ghi.
     */
    private void initCard(APDU apdu) {
        if (state != STATE_BLANK) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        receiveExactly(apdu, (short) (PROFILE_LEN + PUK_LEN));
        byte[] buf = apdu.getBuffer();
        short profOff = ISO7816.OFFSET_CDATA;
        short pukOff = (short) (profOff + PROFILE_LEN);
        checkDigits(buf, pukOff, PUK_LEN);
        checkCardId(buf, (short) (profOff + ID_OFF));
        checkTextField(buf[(short) (profOff + NAME_LEN_OFF)], MAX_NAME_LEN);
        checkPhone(buf, (short) (profOff + PHONE_LEN_OFF));
        checkDate(buf, (short) (profOff + DATE_OFF));

        // Khóa AES mới, ngẫu nhiên, sinh ngay trên thẻ
        random.generateData(work, (short) 0, (short) 16);
        aesKey.setKey(work, (short) 0);
        Util.arrayFillNonAtomic(work, (short) 0, ENC_LEN, (byte) 0);
        Util.arrayCopyNonAtomic(buf, profOff, work, (short) 0, PROFILE_LEN);
        encryptWorkToOut();

        JCSystem.beginTransaction();
        pin.update(DEFAULT_PIN, (short) 0, PIN_LEN);
        adminPin.update(buf, pukOff, PUK_LEN);
        storeEncrypted();
        state = STATE_ISSUED;
        mustChangePin = true;
        JCSystem.commitTransaction();
        session[0] = 1; // cho phép GENERATE_RSA_KEY trong phiên phát hành này
        clearWork();
    }

    /**
     * GET_INFO (80 11 00 00 00): trả 77 byte hồ sơ. Điều kiện: đã VERIFY_PIN đúng, nếu không 6982.
     * Dùng setOutgoingAndSend: Bài 4.
     */
    private void getInfo(APDU apdu) {
        requireAuthenticated();
        byte[] buf = apdu.getBuffer();
        decryptToWork();
        Util.arrayCopyNonAtomic(work, (short) 0, buf, (short) 0, PROFILE_LEN);
        clearWork();
        apdu.setOutgoing();
        apdu.setOutgoingLength(PROFILE_LEN);
        apdu.sendBytes((short) 0, PROFILE_LEN);
    }

    /**
     * UPDATE_INFO (80 12 00 00 41): Data = độ dài tên + tên(48) + độ dài SĐT + SĐT(15) = 65 byte.
     * Điều kiện: đã nhập PIN. Mã thẻ và ngày đăng ký không sửa được.
     */
    private void updateInfo(APDU apdu) {
        requireAuthenticated();
        receiveExactly(apdu, UPDATE_LEN);
        byte[] buf = apdu.getBuffer();
        short d = ISO7816.OFFSET_CDATA;
        checkTextField(buf[d], MAX_NAME_LEN);
        checkPhone(buf, (short) (d + PHONE_LEN_OFF - NAME_LEN_OFF));
        // giải mã hồ sơ cũ -> sửa đoạn tên + SĐT -> mã hóa lại với IV MỚI (cùng bản rõ vẫn ra ciphertext khác)
        decryptToWork();
        Util.arrayCopyNonAtomic(buf, d, work, NAME_LEN_OFF, UPDATE_LEN);
        encryptWorkToOut();
        JCSystem.beginTransaction();
        storeEncrypted();
        JCSystem.commitTransaction();
        clearWork();
    }

    /**
     * VERIFY_PIN (80 20 00 00 06): Data = 6 ký tự PIN.
     * Trả: 9000 | 63Cx (sai, còn x lần) | 6983 (đã bị khóa) | 6985 (thẻ chưa phát hành) | 6700.
     */
    private void verifyPin(APDU apdu) {
        requireIssued();
        receiveExactly(apdu, PIN_LEN);
        checkPinAttempt(apdu.getBuffer(), ISO7816.OFFSET_CDATA);
    }

    /**
     * CHANGE_PIN (80 21 00 00 0C): Data = PIN cũ(6) + PIN mới(6).
     * PIN cũ được kiểm tra như VERIFY_PIN (sai cũng bị tính lần thử). PIN mới phải đủ mạnh (xem checkNewPin).
     * Đổi xong thì hết nghĩa vụ đổi PIN, nhưng phải nhập lại PIN mới.
     */
    private void changePin(APDU apdu) {
        requireIssued();
        receiveExactly(apdu, (short) (2 * PIN_LEN));
        byte[] buf = apdu.getBuffer();
        short oldOff = ISO7816.OFFSET_CDATA;
        short newOff = (short) (oldOff + PIN_LEN);
        checkPinFormat(buf, newOff);
        checkPinAttempt(buf, oldOff);   // kiểm PIN cũ trước: PIN cũ sai vẫn bị tính lần thử, và không lộ luật PIN mới cho người không biết PIN
        checkNewPin(buf, oldOff, newOff);
        JCSystem.beginTransaction();
        pin.update(buf, newOff, PIN_LEN); // update() cũng xóa cờ validated và đặt lại bộ đếm
        mustChangePin = false;
        JCSystem.commitTransaction();
    }

    /**
     * UNBLOCK_PIN (80 23 00 00 08): Data = PUK(8 chữ số). Đúng PUK thì PIN về PIN mặc định, đủ lượt thử, và
     * khách phải đổi PIN (quản trị không bao giờ biết PIN của khách). Sai: 63Dx (còn x lần); hết lượt: 6984.
     * Không cần nhập PIN trước (thẻ đang khóa mà).
     */
    private void unblockPin(APDU apdu) {
        requireIssued();
        receiveExactly(apdu, PUK_LEN);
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
        JCSystem.beginTransaction();
        pin.resetAndUnblock();
        pin.update(DEFAULT_PIN, (short) 0, PIN_LEN);
        mustChangePin = true;
        JCSystem.commitTransaction();
        adminPin.reset(); // quyền PUK chỉ dùng cho đúng lệnh này
    }

    /** GET_PIN_TRIES (80 22 00 00 04): trả [còn lại, tối đa, trạng thái thẻ, 1 nếu phải đổi PIN]. Không cần PIN. */
    private void getPinTries(APDU apdu) {
        byte[] buf = apdu.getBuffer();
        buf[0] = pin.getTriesRemaining();
        buf[1] = PIN_MAX_TRIES;
        buf[2] = state;
        buf[3] = (byte) (mustChangePin ? 1 : 0);
        apdu.setOutgoing();
        apdu.setOutgoingLength((short) 4);
        apdu.sendBytes((short) 0, (short) 4);
    }

    /** GET_CARD_ID (80 13 00 00 08): trả 8 byte mã thẻ. Không cần PIN. */
    private void getCardId(APDU apdu) {
        requireIssued();
        byte[] buf = apdu.getBuffer();
        decryptToWork();
        Util.arrayCopyNonAtomic(work, ID_OFF, buf, (short) 0, ID_LEN);
        clearWork();
        apdu.setOutgoing();
        apdu.setOutgoingLength(ID_LEN);
        apdu.sendBytes((short) 0, ID_LEN);
    }

    /** GET_ENCRYPTED_DATA (80 14 00 00 60): trả IV(16) + ciphertext(80). Chỉ bản demo; ciphertext không lộ bản rõ. */
    private void getEncryptedData(APDU apdu) {
        if (!DEBUG_BUILD) {
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
        requireIssued();
        byte[] buf = apdu.getBuffer();
        Util.arrayCopyNonAtomic(iv, (short) 0, buf, (short) 0, IV_LEN);
        Util.arrayCopyNonAtomic(cipherProfile, (short) 0, buf, IV_LEN, ENC_LEN);
        apdu.setOutgoing();
        apdu.setOutgoingLength((short) (IV_LEN + ENC_LEN));
        apdu.sendBytes((short) 0, (short) (IV_LEN + ENC_LEN));
    }

    /**
     * GENERATE_RSA_KEY (80 70 00 00): sinh cặp khóa RSA-2048 trên thẻ. Chỉ chạy được MỘT lần và chỉ
     * trong cùng phiên chọn applet với INIT_CARD (session[0] là transient nên tự xóa khi deselect).
     * Khóa riêng không có lệnh nào xuất ra.
     */
    private void generateRsaKey() {
        requireIssued();
        if (rsaReady || session[0] != 1) {
            ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
        }
        rsaPair.genKeyPair();
        rsaReady = true;
    }

    /**
     * GET_PUBLIC_KEY (80 71 P1 00 00): P1=0 trả modulus (256 byte), P1=1 trả exponent. Khóa công khai không bí mật.
     * Phải tách hai lần vì một APDU ngắn trả tối đa 256 byte dữ liệu.
     */
    private void getPublicKey(APDU apdu) {
        requireRsa();
        RSAPublicKey pub = (RSAPublicKey) rsaPair.getPublic();
        short n = apdu.getBuffer()[ISO7816.OFFSET_P1] == 0 ? pub.getModulus(out, (short) 0) : pub.getExponent(out, (short) 0);
        apdu.setOutgoing();
        apdu.setOutgoingLength(n);
        apdu.sendBytesLong(out, (short) 0, n);
    }

    /**
     * SIGN_CHALLENGE (80 72 00 00 20 <nonce 32 byte>): ký SHA-256("MBOXAUTH"||nonce) theo PKCS#1 v1.5
     * bằng khóa riêng. Thẻ tự dựng khối đệm rồi dùng RSA NOPAD (API 2.2.2 không có SHA256withRSA).
     * Không cần PIN: để quầy kiểm thẻ thật trước khi khách nhập PIN.
     */
    private void signChallenge(APDU apdu) {
        requireRsa();
        receiveExactly(apdu, NONCE_LEN);
        byte[] buf = apdu.getBuffer();
        short prefixLen = (short) SHA256_PREFIX.length;
        short fill = (short) (RSA_BYTES - 3 - prefixLen - 32);
        work[0] = 0x00;
        work[1] = 0x01;
        Util.arrayFillNonAtomic(work, (short) 2, fill, (byte) 0xFF);
        work[(short) (2 + fill)] = 0x00;
        Util.arrayCopyNonAtomic(SHA256_PREFIX, (short) 0, work, (short) (3 + fill), prefixLen);
        sha.reset();
        sha.update(AUTH_TAG, (short) 0, (short) AUTH_TAG.length);
        sha.doFinal(buf, ISO7816.OFFSET_CDATA, NONCE_LEN, work, (short) (RSA_BYTES - 32));
        rsa.init(rsaPair.getPrivate(), Cipher.MODE_ENCRYPT);
        rsa.doFinal(work, (short) 0, RSA_BYTES, out, (short) 0);
        clearWork();
        apdu.setOutgoing();
        apdu.setOutgoingLength(RSA_BYTES);
        apdu.sendBytesLong(out, (short) 0, RSA_BYTES);
    }

    // ---------- AES ----------

    /** Mã hóa work[0..80) bằng AES-128-CBC với IV ngẫu nhiên mới; kết quả out = IV(16) || ciphertext(80). */
    private void encryptWorkToOut() {
        random.generateData(out, (short) 0, IV_LEN);
        aes.init(aesKey, Cipher.MODE_ENCRYPT, out, (short) 0, IV_LEN);
        aes.doFinal(work, (short) 0, ENC_LEN, out, IV_LEN);
    }

    /** Ghi out vào EEPROM (gọi trong giao dịch: IV và ciphertext phải đổi cùng nhau). */
    private void storeEncrypted() {
        Util.arrayCopy(out, (short) 0, iv, (short) 0, IV_LEN);
        Util.arrayCopy(out, IV_LEN, cipherProfile, (short) 0, ENC_LEN);
    }

    /** Giải mã hồ sơ vào work[0..80). Bản rõ chỉ nằm trong RAM. */
    private void decryptToWork() {
        aes.init(aesKey, Cipher.MODE_DECRYPT, iv, (short) 0, IV_LEN);
        aes.doFinal(cipherProfile, (short) 0, ENC_LEN, work, (short) 0);
    }

    private void clearWork() {
        Util.arrayFillNonAtomic(work, (short) 0, RSA_BYTES, (byte) 0);
    }

    // ---------- Hàm dùng chung ----------

    /** So PIN bằng OwnerPIN.check; sai thì ném 63Cx hoặc 6983 nếu hết lượt. */
    private void checkPinAttempt(byte[] buf, short off) {
        if (pin.getTriesRemaining() == 0) {
            ISOException.throwIt(SW_PIN_BLOCKED);
        }
        if (!pin.check(buf, off, PIN_LEN)) {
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
        requireIssued();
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

    /** Nhận dữ liệu lệnh và bắt buộc Lc đúng bằng expected, nếu không 6700. */
    private void receiveExactly(APDU apdu, short expected) {
        short lc = (short) (apdu.getBuffer()[ISO7816.OFFSET_LC] & 0x00FF);
        if (lc != expected) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        if (apdu.setIncomingAndReceive() != lc) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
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

    private void checkPinFormat(byte[] buf, short off) {
        checkDigits(buf, off, PIN_LEN);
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
     * Mã thẻ: 'M' 'B' + 6 chữ số, 6 chữ số này phải thỏa Luhn (chữ số cuối là số kiểm tra). Host cũng sinh mã theo đúng quy tắc.
     */
    private void checkCardId(byte[] buf, short off) {
        if (buf[off] != (byte) 'M' || buf[(short) (off + 1)] != (byte) 'B') {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
        short sum = 0;
        for (short i = 0; i < 6; i++) {             // i = 0 là chữ số cuối (số kiểm tra)
            short d = (short) (buf[(short) (off + 7 - i)] - '0');
            if (d < 0 || d > 9) {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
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

    /**
     * SĐT Việt Nam đã chuẩn hóa: đúng 10 chữ số, bắt đầu 0, chữ số thứ hai thuộc {3,5,7,8,9}.
     * lenOff là vị trí byte độ dài, dữ liệu SĐT nằm ngay sau đó bên trong khối cố định 15 byte
     * (hồ sơ: PHONE_OFF = PHONE_LEN_OFF + 1; lệnh UPDATE_INFO cũng vậy).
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
}
