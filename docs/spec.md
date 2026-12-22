# Đặc tả hệ thống thẻ Music Box

## 1. Ý tưởng
Music Box (karaoke mini) phát cho mỗi khách một **thẻ Java Card**, vừa là ví trả trước vừa là thẻ thành viên. Quầy kiểm thẻ thật bằng RSA, khách nhập PIN, hệ thống ghi giờ vào/ra, tính tiền và trừ trên thẻ.

| Nửa | Công nghệ | Việc làm |
|---|---|---|
| Thẻ (applet) | Java Card 2.2.2 trên simulator của JCIDE | PIN, khóa, mã hóa, số dư, điểm, nhật ký; tự quyết định cho hay không cho |
| Phần mềm quầy | Java 17 Swing, MySQL 8.4 | Giao diện, phân quyền, phòng hát, tính giờ, báo cáo |

Kiến trúc: `Giao diện → ShopService (nghiệp vụ) → CardService → SecureChannel → CardTransport → thẻ`. Mọi APDU do `ApduCommands` tạo.
Hai đường tới thẻ: `SocketTransport` (thẻ giả lập, mỗi thẻ một cổng TCP) và `PcscTransport` (đầu đọc PC/SC, kể cả đầu đọc ảo của JCIDE).

## 2. Chức năng
| # | Chức năng | Ở đâu |
|---|---|---|
| 1 | PIN 6 số, sai 3 lần thì khóa, bắt đổi PIN mặc định | Thẻ |
| 2 | Hồ sơ: mã thẻ, tên, SĐT, ngày đăng ký, ảnh | Thẻ (ảnh ở DB) |
| 3 | Số dư, nạp tiền, thanh toán | Thẻ + DB |
| 4 | Giờ vào/ra, tính tiền theo thời lượng | Phần mềm |
| 5 | 10 giao dịch gần nhất trên thẻ, toàn bộ ở DB | Thẻ + DB |
| 6 | Tích điểm, hạng, ưu đãi | Thẻ (điểm) + phần mềm |
| 7 | Phòng VIP cho hạng Vàng trở lên | Phần mềm |
| 8 | Báo mất, thu hồi, khôi phục, cấp lại thẻ | Phần mềm + thẻ |
| 9 | Mã hóa AES dữ liệu trên thẻ, khóa AES bọc bằng PIN | Thẻ |
| 10 | RSA: chống thẻ giả, trao khóa cho kênh mã hóa, ký biên nhận | Thẻ + phần mềm |
| 11 | Quản lý phòng, khách, tài khoản, doanh thu, nhật ký thao tác | Phần mềm |
| 12 | Danh mục bài hát, 5 bài yêu thích trên thẻ | DB + thẻ |
| 13 | Nhiều thẻ cắm cùng lúc | Phần mềm |

## 3. Ba loại khóa
| # | Khóa | Dùng để | Nằm ở đâu |
|---|---|---|---|
| 1 | Cặp RSA-2048 sinh trên thẻ | Trao bí mật phiên để mã hóa dữ liệu thẻ ↔ máy; ký để chứng minh thẻ thật | Khóa riêng chỉ trên thẻ; khóa công khai ở DB |
| 2 | Khóa dữ liệu DEK, AES-128 ngẫu nhiên sinh lúc tạo thẻ | Mã hóa hồ sơ, ví, nhật ký, bài yêu thích, khóa nạp tiền | EEPROM, **chỉ ở dạng đã bọc** |
| 3 | Khóa bọc KEK = SHA-256 lặp 500 vòng (salt, PIN) | Mã hóa khóa DEK | Không lưu; tính lại mỗi lần nhập PIN |

DEK có hai bản bọc: một bằng PIN của khách, một bằng PUK quản trị. Nhờ vậy:
- Đổi PIN chỉ bọc lại DEK, không mã hóa lại dữ liệu.
- Quên PIN: quản trị mở bằng PUK, PIN về `123456` và khách phải đổi. **PIN cũ không khôi phục được**, vì thẻ không có lệnh đọc PIN.

## 4. Vòng đời thẻ
`Trống → sinh RSA → mở kênh → INIT_CARD → Đã phát hành (PIN mặc định) → đổi PIN → dùng bình thường`.
Trạng thái quản lý ở DB: ACTIVE, LOST (báo mất), REVOKED (thu hồi). Thẻ không ACTIVE bị chặn mở phiên, nạp tiền, thanh toán dù PIN đúng.

## 5. Quy tắc nghiệp vụ
| Mục | Quy tắc |
|---|---|
| Mã thẻ | Đơn vị cấp (4) + ngày cấp YYMMDD (6) + thứ tự trong ngày (4) + số kiểm tra Luhn (1). Cơ sở khác chạy với `-Dmusicbox.unit=HN02` |
| SĐT | 10 số, đầu 03/05/07/08/09; nhập +84 được tự đổi về 0 |
| PIN / PUK | PIN 6 số, 3 lần thử. PUK 8 số ngẫu nhiên, 5 lần thử, lưu niêm phong trong DB |
| Tiền | 1.000–5.000.000đ mỗi lần, số dư tối đa 10.000.000đ |
| Giá phòng (mẫu) | Thường 60.000đ/giờ, VIP 120.000đ/giờ |
| Tính tiền | Theo phút (lẻ giây tính tròn phút), tối thiểu 30 phút, giảm theo hạng rồi làm tròn lên 1.000đ |
| Điểm | 10.000đ thanh toán = 1 điểm; nạp tiền không được điểm |
| Hạng | Thành viên 0; Bạc 100 (giảm 5%); Vàng 500 (10%, VIP); Bạch kim 1.000 (15%, VIP). Hóa đơn dùng hạng trước khi trả |
| Phiên hát | Một phòng một phiên, một thẻ một phiên; giữ đơn giá lúc mở |
| Thẻ mất | Báo mất → phát hành thẻ mới → quản trị chuyển số dư, điểm và phiên đang mở; mỗi thẻ mất chỉ một lần |

## 6. Phân quyền
| Quyền | Quản trị | Nhân viên |
|---|---|---|
| Phát hành, kiểm thẻ thật, hồ sơ, nạp tiền, thanh toán, mở/đóng phiên, báo mất | có | có |
| Mở khóa thẻ, xem dữ liệu mã hóa, thu hồi/khôi phục, chuyển số dư | có | không |
| Tài khoản, phòng và giá, chỉnh giờ ra, báo cáo, nhật ký thao tác | có | không |

- Kiểm quyền ở tầng nghiệp vụ, không chỉ ẩn nút.
- PUK và khóa nạp tiền gốc niêm phong bằng khóa công khai của **két quản trị**. Khóa riêng của két bọc bằng mật khẩu quản trị; nhân viên giữ bản khóa nạp tiền bọc bằng mật khẩu của mình, không có PUK.
- Mở khóa thẻ: đối chiếu ảnh, tick xác nhận, nhập lại mật khẩu.

## 7. Mất kết nối giữa giao dịch
Máy ghi giao dịch `PENDING` trước khi gửi lệnh, thẻ xác nhận xong mới thành `DONE`. Nếu đứt giữa chừng, **không gửi lại**: lần cắm và nhập PIN sau, máy đọc nhật ký trên thẻ. Có số thứ tự đó thì hoàn tất, không có thì hủy. Thẻ cũng tự từ chối số thứ tự cũ.

## 8. Chặn được gì
| Tình huống | Cách chặn |
|---|---|
| Nghe lén đường truyền | Kênh AES + MAC, khóa mới mỗi phiên |
| Sửa hoặc gửi lại lệnh | MAC và số đếm: `6988` |
| Đọc EEPROM thấy bản rõ hoặc khóa AES | Dữ liệu mã hóa; khóa AES cũng bị bọc |
| Dò PIN trên thẻ | Khóa sau 3 lần |
| Thẻ giả | Chữ ký RSA với khóa đã đăng ký |
| Khách tự nạp tiền | Mã xác thực bằng khóa chỉ quầy có |
| Nhân viên tự mở khóa thẻ | Không có PUK |

## 9. Giới hạn (nói thẳng khi bảo vệ)
- Chạy trên **simulator**, chưa thử thẻ vật lý.
- Ai chép được toàn bộ EEPROM có thể dò PIN ngoại tuyến (1 triệu khả năng); KDF chỉ làm chậm. Thẻ chưa đổi PIN mặc định thì lớp bọc gần như vô dụng.
- Dữ liệu trong EEPROM không có MAC: kẻ ghi được EEPROM có thể phá dữ liệu.
- Phản hồi chỉ có status word không có MAC, kẻ đứng giữa có thể đổi mã báo lỗi (không lấy được dữ liệu).
- Simulator không có RSA-OAEP nên dùng PKCS#1 v1.5, có che lỗi đệm. Một cặp RSA dùng cho cả ký và giải mã; thực tế nên tách.
- Lúc phát hành, khóa công khai lấy từ thẻ trống nên phải làm ở quầy tin cậy. Thẻ không xác thực máy quầy khi mở kênh.
- Không chống tấn công chuyển tiếp (relay). Thời gian giao dịch do máy gửi vì thẻ không có đồng hồ.
- Người chiếm được cả DB lẫn mật khẩu quản trị thì có toàn quyền.
- GET_ENCRYPTED_DATA chỉ để trình bày; bản thật đặt `DEBUG_BUILD = false`.

## 10. Lựa chọn kỹ thuật
| Mục | Kết quả thử thật trên simulator |
|---|---|
| Java Card 2.2.2 | 2.2.1 không có AES |
| Có hỗ trợ | AES-128 CBC/ECB NOPAD, RSA-2048, SHA-256, SECURE_RANDOM, khóa AES transient |
| Không hỗ trợ | RSA-OAEP (applet không cài được) → PKCS#1 v1.5; API 2.2.2 không có SHA256withRSA → tự dựng khối ký |
| KDF 500 vòng | Cân bằng giữa làm chậm dò PIN và thời gian chờ khi nhập PIN |
