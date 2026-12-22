# Ôn bảo vệ đồ án — Thẻ thành viên Music Box (Java Card)

> Tài liệu tổng hợp để **tự hiểu dự án và chuẩn bị trả lời cô**. Không đi vào từng hàm; tập trung vào: dự án làm gì, vì sao thiết kế như vậy, thuật ngữ, câu hỏi hay gặp, điểm yếu phải tự nhận.
> Chi tiết sâu hơn về AES/RSA: `nguoi2-mat-ma.md`. Bộ câu hỏi ngắn: `qa.md`. Kịch bản demo: `demo-script.md`.

---

## 1. Tóm tắt dự án trong 30 giây (học thuộc)

> "Em làm hệ thống **thẻ thành viên cho quán Music Box (karaoke mini)** bằng **Java Card**. Mỗi khách có một thẻ chứa hồ sơ (mã thẻ, họ tên, SĐT, ngày đăng ký), được bảo vệ bằng **PIN 6 số, sai 3 lần thì khóa**. Hồ sơ trong thẻ được **mã hóa AES-128**. Quầy kiểm tra **thẻ thật hay giả bằng chữ ký RSA-2048**. Phần mềm quản lý trên máy tính viết bằng **Java Swing**, nói chuyện với thẻ qua **APDU/PC-SC**, và lưu danh bạ khách + khóa công khai tin cậy vào **MySQL**. Em chạy thật trên **simulator JCIDE**, bộ test tự động 42/42 đạt."

**Hai nửa của hệ thống**

| Nửa | Công nghệ | Việc làm |
|---|---|---|
| Thẻ (applet) | Java Card 2.2.2, chạy trên simulator JCIDE | PIN, hồ sơ, AES, RSA |
| Phần mềm quầy (host) | Java 17 Swing + `javax.smartcardio` (PC/SC) + MySQL (JDBC) | Giao diện, gửi APDU, lưu CSDL |

**Kiến trúc host (4 tầng, đọc từ trên xuống):**
`Giao diện Swing (MainWindow)` → `CardService (nghiệp vụ)` → `CardTransport / PcscTransport (gửi APDU)` → **thẻ**.
Mọi APDU đều do một lớp duy nhất `ApduCommands` tạo ra. Có thêm `TrustStore` (khóa công khai tin cậy) và `MemberRepository` + `Db` (MySQL).

---

## 2. Đã làm gì / chưa làm gì (phải nắm rõ để không bị hớ)

**Đã làm và đã test thật trên simulator:**
- Phát hành thẻ (INIT_CARD) một lần; PIN 6 số, 3 lần thử, đổi PIN, khóa thẻ.
- Hồ sơ lưu trên thẻ, **mã hóa AES-128-CBC**, IV ngẫu nhiên mỗi lần ghi.
- **Xác thực thẻ bằng RSA-2048** (thử thách–phản hồi với nonce), thử "thẻ giả" bị từ chối.
- Giao diện desktop: Tổng quan, Phát hành thẻ, Mã PIN, Hồ sơ thành viên, Bảo mật thẻ; **nhật ký APDU** (PIN được che).
- Lưu danh bạ + khóa công khai vào **MySQL** (Docker); không có DB thì dùng file cục bộ.
- Bộ test tự động `CardFlowTest`: **42/42 đạt** (log trong `docs/evidence/`).

**Mô tả trong đề/spec nhưng CHƯA làm (cô có thể hỏi vì nằm trong đề bài):**
- Số dư trả trước, nạp tiền, thanh toán.
- Giờ vào/ra phòng, tính tiền theo thời lượng.
- Lịch sử giao dịch, tích điểm/hạng, quyền phòng VIP.
- Khóa/thu hồi thẻ bằng quyền quản trị, báo cáo doanh thu, quản lý phòng/nhân viên.

> **Cách trả lời nếu cô hỏi phần chưa làm:** "Phần này em đã **thiết kế** (có trong spec: số dư 4 byte ghép hai `short`, giao dịch nguyên tử, counter chống lặp, nạp tiền cần xác thực quản trị trên thẻ) nhưng **chưa cài đặt**. Em tập trung làm kỹ phần bảo mật theo yêu cầu mốc M1/M2 (PIN, AES, RSA)." — nói thật, không nói là đã làm.

---

## 3. Từ điển thuật ngữ chuyên ngành

### 3.1 Thẻ & giao tiếp
| Thuật ngữ | Giải thích ngắn |
|---|---|
| **Smart card / thẻ thông minh** | Thẻ có chip vi xử lý + bộ nhớ, tự xử lý và bảo vệ dữ liệu (khác thẻ từ chỉ lưu dữ liệu). |
| **Java Card** | Nền tảng cho phép viết chương trình Java (rút gọn) chạy trong chip thẻ. |
| **Applet** | Chương trình chạy trên thẻ. Ở đây: lớp `smart_card` kế thừa `javacard.framework.Applet`. |
| **AID** (Applet ID) | Mã định danh applet, dùng để SELECT. Của mình: `12 34 56 78 90 00`. |
| **JCRE** (Java Card Runtime Environment) | "Hệ điều hành + máy ảo" trên thẻ: nạp applet, gọi `process()`, quản lý bộ nhớ, giao dịch. |
| **JCVM** | Máy ảo Java Card (phiên bản thu nhỏ của JVM). |
| **JCIDE** | Môi trường phát triển + **simulator** thẻ mà đồ án dùng để build, cài và chạy applet. |
| **Simulator** | Phần mềm giả lập thẻ (không phải thẻ vật lý). Phải nói rõ khi bảo vệ. |
| **Reader / đầu đọc** | Thiết bị nối thẻ với máy tính. Simulator tạo đầu đọc ảo "JAVACOS Virtual Contact Reader". |
| **PC/SC** | Chuẩn giao tiếp máy tính ↔ đầu đọc thẻ. Java dùng gói `javax.smartcardio`. |
| **ISO 7816** | Bộ chuẩn thẻ tiếp xúc; 7816-4 định nghĩa APDU, SELECT, status word. |
| **T=0 / T=1** | Giao thức truyền; đồ án chạy **T=0** (hướng byte). |
| **CAP file** | File applet đã chuyển đổi (converter) để cài lên thẻ. Sinh ra từ `.class` + `.exp`/`.jca`. |
| **Converter** | Công cụ biến `.class` thành `.cap` (kiểm tra applet có dùng đúng tập con Java Card không). |

### 3.2 APDU
| Thuật ngữ | Giải thích |
|---|---|
| **APDU** | Đơn vị dữ liệu giữa host và thẻ. Có **Command APDU** (lệnh) và **Response APDU** (phản hồi). |
| **Command APDU** | `CLA INS P1 P2 Lc Data Le` |
| **Response APDU** | `Data SW1 SW2` |
| **CLA** | Lớp lệnh. Đồ án dùng `0x80` (lệnh riêng của ứng dụng). |
| **INS** | Mã lệnh (ví dụ `0x20` = VERIFY_PIN). |
| **P1, P2** | Tham số; đồ án đều 0, riêng GET_PUBLIC_KEY dùng P1 = 0/1. |
| **Lc / Le** | Độ dài dữ liệu gửi vào / số byte mong đợi trả về. |
| **SW (Status Word)** | 2 byte trạng thái cuối phản hồi. `9000` = OK. |
| **SELECT** | Lệnh `00 A4 04 00 06 <AID>` để chọn applet. |
| **Short APDU** | Dữ liệu tối đa ~255 byte/lần → vì vậy khóa công khai RSA phải đọc 2 lần (modulus, exponent). |

**Status word của đồ án (nên thuộc):**
| SW | Ý nghĩa |
|---|---|
| `9000` | Thành công |
| `63Cx` | PIN sai, còn **x** lần thử (63C2 = còn 2) |
| `6983` | PIN đã bị khóa |
| `6982` | Chưa xác thực (chưa nhập PIN) |
| `6985` | Điều kiện chưa thỏa (thẻ trống/đã phát hành sai ngữ cảnh) |
| `6700` | Sai độ dài Lc |
| `6A80` | Dữ liệu sai (PIN không phải số, ngày sai…) |
| `6A86` | P1/P2 sai |
| `6D00` / `6E00` | INS / CLA không hỗ trợ |

### 3.3 Bộ nhớ & lập trình Java Card
| Thuật ngữ | Giải thích |
|---|---|
| **EEPROM (persistent)** | Bộ nhớ **không mất khi mất điện**, ghi chậm, số lần ghi có hạn. Mọi biến tạo bằng `new` trong applet nằm ở đây. |
| **RAM / transient** | Bộ nhớ tạm, **mất khi reset/bỏ chọn**, nhanh. Tạo bằng `JCSystem.makeTransientByteArray`. Đồ án để bản rõ hồ sơ ở đây. |
| **CLEAR_ON_DESELECT** | Kiểu transient tự xóa khi applet bị bỏ chọn. |
| **Giao dịch nguyên tử (atomic transaction)** | `beginTransaction` … `commitTransaction`: hoặc **tất cả** thay đổi được ghi, hoặc **không gì** cả (mất điện giữa chừng thì hủy). |
| **Vòng đời applet** | `install()` → `register()` → (select) → `process()` lặp lại → `deselect()`. |
| **Không có `int`, `String`, `float`, `long`, đa luồng, thu gom rác** | Java Card chỉ chắc chắn có `byte`, `short`, `boolean`, mảng 1 chiều. Vì vậy phải ép kiểu `(short)` khi cộng offset. |
| **Cấp phát trong constructor** | EEPROM không thu hồi được → mọi `new` đều làm ở `private smart_card()`, không `new` trong `process()`. |
| **Big-endian** | Số nhiều byte ghi byte cao trước (năm 2026 → `07 EA`). |

### 3.4 Bảo mật & mật mã
| Thuật ngữ | Giải thích |
|---|---|
| **PIN / OwnerPIN** | Mã định danh cá nhân. Lớp `OwnerPIN` của Java Card tự đếm lần sai, tự khóa, cờ "đã xác thực" tự xóa khi reset. |
| **Mã hóa đối xứng (AES)** | Một khóa duy nhất để mã hóa và giải mã. |
| **AES-128** | Khóa 128 bit (16 byte), khối 128 bit (16 byte). |
| **CBC (Cipher Block Chaining)** | Chế độ mã hóa nối khối: mỗi khối rõ XOR với khối mã trước rồi mới mã hóa → cùng nội dung cho ra bản mã khác nhau. |
| **ECB** | Mỗi khối mã hóa độc lập → khối giống nhau cho bản mã giống nhau, lộ quy luật. **Không dùng.** |
| **IV (Initialization Vector)** | Giá trị khởi đầu ngẫu nhiên 16 byte cho CBC. Không bí mật, lưu cạnh bản mã. |
| **NOPAD / Padding** | Không tự đệm. Hồ sơ 77 byte được đệm `00` lên 80 byte (5 khối × 16). |
| **Mã hóa bất đối xứng (RSA)** | Cặp khóa: **khóa riêng** (private, ở trong thẻ) và **khóa công khai** (public, đưa cho quầy). |
| **RSA-2048** | Modulus 2048 bit = 256 byte. Exponent công khai `65537` (3 byte `01 00 01`). |
| **Chữ ký số** | Ký bằng khóa riêng, kiểm bằng khóa công khai → chứng minh người ký giữ khóa riêng. |
| **SHA-256** | Hàm băm 256 bit (32 byte). Mình ký **bản băm** chứ không ký thẳng dữ liệu. |
| **PKCS#1 v1.5** | Chuẩn định dạng khối đem đi ký RSA: `00 01 FF…FF 00 <DigestInfo> <hash>`. |
| **DigestInfo** | Tiền tố cố định báo "đây là SHA-256" (19 byte) đặt trước hash. |
| **Nonce** | Số ngẫu nhiên dùng một lần (32 byte) do quầy sinh; chống dùng lại chữ ký cũ. |
| **Challenge–response** | Quầy gửi thử thách (nonce) → thẻ ký → quầy kiểm. |
| **Replay attack** | Phát lại chữ ký/lệnh cũ. Nonce mới mỗi lần nên vô hiệu. |
| **Relay attack** | Chuyển tiếp liên lạc tới một thẻ thật ở nơi khác. RSA ở đây **không** chống. |
| **MAC / HMAC / CMAC** | Mã xác thực thông điệp, bảo đảm **toàn vẹn** (không bị sửa). Đồ án **chưa có**. |
| **AEAD / GCM** | Chế độ mã hóa kèm xác thực toàn vẹn. Hướng phát triển. |
| **Secure messaging** | Mã hóa + MAC cho kênh APDU. Đồ án **chưa có** (PIN đi rõ). |
| **Tính bí mật / toàn vẹn / xác thực** | Ba mục tiêu: AES lo *bí mật*, RSA lo *xác thực thẻ*, *toàn vẹn* chưa làm. |
| **Trust store** | Danh sách (mã thẻ → khóa công khai) quầy tin cậy, đăng ký lúc phát hành. |
| **Domain tag (`MBOXAUTH`)** | Tiền tố gắn vào dữ liệu trước khi băm để chữ ký này chỉ dùng cho việc xác thực của hệ thống. |

---

## 4. Dữ liệu và các quy tắc cần nhớ

**Hồ sơ trên thẻ — 77 byte bản rõ**
| Offset | Dài | Nội dung |
|---|---|---|
| 0 | 8 | Mã thẻ ASCII (ví dụ `MB000123`) |
| 8 | 1 | Độ dài tên |
| 9 | 48 | Họ tên UTF-8 (đệm 00) — khoảng 25 ký tự tiếng Việt có dấu |
| 57 | 1 | Độ dài SĐT |
| 58 | 15 | SĐT ASCII |
| 73 | 4 | Ngày đăng ký: năm (2 byte) + tháng + ngày |

**EEPROM lưu:** IV (16) + ciphertext (80) + khóa AES + khóa RSA + bộ đếm PIN + trạng thái thẻ. **Không có bản rõ.**
**RAM lưu:** bản rõ hồ sơ, khối đang ký RSA, cờ "vừa phát hành trong phiên này". Xóa sau khi dùng.

**Vòng đời thẻ:** `BLANK` --INIT_CARD (1 lần)--> `ISSUED`. PIN có thể bị khóa nhưng thẻ vẫn là ISSUED (chưa có lệnh mở khóa).

**Các lệnh APDU (CLA 0x80):**
| INS | Lệnh | Cần PIN? |
|---|---|---|
| 10 | INIT_CARD (phát hành) | Không (chỉ khi thẻ trống, một lần) |
| 11 | GET_INFO (đọc hồ sơ) | **Có** |
| 12 | UPDATE_INFO (sửa tên, SĐT) | **Có** |
| 13 | GET_CARD_ID | Không |
| 14 | GET_ENCRYPTED_DATA (chỉ bản demo) | Không |
| 20 | VERIFY_PIN | – |
| 21 | CHANGE_PIN | Cần PIN cũ |
| 22 | GET_PIN_TRIES | Không |
| 70 | GENERATE_RSA_KEY | Không (một lần, ngay sau INIT_CARD trong cùng phiên) |
| 71 | GET_PUBLIC_KEY (P1=0 modulus, P1=1 exponent) | Không |
| 72 | SIGN_CHALLENGE | Không |

---

## 5. Luồng chính (nói được bằng lời, vẽ được lên bảng)

**5.1 Phát hành thẻ**
1. Quầy nhập mã thẻ, họ tên, SĐT, PIN → host kiểm tra hợp lệ, kiểm tra mã thẻ chưa dùng.
2. Gửi `INIT_CARD` (PIN + hồ sơ 77 byte). Thẻ: sinh **khóa AES ngẫu nhiên**, mã hóa hồ sơ với IV ngẫu nhiên, ghi **IV + ciphertext + PIN + trạng thái ISSUED trong một giao dịch nguyên tử**.
3. Gửi `GENERATE_RSA_KEY` → thẻ sinh cặp khóa RSA-2048 (khóa riêng không ra khỏi thẻ).
4. Host đọc khóa công khai (`GET_PUBLIC_KEY` 2 lần) và **đăng ký vào trust store (MySQL/file) ngay trong phiên phát hành**.

**5.2 Xác thực PIN + đọc hồ sơ**
`VERIFY_PIN` → `9000` (đúng) / `63Cx` (sai) / `6983` (khóa) → nếu đúng thì `GET_INFO`: thẻ giải mã vào RAM, trả 77 byte, xóa RAM.

**5.3 Xác thực thẻ thật (RSA)**
1. Host `GET_CARD_ID` (không cần PIN) → tra khóa công khai **đã đăng ký** của mã thẻ đó.
2. Host sinh nonce 32 byte → `SIGN_CHALLENGE`.
3. Thẻ ký `SHA-256("MBOXAUTH" ‖ nonce)` bằng khóa riêng (PKCS#1 v1.5).
4. Host kiểm bằng `SHA256withRSA` + khóa công khai đã đăng ký → hợp lệ / từ chối.

**5.4 Mã hóa hồ sơ (AES-CBC)**
Ghi: `rõ (80 byte đã đệm) → AES-CBC(khóa thẻ, IV mới) → IV‖ciphertext → EEPROM`. Đọc: ngược lại, bản rõ chỉ nằm ở RAM.

---

## 6. Vì sao thiết kế như vậy (câu "vì sao" cô thích hỏi)

| Quyết định | Lý do |
|---|---|
| Dùng `OwnerPIN` thay vì tự so mảng | JCRE tự đếm lần sai, tự khóa, lưu bộ đếm bền vững; tự làm thì dễ bị rút thẻ để thử miễn phí hoặc quên cập nhật bộ đếm. |
| Khóa AES **ngẫu nhiên trên thẻ**, không dẫn xuất từ PIN | PIN chỉ 10⁶ khả năng → khóa suy ra từ PIN dễ bị dò. Khóa ngẫu nhiên thì đổi PIN không phải mã hóa lại. PIN chỉ **cấp quyền** truy cập. |
| CBC + IV ngẫu nhiên | Cùng dữ liệu ghi hai lần ra bản mã khác nhau; không lộ quy luật như ECB. |
| NOPAD + tự đệm 00 lên 80 byte | API 2.2.2 dùng được NOPAD; hồ sơ **luôn 77 byte cố định** nên đệm 00 không gây mơ hồ. |
| RSA chỉ để **xác thực thẻ** | Chứng minh thẻ giữ khóa riêng đã đăng ký → chống thẻ giả. Không mã hóa kênh. |
| Phải có nonce | Mỗi lần thử thách khác nhau → chữ ký cũ vô dụng (chống replay). |
| Quầy dùng khóa công khai **đã đăng ký**, không lấy từ thẻ lúc xác thực | Thẻ giả sẽ đưa khóa của chính nó và luôn "hợp lệ". |
| Tự dựng khối PKCS#1 trên thẻ | Java Card 2.2.2 không có `Signature` kiểu SHA256withRSA; chỉ có `MessageDigest` SHA-256 + `Cipher` RSA NOPAD. Host vẫn kiểm bằng chuẩn `SHA256withRSA`. |
| Tiền tố `MBOXAUTH` | Gắn chữ ký với mục đích xác thực, không bị tái dùng cho việc khác. |
| Giao dịch nguyên tử khi ghi | IV và ciphertext phải đổi cùng nhau; mất điện giữa chừng mà chỉ đổi một → không giải mã được. |
| Cấp phát bộ nhớ trong constructor | EEPROM không có thu gom rác. |
| Bản rõ ở transient, xóa sau dùng | EEPROM bị đọc lén cũng không thấy bản rõ; RAM tự mất khi reset. |
| INS `0x14` thay vì `0x60` | Trên T=0, byte `6x`/`9x` là byte thủ tục, cấm làm INS (simulator trả `6F00`). |
| Java Card **2.2.2**, không phải 2.2.1 | 2.2.1 không có AES. |
| Khóa công khai đọc 2 lần | Modulus 256 + exponent vượt giới hạn 1 APDU ngắn. |
| Lưu danh bạ + trust store trong MySQL | Tra cứu khách khi không có thẻ; thẻ vẫn là nguồn gốc của hồ sơ. DB **không** lưu PIN, khóa AES, khóa riêng RSA. |
| `DEBUG_BUILD` | Lệnh 0x14 chỉ để demo cho cô xem bản mã; bản cuối đặt `false`. |

---

## 7. Câu hỏi cô có thể hỏi (kèm gợi ý trả lời)

### A. Tổng quan
1. **Thẻ thông minh khác thẻ từ chỗ nào?** Thẻ thông minh có vi xử lý tự tính toán, kiểm soát truy cập, mã hóa trong chip; thẻ từ chỉ lưu dữ liệu, ai đọc cũng được.
2. **Vì sao chọn lưu dữ liệu trên thẻ thay vì chỉ lưu DB?** Thẻ là vật mang danh tính + bảo vệ bằng PIN; dữ liệu đi cùng khách, có thể dùng offline. DB giữ bản sao để tra cứu/báo cáo.
3. **Đồ án chạy trên thẻ thật không?** Chạy trên **simulator JCIDE** qua PC/SC, chưa thử thẻ vật lý. Cần nói rõ.
4. **Vì sao có cả host và applet? Mỗi bên làm gì?** Applet giữ bí mật và quyết định quyền (PIN, khóa, mã hóa). Host lo giao diện, lưu trữ, nghiệp vụ.
5. **Luồng của một lệnh từ nút bấm tới thẻ?** UI → `CardService` → `ApduCommands` tạo APDU → `PcscTransport.transmit` → JCRE gọi `process()` → applet xử lý → trả `Data + SW`.

### B. APDU
6. **Cấu trúc APDU lệnh / phản hồi?** `CLA INS P1 P2 Lc Data Le` / `Data SW1 SW2`.
7. **Cho ví dụ một APDU.** `80 20 00 00 06 31 32 33 34 35 36` = VERIFY_PIN với PIN `123456`; thành công trả `90 00`.
8. **`63C2` nghĩa là gì?** PIN sai, còn 2 lần thử. `6983` = đã khóa; `6982` = chưa xác thực.
9. **Vì sao không dùng INS `0x60`?** T=0: `6x/9x` là byte thủ tục.
10. **Vì sao đọc khóa công khai hai lần?** Giới hạn dữ liệu của một APDU ngắn.

### C. PIN
11. **PIN lưu thế nào, có lưu rõ không?** `OwnerPIN` do JCRE quản lý, host không lưu PIN; DB cũng không lưu.
12. **Nhập sai 3 lần thì sao? Mở khóa thế nào?** Khóa (`6983`). Hiện **chưa có lệnh mở khóa**; hướng phát triển: mở khóa bằng quyền quản trị trên thẻ. Phát hành lại cũng **không** được vì INIT_CARD chỉ chạy khi thẻ trống.
13. **Rút thẻ giữa chừng khi đang nhập PIN?** Cờ "đã xác thực" là transient, tự mất → phải nhập lại. Bộ đếm sai đã ghi bền nên không "thử miễn phí" bằng cách rút thẻ.
14. **Đổi PIN có an toàn không?** Cần PIN cũ (sai cũng bị trừ lượt), sau khi đổi phải xác thực lại.
15. **Vì sao PIN 6 số, 3 lần?** Xác suất đoán trúng 3/10⁶ = 0,0003%. Cân bằng giữa dễ nhớ và an toàn.

### D. AES
16. **Khóa AES ở đâu, ai sinh, có ra khỏi thẻ không?** Sinh ngẫu nhiên trên thẻ lúc phát hành, nằm trong đối tượng `AESKey`, **không có lệnh nào đọc khóa**.
17. **Vì sao ghi cùng dữ liệu hai lần ra bản mã khác?** IV ngẫu nhiên mới mỗi lần ghi (test đã kiểm).
18. **Vì sao 80 byte?** AES làm việc theo khối 16 byte; 77 → đệm lên 80 (5 khối).
19. **CBC có chống sửa dữ liệu không?** **Không.** CBC chỉ bảo mật, không bảo toàn vẹn. Cần MAC/GCM — chưa làm.
20. **PIN có tham gia mã hóa không?** Không. PIN chỉ mở quyền, không phải khóa.
21. **ECB và CBC khác nhau?** ECB: khối giống → bản mã giống. CBC: XOR với khối trước + IV nên không lộ mẫu.

### E. RSA
22. **RSA dùng làm gì? Không làm gì?** Xác thực thẻ thật/giả. **Không** mã hóa kênh, **không** chống relay.
23. **Quy trình xác thực?** Nonce → thẻ ký → host kiểm bằng khóa công khai đã đăng ký.
24. **Vì sao cần nonce?** Chống replay: chữ ký của lần trước không hợp lệ với nonce mới (test đã kiểm).
25. **Thẻ giả làm sao bị phát hiện?** Không có khóa riêng tương ứng với khóa công khai đã đăng ký → chữ ký sai. UI có nút "Thử thẻ giả" lật 1 bit chữ ký.
26. **Khóa riêng nằm đâu?** Trong thẻ, không lệnh nào xuất.
27. **Vì sao ký bản băm SHA-256 mà không ký thẳng dữ liệu?** RSA chỉ xử lý được khối ≤ kích thước khóa; băm cho độ dài cố định và an toàn hơn.
28. **PKCS#1 v1.5 là gì?** Cách đệm khối trước khi ký: `00 01 FF…FF 00 DigestInfo hash` (với RSA-2048: 202 byte FF).
29. **Khác biệt mã hóa đối xứng và bất đối xứng?** Đối xứng: 1 khóa, nhanh, dùng cho dữ liệu; bất đối xứng: cặp khóa, chậm, dùng cho ký/trao khóa. Vì vậy AES mã hóa dữ liệu, RSA chỉ ký thử thách nhỏ.

### F. Bộ nhớ & Java Card
30. **EEPROM khác RAM?** EEPROM bền, chậm, ghi hạn chế; RAM tạm, nhanh, mất khi reset.
31. **Dữ liệu nào ở đâu?** EEPROM: IV, ciphertext, khóa, trạng thái, bộ đếm PIN. RAM: bản rõ, khối ký, cờ phiên.
32. **Vì sao không dùng `int`?** Java Card không bắt buộc hỗ trợ; dùng `short`/`byte` và ép kiểu.
33. **Vì sao không `new` trong `process()`?** Không có thu hồi bộ nhớ EEPROM → cấp phát hết ở constructor.
34. **Giao dịch nguyên tử để làm gì ở đây?** Ghi IV + ciphertext + PIN + trạng thái cùng lúc, tránh trạng thái nửa vời khi mất điện.
35. **Vòng đời applet?** `install → register → select → process (lặp) → deselect`.
36. **Applet có lỗi thì sao?** Ném `ISOException` với SW tương ứng; JCRE trả SW đó cho host.

### G. Host & CSDL
37. **Host giao tiếp thẻ thế nào?** `javax.smartcardio` (PC/SC) tới đầu đọc ảo của JCIDE.
38. **Vì sao có `CardTransport` là interface?** Tách tầng giao tiếp; có thể thay bằng giả lập/đầu đọc thật mà không sửa nghiệp vụ.
39. **DB lưu gì, không lưu gì?** Lưu `cards` (mã thẻ, khóa công khai) và `members` (họ tên, SĐT, ngày đăng ký). **Không** lưu PIN, khóa AES, khóa riêng.
40. **Vì sao dùng `PreparedStatement`?** Chống SQL injection.
41. **Nếu DB và thẻ có dữ liệu khác nhau?** Thẻ là nguồn gốc của hồ sơ; DB chỉ là bản sao tra cứu.
42. **Nhật ký APDU có lộ PIN không?** Không, PIN bị che bằng `**` khi hiển thị.

### H. Kiểm thử
43. **Em kiểm thử thế nào?** `CardFlowTest`: 42 ca trên simulator JCIDE thật qua PC/SC: phát hành, không phát hành lại, PIN đúng/sai/khóa, đổi PIN, tiếng Việt, mất xác thực khi chọn lại applet, AES (IV khác, không lộ bản rõ), RSA (đúng/sửa chữ ký/replay/khóa sai/thẻ chưa đăng ký).
44. **Có lỗi gì khi test?** Một lần ngay sau restart simulator bị `SCARD_E_PROTO_MISMATCH`, chạy lại thì đạt, chưa rõ nguyên nhân. (Nên nói thật nếu bị hỏi.)

---

## 8. Câu hỏi hóc búa — "tấn công thử" (cô hay hỏi để thử độ hiểu)

| Câu hỏi | Trả lời thẳng |
|---|---|
| Nghe lén đường APDU thì sao? | Thấy PIN và hồ sơ ở dạng rõ vì **chưa có secure messaging**. Hướng phát triển: kênh bảo mật (SCP02/03) hoặc MAC + mã hóa kênh. |
| Ai cầm thẻ trống cũng INIT_CARD được? | Đúng, chưa có xác thực quản trị lúc phát hành. Chấp nhận trong phạm vi môn học; cải thiện: khóa phát hành (issuer key). |
| Kẻ ghi được EEPROM sửa ciphertext? | Không bị phát hiện vì **không có MAC**. Cải thiện: HMAC/CMAC hoặc AES-GCM. |
| Sửa file/bảng khóa tin cậy trên máy quầy thì sao? | Có thể đăng ký khóa của thẻ giả. Cần bảo vệ máy quầy/DB (phân quyền, ký danh sách tin cậy). |
| GET_CARD_ID không cần PIN → lộ mã thẻ? | Đúng, đánh đổi có chủ ý: quầy cần mã thẻ để chọn khóa công khai **trước** khi khách nhập PIN. Mã thẻ không bí mật. |
| Tấn công relay? | RSA không chống. Cần giới hạn thời gian/khoảng cách hoặc kênh gắn với phiên. |
| Nếu quên sinh RSA khi phát hành thì sao? | `GENERATE_RSA_KEY` chỉ chạy trong **cùng phiên** với INIT_CARD (cờ transient) và đúng một lần → bỏ lỡ thì thẻ không có RSA nữa (giới hạn đã biết, đổi lại không ai sinh lại khóa để đánh tráo). |
| Thẻ bị khóa PIN thì làm gì? | Hiện chưa có đường mở khóa; thiết kế dự kiến: mở khóa bằng quyền quản trị trên thẻ. |
| Vì sao không băm PIN? | `OwnerPIN` lưu và so sánh bên trong JCRE; PIN không rời thẻ ở dạng đọc được qua lệnh nào. |
| Tấn công kênh bên (side-channel) / lấy khóa vật lý? | Ngoài phạm vi; thẻ thật có biện pháp chống, simulator thì không có ý nghĩa. |
| Chạy trên simulator, vậy có chứng minh an toàn trên thẻ thật? | Không. Mới chứng minh logic và API đúng; chưa đo hiệu năng/độ bền ghi EEPROM trên thẻ thật. |

---

## 9. Điểm mạnh nên chủ động nêu (ghi điểm)
- **Tách lớp rõ ràng:** UI → Service → Transport → APDU; một lớp duy nhất tạo APDU.
- **Mã nguồn có chủ đích bảo mật:** không xuất khóa, không bản rõ trong EEPROM, kiểm tra Lc/P1/P2/dữ liệu từng lệnh, giao dịch nguyên tử.
- **Có bằng chứng:** 42 test tự động trên simulator thật, log lưu trong `docs/evidence/`.
- **Nói rõ giới hạn:** không MAC, không secure messaging, simulator, phần ví/thanh toán chưa làm.
- **Nhật ký APDU trên UI**: chỉ được từng lệnh, hex, status word và ý nghĩa tiếng Việt khi demo.
- **Phát hiện kỹ thuật thật:** INS `6x` bị cấm trên T=0; 2.2.1 không có AES; chọn 2.2.2.

---

## 10. Kịch bản nói khi demo (≈ 8–10 phút)
Chuẩn bị: `scripts\reset-demo.bat` → F5 trong JCIDE (simulator chạy, bật *use port / PC/SC*) → (nếu dùng MySQL) `docker compose up -d` → `scripts\build.bat run`.

1. **Kết nối thẻ** → "Thẻ trống"; chỉ log `SELECT`, `GET_PIN_TRIES`.
2. **Phát hành** (PIN 123456) → log `INIT_CARD` (PIN che `**`), `GENERATE_RSA_KEY`, `GET_PUBLIC_KEY`. Nói: "khóa AES, RSA sinh ngay trên thẻ".
3. **Đọc hồ sơ khi chưa nhập PIN** → `6982`. Nói: "thẻ tự từ chối".
4. **PIN sai một lần rồi đúng** → `63C2`, rồi `9000`. Nói: "OwnerPIN giữ bộ đếm".
5. **Đọc/sửa hồ sơ** tiếng Việt.
6. **Bảo mật thẻ → đọc dữ liệu mã hóa**, sửa lại cùng nội dung, đọc lại → IV + ciphertext đổi. Nói: "EEPROM không có bản rõ".
7. **Xác thực thẻ** → hợp lệ; **Thử thẻ giả** → từ chối. Nói: "nonce mỗi lần khác nhau".
8. **Đổi PIN** → phải xác thực lại.
9. **Sai PIN 3 lần** → `6983`, PIN đúng cũng bị từ chối. Nói: "thẻ đã khóa".

---

## 11. Danh sách tự kiểm tra trước ngày bảo vệ
- [ ] Nói trơn "tóm tắt 30 giây" (mục 1).
- [ ] Vẽ được sơ đồ: UI → CardService → ApduCommands → PC/SC → applet.
- [ ] Viết được cấu trúc APDU và giải thích 1 lệnh cụ thể (VERIFY_PIN).
- [ ] Thuộc các SW: 9000, 63Cx, 6983, 6982, 6985, 6700.
- [ ] Giải thích được AES-CBC + IV + vì sao 80 byte.
- [ ] Giải thích được RSA challenge–response + nonce + vì sao dùng khóa đã đăng ký.
- [ ] Phân biệt EEPROM / RAM, kể ra dữ liệu nào nằm đâu.
- [ ] Nêu được ít nhất 4 giới hạn: không MAC, PIN đi rõ, simulator, phần ví chưa làm.
- [ ] Tự demo được 9 bước ở mục 10 không nhìn tài liệu, và biết cách reset lại.
- [ ] Mở `smart_card.java`, chỉ được: constructor (cấp phát), `process` (switch INS), `initCard`, `signChallenge`.
- [ ] Làm thử một sửa nhỏ (ví dụ đổi số lần thử PIN từ 3 thành 5, build, chạy test) để chứng tỏ hiểu code.
- [ ] Chuẩn bị ảnh chụp + video demo dự phòng nếu JCIDE lỗi lúc bảo vệ.
