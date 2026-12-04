# Đặc tả hệ thống thẻ thông minh Music Box

## 1. Ý tưởng chung
Music Box (karaoke mini) phát cho mỗi khách một **thẻ thành viên Java Card**. Thẻ là "ví + chứng minh thư" của khách:
- Giữ hồ sơ (mã thẻ, họ tên, SĐT, hạng) và số dư trả trước **ngay trên thẻ**, được bảo vệ bằng PIN.
- Mỗi lần dùng phòng, quầy kiểm tra thẻ là thật (RSA), khách nhập PIN, hệ thống ghi giờ vào/ra, tính tiền và trừ vào thẻ.
- Phần mềm quản lý trên máy tính của quầy lưu CSDL khách, phòng, giao dịch và xuất báo cáo doanh thu.

Hai nửa của hệ thống:
| Nửa | Công nghệ | Làm gì |
|---|---|---|
| Thẻ (applet) | Java Card 2.2.2, chạy trên simulator JCIDE | PIN, hồ sơ, (sau này) mã hóa AES, ký RSA, số dư, lịch sử |
| Phần mềm quản lý | Java 17 Swing + PC/SC (`javax.smartcardio`) | Giao diện nhân viên, gửi APDU, CSDL, báo cáo |

Kiến trúc: `UI (Swing) -> CardService (nghiệp vụ) -> CardTransport (PC/SC) -> APDU -> applet`. Mọi APDU do `ApduCommands` tạo.

## 2. Chức năng đầy đủ (theo đề bài)
| # | Chức năng | Nơi thực hiện | Giai đoạn |
|---|---|---|---|
| 1 | Xác thực khách bằng PIN 6 số, sai quá 3 lần thì khóa | Thẻ | **P1** |
| 2 | Lưu mã thẻ, họ tên, SĐT, ngày đăng ký, hạng | Thẻ (P1: chưa có hạng) | **P1**, hạng ở P7 |
| 3 | Số dư: nạp tiền, thanh toán | Thẻ + CSDL | P6 |
| 4 | Giờ vào/ra phòng, tính tiền theo thời lượng | Phần mềm + thẻ | P6 |
| 5 | Lịch sử giao dịch gần nhất | Thẻ + CSDL | P6 |
| 6 | Tích điểm, nâng hạng, ưu đãi | Thẻ + phần mềm | P7 (mở rộng) |
| 7 | Quyền loại phòng (thường/VIP) theo hạng | Phần mềm | P7 |
| 8 | Khóa/thu hồi thẻ mất hoặc vi phạm | Thẻ + CSDL | P7 |
| 9 | AES bảo vệ dữ liệu trên thẻ | Thẻ | P2 |
| 10 | RSA chống thẻ giả | Thẻ + phần mềm | P3 |
| 11 | Quản lý phòng, khách, thanh toán, báo cáo doanh thu | Phần mềm | P5–P7 |

## 3. Phạm vi đã làm (P0–P3)
Giao diện desktop, mô tả chức năng (tài liệu này), tạo/đổi/kiểm tra PIN có giới hạn nhập sai, lưu hồ sơ lên thẻ, mã hóa AES, xác thực thẻ RSA.

## 4. Vòng đời thẻ
`BLANK` --INIT_CARD (một lần)--> `ISSUED`. Trong ISSUED, PIN có thể ở trạng thái **khóa** (hết 3 lần thử). P1 chưa có lệnh mở khóa: thẻ khóa phải do quầy xử lý bằng chức năng quản trị ở P7 (hiện tại: phát hành thẻ mới).

## 5. Dữ liệu hồ sơ trên thẻ (77 byte bản rõ; EEPROM chỉ lưu IV + ciphertext)
| Offset | Dài | Nội dung |
|---|---|---|
| 0 | 8 | Mã thẻ, ASCII (ví dụ `MB000123`) |
| 8 | 1 | Độ dài tên |
| 9 | 48 | Họ tên UTF-8, đệm 00 |
| 57 | 1 | Độ dài SĐT |
| 58 | 15 | SĐT ASCII, đệm 00 |
| 73 | 4 | Ngày đăng ký: năm (2 byte, big-endian), tháng, ngày |

Số nguyên nhiều byte dùng big-endian. Tên tối đa 48 byte UTF-8 (khoảng 25 ký tự tiếng Việt có dấu).

## 6. Quy tắc PIN
- 6 ký tự '0'–'9'. Applet dùng `OwnerPIN`, 3 lần thử. Đúng thì bộ đếm về 3; sai thì giảm; về 0 thì khóa vĩnh viễn (trong P1).
- Đổi PIN cần PIN cũ (sai cũng bị tính lần thử). Sau khi đổi, phải nhập lại PIN.
- Trạng thái "đã nhập PIN" mất khi chọn lại applet / rút thẻ.
- Đọc và sửa hồ sơ chỉ khi đã nhập PIN.

## 7. AES và RSA
- **AES-128-CBC:** khóa ngẫu nhiên sinh trên thẻ lúc INIT_CARD, không có lệnh xuất. Hồ sơ 77 byte đệm 00 thành 80 byte, IV ngẫu nhiên mỗi lần ghi, IV và ciphertext ghi trong một giao dịch. Bản rõ chỉ ở mảng transient, xóa sau khi dùng. Quyền đọc do PIN kiểm soát (khóa không dẫn xuất từ PIN).
- **Không có MAC:** AES-CBC chỉ giữ bí mật, không phát hiện được ciphertext bị sửa.
- **RSA-2048:** cặp khóa sinh trên thẻ ngay trong phiên phát hành; khóa công khai được đăng ký vào `host-application/data/trusted-cards.properties`. Xác thực: host sinh nonce 32 byte, thẻ ký, host kiểm bằng khóa đã đăng ký.

## 7b. Mô hình đe dọa và giới hạn
- Chặn: đọc/sửa hồ sơ khi không biết PIN; dò PIN; phát hành lại để xóa khóa; đọc EEPROM thấy bản rõ; thẻ giả không có khóa riêng; dùng lại chữ ký cũ.
- **Không chặn:** nghe lén APDU (PIN và hồ sơ đi dạng rõ, không secure messaging); tấn công relay; sửa ciphertext (không MAC); ai cầm thẻ trống đều gọi được INIT_CARD; sửa file danh sách tin cậy trên máy quầy.
- GET_CARD_ID và SIGN_CHALLENGE không cần PIN (để kiểm thẻ trước khi khách nhập PIN), nên mã thẻ đọc được tự do.
- GET_ENCRYPTED_DATA chỉ để demo; đặt `DEBUG_BUILD = false` cho bản cuối.

## 8. Quyết định kỹ thuật đã chốt ở P0
| Mục | Kết quả |
|---|---|
| Kênh APDU | PC/SC tới "JAVACOS Virtual Contact Reader" khi bật *use port / PC/SC* trong JCIDE và khởi động lại simulator. Giao thức T=0. |
| Java Card | 2.2.2 (2.2.1 không có AES; converter 2.2.1 không nhận class Java 1.5) |
| Thuật toán (probe thật trên simulator, 9/9 đạt) | AES-128 CBC NOPAD + ECB NOPAD; RSA-2048 sinh khóa; SHA-256 (MessageDigest); SECURE_RANDOM. API 2.2.2 không có `Signature` SHA256withRSA: thẻ băm SHA-256 rồi ký bản băm (PKCS1) ở P3. Ký RSA-2048 (NOPAD, tự dựng khối PKCS#1) đã chạy thật ở P3. |
| AES key (D2) | Khóa ngẫu nhiên sinh trên thẻ, chỉ dùng sau khi xác thực PIN |
| JDK desktop | Temurin 17 (đã cài bằng winget); applet vẫn build bằng JDK 6 của JCIDE |
