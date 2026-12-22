# Người 2 — Mật mã trên thẻ: AES + RSA (tài liệu ôn chi tiết)

File applet = `smart_card_music_box/src/smart_card/smart_card.java` (viết tắt **A**). Số dòng bên dưới là số dòng trong file này.
Phần host liên quan: `host-application/src/musicbox/CardService.java` (`authenticateCard`, `verify`, `publicKey`, `issue`) và `TrustStore.java`.

---

## 0. Một câu để nhớ
> **AES** giữ bí mật dữ liệu hồ sơ nằm trong thẻ. **RSA** để quầy chứng minh "đây đúng là thẻ do mình phát hành". Hai cái làm việc khác nhau, không thay được cho nhau.

| | AES-128-CBC | RSA-2048 |
|---|---|---|
| Loại | Đối xứng (1 khóa) | Bất đối xứng (khóa riêng + khóa công khai) |
| Dùng để | Mã hóa hồ sơ 77 byte trong EEPROM | Ký thử thách để xác thực thẻ |
| Khóa ở đâu | Sinh trên thẻ, **không có lệnh nào đọc ra** | Khóa riêng ở thẻ, khóa công khai đăng ký ở quầy (TrustStore/DB) |
| Lệnh liên quan | `INIT_CARD` (0x10), `GET_INFO` (0x11), `UPDATE_INFO` (0x12), `GET_ENCRYPTED_DATA` (0x14) | `GENERATE_RSA_KEY` (0x70), `GET_PUBLIC_KEY` (0x71), `SIGN_CHALLENGE` (0x72) |
| Cần PIN? | Đọc/sửa hồ sơ cần PIN | **Không** cần PIN (quầy kiểm thẻ thật trước khi khách nhập PIN) |

---

## 1. AES trên thẻ

### 1.1 Chuyện gì xảy ra, theo thứ tự
**Phát hành (`initCard`, dòng 189–216)**
1. Kiểm tra thẻ còn `BLANK`, độ dài đúng, định dạng PIN/tên/SĐT/ngày (dòng 190–200).
2. `random.generateData(work, 0, 16)` rồi `aesKey.setKey(work, 0)` (dòng 203–204): **khóa AES 16 byte ngẫu nhiên sinh ngay trên thẻ**. Không phụ thuộc PIN.
3. Xóa `work` về 0 (dòng 205), chép 77 byte hồ sơ vào `work[0..77)`. Các byte 77–79 là `00` nên đủ **80 byte = 5 khối AES**.
4. `encryptWorkToOut()` (dòng 373): sinh **IV ngẫu nhiên 16 byte** vào `out[0..16)`, `aes.init(aesKey, MODE_ENCRYPT, out, 0, 16)`, `aes.doFinal(work, 0, 80, out, 16)`. Kết quả `out = IV(16) || ciphertext(80)`.
5. `beginTransaction()` → `pin.update` + `storeEncrypted()` (chép IV và ciphertext vào EEPROM) + `state = ISSUED` → `commitTransaction()` (dòng 209–213).
6. `clearWork()`: xóa bản rõ khỏi RAM.

**Đọc hồ sơ (`getInfo`, dòng 222)**: `requireAuthenticated()` (phải đúng PIN) → `decryptToWork()` giải mã vào RAM → chép ra buffer APDU → `clearWork()` → gửi 77 byte.

**Sửa hồ sơ (`updateInfo`, dòng 237)**: giải mã cũ → ghi đè đoạn tên + SĐT trong `work` → mã hóa lại với **IV mới** → ghi EEPROM trong giao dịch.

### 1.2 Bố cục dữ liệu
- Hồ sơ rõ: 77 byte = mã thẻ 8 + độ dài tên 1 + tên 48 + độ dài SĐT 1 + SĐT 15 + ngày đăng ký 4.
- Lưu trong EEPROM: `iv` (16) + `cipherProfile` (80). **Không có bản rõ nào trong EEPROM.**
- RAM (transient, `CLEAR_ON_DESELECT`): `work` 256 byte, `out` 256 byte. Bản rõ chỉ tồn tại ở `work` rồi bị xóa.

### 1.3 Vì sao chọn như vậy (chuẩn bị trả lời)
| Quyết định | Lý do |
|---|---|
| CBC thay vì ECB | ECB: cùng khối rõ → cùng khối mã, lộ mẫu. CBC xích các khối nên khối giống nhau cho ra khối mã khác nhau. |
| IV ngẫu nhiên mỗi lần ghi | Ghi cùng dữ liệu 2 lần ra ciphertext khác nhau (test đã kiểm: `CardFlowTest` dòng 87–88). IV **không bí mật** nên lưu cạnh ciphertext được. |
| `ALG_AES_BLOCK_128_CBC_NOPAD` + tự đệm 00 | Java Card API 2.2.2 dùng được NOPAD. Hồ sơ **dài cố định 77 byte** nên đệm 00 lên 80 không gây mơ hồ khi bóc ra. |
| Khóa ngẫu nhiên trên thẻ, không dẫn xuất từ PIN | PIN chỉ 6 số (1 triệu khả năng), khóa dẫn xuất từ nó dễ bị dò. Khóa ngẫu nhiên thì đổi PIN không phải mã hóa lại dữ liệu. PIN chỉ **cấp quyền**, không phải khóa. |
| Không có lệnh xuất khóa | Khóa không bao giờ rời thẻ; kể cả lệnh debug chỉ lộ ciphertext. |
| `JCSystem.beginTransaction` quanh `storeEncrypted` | IV và ciphertext phải đổi **cùng nhau**. Mất điện giữa chừng mà chỉ đổi một trong hai thì không giải mã được. Giao dịch bảo đảm "hoặc cả hai, hoặc không". |
| `Util.arrayCopy` (nguyên tử) trong `storeEncrypted`, `arrayCopyNonAtomic` ở chỗ khác | Ghi EEPROM cần an toàn khi mất điện nên dùng bản nguyên tử. Thao tác trên RAM (`work`, `out`) không cần, dùng NonAtomic cho nhanh. |
| `DEBUG_BUILD = true` có lệnh 0x14 | Chỉ để demo cho cô xem ciphertext. Bản cuối đặt `false` thì lệnh trả `6D00`. |

### 1.4 Giới hạn AES (cô rất hay hỏi "có chống sửa không?")
- **CBC chỉ bảo mật, không bảo toàn vẹn.** Kẻ có thể ghi EEPROM có thể sửa ciphertext (giải mã ra rác hoặc sửa được một số byte). Muốn chống thì thêm MAC (HMAC/CMAC) hoặc dùng chế độ AEAD (GCM). Đồ án **chưa làm**, phải nói thẳng.
- PIN và hồ sơ **đi rõ qua đường APDU** (không có secure messaging). Mã hóa này chỉ bảo vệ dữ liệu *nằm trong thẻ*, không bảo vệ trên đường truyền.
- Đệm 00 chỉ ổn vì độ dài hồ sơ cố định. Dữ liệu độ dài thay đổi thì phải dùng padding chuẩn (PKCS#7/ISO 9797-1).

---

## 2. RSA trên thẻ

### 2.1 Ba bước của một vòng đời khóa
**(a) Sinh khóa — `generateRsaKey` (dòng 321)**
- `rsaPair.genKeyPair()` sinh cặp RSA-2048 **ngay trên thẻ**. Khóa riêng không có lệnh nào xuất ra.
- Chỉ chạy được khi: thẻ đã phát hành, **chưa** có khóa (`rsaReady == false`), và **trong cùng phiên chọn applet với `INIT_CARD`** (`session[0] == 1`, mảng transient nên tự xóa khi deselect). Chạy lần 2 hoặc ở phiên khác → `6985`.
- Vì sao hạn chế như vậy: không cho ai sinh lại khóa để "đổi danh tính" thẻ sau khi đã phát hành.

**(b) Đăng ký khóa công khai — host `CardService.issue()`**
- Ngay sau khi sinh khóa, host gọi `GET_PUBLIC_KEY` hai lần (P1=0 modulus 256 byte, P1=1 exponent) rồi `trust.register(memberId, publicKey)` lưu vào bảng `cards` (hoặc file).
- Phải đọc hai lần vì một APDU ngắn trả tối đa 256 byte dữ liệu, modulus + exponent vượt quá.
- `TrustStore.register` **từ chối** nếu mã thẻ đã có khóa khác: không thay khóa lặng lẽ.

**(c) Xác thực mỗi lần dùng — `CardService.authenticateCard()` + `signChallenge` (dòng 348)**
```
Host                                          Thẻ
 |-- GET_CARD_ID ----------------------------->|  (mã thẻ, không cần PIN)
 | tra khóa công khai ĐÃ ĐĂNG KÝ theo mã thẻ   |
 | nonce = 32 byte ngẫu nhiên (SecureRandom)    |
 |-- SIGN_CHALLENGE 80 72 00 00 20 <nonce> ---->|
 |                                              | H = SHA-256("MBOXAUTH" || nonce)
 |                                              | dựng khối PKCS#1 v1.5, ký bằng khóa riêng
 |<-- chữ ký 256 byte --------------------------|
 | SHA256withRSA.verify(khóa đã đăng ký, "MBOXAUTH"||nonce, chữ ký)
 v  đúng -> thẻ thật; sai -> từ chối
```

### 2.2 Khối ký tự dựng trong thẻ (dòng 352–363)
Applet Java Card 2.2.2 **không có** `Signature` kiểu SHA256withRSA, chỉ có `MessageDigest SHA-256` và `Cipher RSA_NOPAD`. Nên thẻ tự dựng khối 256 byte theo PKCS#1 v1.5:
```
00 01 | FF FF ... FF (202 byte) | 00 | DigestInfo SHA-256 (19 byte) | hash (32 byte)
```
`202 = 256 − 3 − 19 − 32` (dòng 353). Sau đó `rsa.init(privateKey, MODE_ENCRYPT)` + `doFinal` = phép mũ bằng khóa riêng = **chữ ký**. Vì đúng chuẩn RFC 8017, host kiểm được bằng `Signature.getInstance("SHA256withRSA")` có sẵn của Java.

### 2.3 Vì sao thiết kế như vậy
| Quyết định | Lý do |
|---|---|
| Host sinh **nonce** mới mỗi lần | Chữ ký cũ gắn với nonce cũ, kẻ nghe lén phát lại (replay) sẽ thất bại (test dòng 104–105). |
| Kiểm bằng khóa **đã đăng ký lúc phát hành**, không lấy khóa từ thẻ lúc xác thực | Thẻ giả sẽ đưa khóa riêng của nó và ký đúng, luôn qua được. Khóa phải đến từ nguồn tin cậy có từ trước. |
| `AUTH_TAG = "MBOXAUTH"` trước nonce | Tiền tố gắn chữ ký với mục đích xác thực. Thẻ không thể bị lừa ký một giá trị tùy ý dùng vào việc khác (thẻ không bao giờ ký trực tiếp dữ liệu do host đưa). |
| Ký **hash** chứ không ký thẳng nonce | Chuẩn của chữ ký RSA; khối đệm có cấu trúc chống giả mạo. |
| `SIGN_CHALLENGE` không cần PIN | Quầy cần biết thẻ thật *trước* khi bắt khách nhập PIN. Chữ ký vô hại vì có AUTH_TAG và chỉ ký nonce 32 byte. |
| RSA-2048 | Mức khuyến nghị tối thiểu hiện nay; đã probe thành công trên simulator ở P0. (Bậc dự phòng trong PLAN là RSA-1024, không phải dùng đến.) |

### 2.4 Giới hạn RSA (phải nói thẳng)
- Xác thực chỉ chứng minh **thẻ giữ khóa riêng**. **Không** mã hóa kênh APDU, **không** chống relay (kẻ chuyển tiếp trực tiếp thẻ thật ở xa).
- Phụ thuộc vào TrustStore/DB đáng tin: ai sửa được bảng `cards` thì thay được khóa công khai.
- **Rủi ro thực tế trong code (nên tự biết, cô hỏi sâu có thể gặp):** `genKeyPair()` không nằm trong giao dịch. Nếu mất điện giữa lúc sinh khóa, `rsaReady` vẫn `false`, nhưng `session[0]` đã bị xóa nên **không thể sinh lại**, thẻ kẹt ở trạng thái "đã phát hành nhưng không có RSA". Cách khắc phục nếu làm tiếp: cho phép sinh lại khi `rsaReady == false` và có quyền quản trị.
- Host: nếu `INIT_CARD` thành công mà đăng ký DB lỗi thì thẻ phát hành dở. Code chặn trước bằng `trust.has(memberId)` (CardService dòng ~49 phần `issue`), nhưng lỗi DB sau đó vẫn có thể xảy ra.

---

## 3. Bộ nhớ: EEPROM và RAM (liên quan trực tiếp đến mật mã)
| Nơi | Biến | Ghi chú |
|---|---|---|
| EEPROM | `aesKey`, `iv`, `cipherProfile`, `rsaPair`, `rsaReady`, `state`, bộ đếm PIN | Ghi chậm, còn khi mất điện |
| RAM transient | `work`, `out`, `session` | Nhanh, mất khi deselect/mất điện; chứa bản rõ và chữ ký tạm |

- Cấp phát **hết trong constructor** (dòng 111–125), không `new` trong `process()`: EEPROM không có garbage collector trên nhiều thẻ, cấp phát trong `process()` sẽ rò bộ nhớ vĩnh viễn.
- `Util.arrayFillNonAtomic(work, …)` xóa bản rõ sau khi dùng để không để lại dấu vết trong RAM.

---

## 4. Kiến thức môn học cần ôn (đối chiếu slide)
- **Bài 1:** EEPROM / RAM; cấu trúc APDU (CLA INS P1 P2 Lc Data Le); status word.
- **Bài 2:** vòng đời applet (`install` → `select` → `process` → `deselect`); persistent vs transient; **giao dịch nguyên tử** (`beginTransaction`/`commitTransaction`).
- **Bài 3:** không có `int`, ép `(short)`; `byte` có dấu nên `buf[i] & 0xFF`.
- **Bài 4:** `javacard.security` (`AESKey`, `KeyPair`, `RSAPublicKey`, `RandomData`, `MessageDigest`), `javacardx.crypto.Cipher`, `setOutgoing`/`sendBytes`/`sendBytesLong`.
- **Lý thuyết mật mã ngoài slide (tự đọc):** khác nhau giữa ECB/CBC/GCM; IV là gì; hash vs MAC vs chữ ký số; vì sao RSA ký bằng khóa riêng, kiểm bằng khóa công khai; PKCS#1 v1.5.

---

## 5. Câu hỏi có thể gặp + đáp án ngắn
**AES**
1. *AES là gì, vì sao dùng?* Mã hóa khối đối xứng, khối 128 bit, nhanh và nhẹ, hợp thẻ. Dùng để mã hóa hồ sơ khi lưu.
2. *Khóa AES ở đâu, có đọc ra được không?* Trong đối tượng `AESKey` trên thẻ, sinh bằng `RandomData`, không có lệnh nào xuất khóa.
3. *Vì sao ghi cùng dữ liệu hai lần ra ciphertext khác?* IV ngẫu nhiên mới mỗi lần ghi (CBC).
4. *Vì sao 80 byte mà hồ sơ chỉ 77?* NOPAD cần bội của 16; đệm 00 lên 5 khối. Độ dài cố định nên không mơ hồ.
5. *IV có cần giữ bí mật không?* Không, chỉ cần ngẫu nhiên/không lặp; lưu cạnh ciphertext.
6. *Khóa AES có dẫn từ PIN không? Đổi PIN thì sao?* Không. PIN chỉ cấp quyền; đổi PIN không phải mã hóa lại.
7. *CBC có chống bị sửa dữ liệu không?* Không. Cần MAC hoặc GCM; đồ án chưa làm.
8. *Mất điện giữa lúc ghi thì sao?* Giao dịch nguyên tử: IV và ciphertext đổi cùng nhau hoặc không đổi gì.
9. *Bản rõ có nằm trong EEPROM không?* Không, chỉ trong RAM transient và bị xóa ngay.
10. *Lệnh 0x14 để làm gì, có nguy hiểm không?* Chỉ bản demo, trả IV + ciphertext (đã mã hóa, không lộ bản rõ). Bản cuối đặt `DEBUG_BUILD=false`.

**RSA**
11. *RSA dùng để làm gì trong hệ thống?* Chứng minh thẻ thật (giữ khóa riêng đã đăng ký). Không mã hóa dữ liệu hay kênh.
12. *Vì sao cần nonce?* Mỗi lần một thử thách mới; chữ ký cũ vô dụng, chống replay.
13. *Vì sao không lấy khóa công khai từ thẻ để kiểm?* Thẻ giả sẽ đưa khóa của chính nó và luôn qua được.
14. *Khóa công khai đăng ký lúc nào?* Trong phiên phát hành, ngay sau `GENERATE_RSA_KEY`; sau đó không nhận khóa mới cho cùng mã thẻ.
15. *Vì sao sinh khóa chỉ một lần, chỉ trong phiên phát hành?* Để không ai sinh lại khóa để đổi danh tính thẻ. `rsaReady` (EEPROM) + `session[0]` (transient).
16. *Khóa riêng có ra khỏi thẻ không?* Không có lệnh nào xuất.
17. *Vì sao tự dựng khối PKCS#1?* Java Card 2.2.2 chỉ có SHA-256 và RSA NOPAD, không có SHA256withRSA.
18. *AUTH_TAG để làm gì?* Gắn chữ ký với mục đích xác thực.
19. *Vì sao đọc khóa công khai hai lần?* Modulus 256 + exponent vượt giới hạn một APDU ngắn.
20. *Chữ ký dài bao nhiêu?* 256 byte (RSA-2048).
21. *SIGN_CHALLENGE không cần PIN, có an toàn không?* Có: thẻ chỉ ký hash của `"MBOXAUTH"||nonce`, không ký dữ liệu tùy ý.
22. *RSA có chống được thẻ giả bằng bản sao không?* Chống thẻ không có khóa riêng. Không chống relay hay kẻ đọc được khóa riêng (phụ thuộc phần cứng chống xâm nhập).

**Chung / thực nghiệm**
23. *Chạy trên thẻ thật không?* Trên **simulator JCIDE qua PC/SC**, không phải thẻ vật lý; không phải mock. 42/42 ca đạt (`docs/evidence/test-M2-2026-12-04.log`).
24. *Vì sao INS không dùng 0x60?* Trên T=0, `6x`/`9x` là byte thủ tục. Đã đổi `GET_ENCRYPTED_DATA` từ 0x60 sang 0x14.
25. *Bậc dự phòng thuật toán?* Đã chạy được bậc 1: AES-128-CBC, RSA-2048 + SHA-256, `ALG_SECURE_RANDOM`; không phải hạ bậc.

---

## 6. Phải tự làm được trước ngày bảo vệ
1. **Giải thích bằng lời** luồng phát hành rồi xác thực (mục 1.1, 2.1), không nhìn tài liệu.
2. **Chỉ vào code** đúng dòng cho: sinh khóa AES (203–204), mã hóa (373–377), giao dịch ghi (209–213), dựng khối ký (352–363), chống sinh khóa lại (323).
3. **Bài tự kiểm tra:**
   - Đổi `AUTH_TAG` trong applet thành `"MBOXAUT2"` (giữ nguyên host), build lại, chạy test → xác thực phải **thất bại**. Giải thích vì sao (hash khác nên chữ ký không khớp), rồi đổi lại.
   - Đổi `DEBUG_BUILD` thành `false`, kiểm tra `GET_ENCRYPTED_DATA` trả `6D00`. Đổi lại.
4. **Demo được** trang "Bảo mật thẻ": xem ciphertext/IV, bấm "Xác thực thẻ", bấm xác thực với chữ ký bị sửa 1 bit và giải thích vì sao bị từ chối.
5. Biết **nói thẳng 3 hạn chế**: không MAC (AES), không chống relay (RSA), sinh khóa RSA không nguyên tử.

## 7. Lệnh APDU mẫu (nhớ được ý nghĩa từng byte)
```
80 72 00 00 20 <32 byte nonce> 00
│  │  │  │  │                  └ Le = 00 (mong đợi tối đa 256 byte)
│  │  │  │  └ Lc = 0x20 = 32 byte
│  │  └──┴ P1 P2 = 0
│  └ INS = 72 SIGN_CHALLENGE
└ CLA = 80 (lệnh riêng của applet)
→ trả 256 byte chữ ký + 90 00

80 71 00 00 00   → modulus (256 byte) + 90 00
80 71 01 00 00   → exponent (thường 01 00 01) + 90 00
80 70 00 00      → GENERATE_RSA_KEY: 90 00 | 69 85 nếu đã có khóa hoặc sai phiên
```
Status word hay gặp ở mảng này: `9000` thành công, `6985` điều kiện chưa thỏa (đã có khóa / chưa phát hành / sai phiên), `6982` chưa xác thực PIN, `6700` sai độ dài Lc.
