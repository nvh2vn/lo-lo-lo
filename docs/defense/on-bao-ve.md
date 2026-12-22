# Ôn bảo vệ đồ án — Thẻ thành viên Music Box (Java Card)
> Đọc để hiểu và trả lời. Sâu về mật mã: `nguoi2-mat-ma.md`. Câu hỏi ngắn: `qa.md`. Các bước demo: `demo-script.md`.

---

## 1. Tóm tắt trong 30 giây (học thuộc)
> "Nhóm em làm **thẻ thành viên kiêm ví trả trước cho quán Music Box** bằng **Java Card**. Thẻ giữ hồ sơ, số dư, điểm, được bảo vệ bằng **PIN 6 số, sai 3 lần thì khóa**. Có **ba loại khóa**: cặp **RSA** sinh trên thẻ để mã hóa trao đổi với máy và chứng minh thẻ thật; khóa **AES** ngẫu nhiên để mã hóa dữ liệu; và khóa **sinh từ PIN** để mã hóa chính khóa AES đó. Phần mềm quầy viết bằng **Java Swing + MySQL**: phát hành thẻ, nạp tiền, mở phòng, tính tiền theo giờ, tích điểm, xử lý thẻ mất, báo cáo. Chạy trên **simulator**, thao tác được **nhiều thẻ cùng lúc**."

Kiến trúc: `Giao diện → ShopService → CardService → SecureChannel → CardTransport → thẻ`.

---

## 2. Đã làm gì, còn giới hạn gì
**Đã làm và đã test:** phát hành; PIN, PUK, mở khóa bằng ảnh; ba loại khóa; kênh mã hóa; ví, nạp, thanh toán, biên nhận; phòng và phiên hát; điểm, hạng, phòng VIP; báo mất, thu hồi, cấp lại; báo cáo, nhật ký; bài hát yêu thích; nhiều thẻ.

**Test:** 117 kiểm tra trên thẻ giả lập, 53 kiểm tra nghiệp vụ với MySQL và 3 thẻ, cùng các bài test quy tắc, tài khoản, ảnh, database. Log: `docs/evidence/test-2026-12-22.log`.

**Chưa làm / giới hạn:** chưa chạy trên thẻ vật lý; các điểm ở `docs/spec.md` mục 9.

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
| **Reader / đầu đọc** | Thiết bị nối thẻ với máy tính. Thẻ giả lập nối thẳng qua cổng TCP nên không cần đầu đọc; JCIDE cũng có đầu đọc ảo PC/SC. |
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
| **CLA** | Lớp lệnh. Đồ án dùng `0x80` (lệnh thường) và `0x84` (lệnh qua kênh mã hóa). |
| **INS** | Mã lệnh (ví dụ `0x20` = VERIFY_PIN). |
| **P1, P2** | Tham số; đồ án đều 0, riêng GET_PUBLIC_KEY và OPEN_CHANNEL dùng P1 = 0/1. |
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
| `6986` | Phải đổi PIN mặc định trước |
| `6987` / `6988` | Chưa mở kênh mã hóa / MAC của kênh sai |
| `6A90` / `6A91` | Không đủ số dư / mã xác thực nạp tiền sai |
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
| **NOPAD / Padding** | Không tự đệm. Hồ sơ 69 byte được đệm `00` lên 80 byte (5 khối × 16). |
| **Mã hóa bất đối xứng (RSA)** | Cặp khóa: **khóa riêng** (private, ở trong thẻ) và **khóa công khai** (public, đưa cho quầy). |
| **RSA-2048** | Modulus 2048 bit = 256 byte. Exponent công khai `65537` (3 byte `01 00 01`). |
| **Chữ ký số** | Ký bằng khóa riêng, kiểm bằng khóa công khai → chứng minh người ký giữ khóa riêng. |
| **SHA-256** | Hàm băm 256 bit (32 byte). Mình ký **bản băm** chứ không ký thẳng dữ liệu. |
| **PKCS#1 v1.5** | Chuẩn định dạng khối đem đi ký RSA: `00 01 FF…FF 00 <DigestInfo> <hash>`. |
| **DigestInfo** | Tiền tố cố định báo "đây là SHA-256" (19 byte) đặt trước hash. |
| **Nonce** | Số ngẫu nhiên dùng một lần (32 byte) do quầy sinh; chống dùng lại chữ ký cũ. |
| **Challenge–response** | Quầy gửi thử thách (nonce) → thẻ ký → quầy kiểm. |
| **Replay attack** | Phát lại chữ ký/lệnh cũ. Nonce mới mỗi lần nên vô hiệu. |
| **Relay attack** | Chuyển tiếp liên lạc tới một thẻ thật ở nơi khác. Đồ án **không** chống. |
| **MAC / HMAC / CMAC** | Mã xác thực thông điệp, bảo đảm **toàn vẹn** (không bị sửa). Đồ án dùng HMAC-SHA256 cho kênh và cho lệnh nạp tiền. |
| **AEAD / GCM** | Chế độ mã hóa kèm xác thực toàn vẹn. Hướng phát triển. |
| **Secure messaging** | Mã hóa + MAC cho kênh APDU. Đồ án **có**, tự thiết kế theo ý tưởng này. |
| **Tính bí mật / toàn vẹn / xác thực** | Ba mục tiêu: AES lo *bí mật*, RSA lo *xác thực thẻ*, HMAC lo *toàn vẹn* trên đường truyền. |
| **Trust store** | Danh sách (mã thẻ → khóa công khai) quầy tin cậy, đăng ký lúc phát hành. |
| **Domain tag (`MBOXAUTH`)** | Tiền tố gắn vào dữ liệu trước khi băm để chữ ký này chỉ dùng cho việc xác thực của hệ thống. |
| **DEK / KEK** | DEK: khóa mã hóa dữ liệu. KEK: khóa dùng để mã hóa (bọc) DEK. |
| **KDF** | Hàm dẫn xuất khóa: biến PIN thành khóa. Ở đây là SHA-256 lặp 500 vòng có salt. |
| **Salt** | Số ngẫu nhiên trộn vào PIN trước khi băm để hai thẻ cùng PIN có khóa khác nhau. |
| **Khóa phiên** | Khóa chỉ dùng cho một lần cắm thẻ. |
| **PUK** | Mã 8 số của quản trị để mở khóa PIN. |

---

## 4. Con số cần nhớ
| Mục | Giá trị |
|---|---|
| Mã thẻ | 15 ký tự: `HN01` + ngày cấp + thứ tự + số kiểm tra |
| PIN / PUK | 6 số, 3 lần / 8 số, 5 lần |
| Hồ sơ | 69 byte, đệm thành 80 để mã hóa |
| RSA / AES / KDF | 2048 bit / 128 bit / 500 vòng SHA-256 |
| Ví | Số dư 4 byte, tối đa 10.000.000đ; mỗi lần 1.000–5.000.000đ |
| Nhật ký trên thẻ | 10 giao dịch × 16 byte |
| Tính tiền | Theo phút, tối thiểu 30 phút, tròn lên 1.000đ |
| Điểm | 10.000đ = 1 điểm; Bạc 100, Vàng 500, Bạch kim 1.000; giảm 5 / 10 / 15% |

---

## 5. Các luồng phải nói được bằng lời
1. **Phát hành:** thẻ sinh RSA → máy lấy khóa công khai, mở kênh → gửi hồ sơ, PUK, khóa nạp tiền (đã mã hóa) → thẻ sinh DEK, bọc bằng PIN mặc định và PUK → máy lưu mã thẻ, khóa công khai vào DB.
2. **Nhập PIN:** thẻ kiểm PIN → tính KEK → mở DEK vào RAM.
3. **Xác thực thẻ:** máy gửi số ngẫu nhiên → thẻ ký → máy kiểm bằng khóa đã đăng ký.
4. **Thanh toán:** chốt giờ → tính tiền → DB ghi PENDING → thẻ trừ tiền → DB ghi DONE → thẻ ký biên nhận.
5. **Quên PIN:** quản trị đối chiếu ảnh, nhập mật khẩu → PUK mở DEK → PIN về mặc định → khách đổi.
6. **Mất thẻ:** báo mất → phát hành thẻ mới → chuyển số dư, điểm theo DB, một lần duy nhất.

---

## 6. Vì sao thiết kế như vậy
| Quyết định | Lý do |
|---|---|
| Hai lớp khóa DEK và KEK | Đổi PIN chỉ bọc lại 16 byte; quên PIN vẫn cứu được dữ liệu bằng bản bọc PUK |
| RSA trao khóa, AES mã hóa dữ liệu | RSA chậm và chỉ mã hóa gói nhỏ; HTTPS cũng làm vậy |
| Có MAC và số đếm trên kênh | Mã hóa không chống sửa và gửi lại |
| Mã thẻ để rõ | Phải biết mã để tra khóa công khai trước khi nhập PIN |
| Nạp tiền cần mã xác thực riêng | PIN là của khách; nếu chỉ cần PIN thì khách tự nạp được |
| Số thứ tự giao dịch | Không trừ hoặc nạp hai lần |
| Ghi PENDING trước | Mất kết nối vẫn đối soát được |
| Cấp phát bộ nhớ trong constructor | EEPROM không có thu gom rác |
| `OwnerPIN` | JCRE lo đếm lần sai và khóa |

---

## 7. Câu hỏi hóc búa
| Câu hỏi | Trả lời thẳng |
|---|---|
| Nghe lén APDU thì thấy gì? | Mã thẻ và bản mã. PIN, hồ sơ, tiền đều qua kênh mã hóa |
| Đứng giữa sửa dữ liệu? | MAC sai, thẻ đóng kênh. Chỉ sửa được mã báo lỗi vì phản hồi đó không có MAC |
| Chép EEPROM thì sao? | Dữ liệu và khóa AES đều bị mã hóa, nhưng PIN 6 số dò ngoại tuyến được. Thẻ thật có phần cứng chống đọc |
| Nhân viên gian lận? | Không mở khóa thẻ, không xem PUK, không chuyển số dư; mọi thao tác nạp tiền có nhật ký |
| Sửa DB để nâng số dư? | Số dư thật nằm trên thẻ. Nhưng số dư thẻ mất lấy từ DB, nên DB phải được bảo vệ |
| Relay? | Không chống |
| Simulator có chứng minh được thẻ thật an toàn? | Không, chỉ chứng minh logic đúng |

---

## 8. Tự kiểm tra trước ngày bảo vệ
- [ ] Nói trơn mục 1 và kể ba loại khóa.
- [ ] Vẽ sơ đồ khóa và sơ đồ kênh.
- [ ] Thuộc `9000`, `63Cx`, `6982`, `6983`, `6987`, `6988`, `6A90`.
- [ ] Nói được 6 luồng ở mục 5.
- [ ] Nêu được 4 giới hạn.
- [ ] Demo trọn `demo-script.md` dưới 10 phút, biết cách làm lại từ đầu.
- [ ] Làm ít nhất 3 bài trong `bai-thuc-hanh.md`.
- [ ] Có video demo dự phòng.
