# Đặc tả APDU (P1–P3)

Applet AID: `12 34 56 78 90 00`. SELECT: `00 A4 04 00 06 <AID>`. CLA ứng dụng `0x80`, P1 = P2 = 0 (khác thì `6A86`), riêng GET_PUBLIC_KEY dùng P1 = 0/1. Giao thức T=0.

| INS | Lệnh | Data vào | Data ra | Điều kiện |
|---|---|---|---|---|
| 10 | INIT_CARD | hồ sơ(77) + PUK(8 chữ số ASCII) = 85 byte | – | Thẻ BLANK; chạy được một lần. PIN do thẻ đặt sẵn = `123456` (PIN mặc định), cờ "phải đổi PIN" bật. Mã thẻ phải đúng quy tắc, SĐT đúng định dạng VN (xem dưới) |
| 11 | GET_INFO | – | hồ sơ 77 byte | Thẻ ISSUED, đã VERIFY_PIN, và đã đổi PIN mặc định (nếu không: 6986) |
| 12 | UPDATE_INFO | độ dài tên + tên(48) + độ dài SĐT + SĐT(15) = 65 byte | – | Như GET_INFO. SĐT phải đúng định dạng (xem dưới) |
| 13 | GET_CARD_ID | – | mã thẻ 8 byte | Thẻ ISSUED |
| 14 | GET_ENCRYPTED_DATA (chỉ bản demo, `DEBUG_BUILD`) | – | IV(16) + ciphertext(80) | Thẻ ISSUED |
| 20 | VERIFY_PIN | PIN(6) | – | Thẻ ISSUED |
| 21 | CHANGE_PIN | PIN cũ(6) + PIN mới(6) | – | Thẻ ISSUED; PIN cũ bị tính lần thử. PIN mới bị 6A80 nếu: = PIN mặc định, = PIN cũ, 6 số giống nhau, dãy liên tiếp tăng/giảm. Thành công thì tắt cờ "phải đổi PIN" |
| 22 | GET_PIN_TRIES | – | [còn lại, tối đa, trạng thái 0=BLANK 1=ISSUED, 1 nếu phải đổi PIN] (4 byte) | Không |
| 23 | UNBLOCK_PIN | PUK(8) | – | Thẻ ISSUED. Đúng PUK: PIN về mặc định, đủ 3 lần thử, bật cờ "phải đổi PIN". PUK có 5 lần thử, hết thì khóa vĩnh viễn |
| 70 | GENERATE_RSA_KEY | – | – | ISSUED; một lần duy nhất; cùng phiên chọn applet với INIT_CARD |
| 71 | GET_PUBLIC_KEY | P1=0 modulus, P1=1 exponent | 256 byte / 3 byte | Đã sinh khóa RSA |
| 72 | SIGN_CHALLENGE | nonce 32 byte | chữ ký 256 byte | Đã sinh khóa RSA; không cần PIN |

**Mã thẻ** (8 ký tự ASCII): `MB` + 5 chữ số thứ tự + 1 chữ số kiểm tra Luhn trên 6 chữ số (ví dụ `MB000018`). Host sinh theo số thứ tự kế tiếp; applet kiểm lại.
**SĐT**: đúng 10 chữ số ASCII, bắt đầu `0`, chữ số thứ hai thuộc {3,5,7,8,9}. Host chuẩn hóa `+84 912 345 678` thành `0912345678` trước khi gửi; applet từ chối mọi dạng khác.

Chữ ký = RSA-2048 PKCS#1 v1.5 trên SHA-256(`"MBOXAUTH"` || nonce); host kiểm bằng `SHA256withRSA`.

INS `0x14` thay cho `0x60` dự kiến ở PLAN: trên T=0 các INS `6x`/`9x` bị cấm (simulator trả `6F00`).

Ví dụ VERIFY_PIN với PIN 123456: `80 20 00 00 06 31 32 33 34 35 36` → `90 00`.

## Status word
| SW | Ý nghĩa |
|---|---|
| 9000 | Thành công |
| 63Cx | PIN sai, còn x lần |
| 6983 | PIN đã khóa |
| 6982 | Chưa xác thực PIN |
| 6986 | PIN vẫn là PIN mặc định: phải CHANGE_PIN trước khi đọc/sửa hồ sơ |
| 63Dx | PUK sai, còn x lần (UNBLOCK_PIN) |
| 6984 | PUK đã bị khóa: thẻ không mở khóa được nữa |
| 6985 | Điều kiện chưa thỏa (thẻ BLANK cho lệnh cần ISSUED; hoặc INIT_CARD khi đã ISSUED) |
| 6700 | Sai độ dài Lc |
| 6A80 | Dữ liệu sai (PIN/PUK không phải số, mã thẻ sai quy tắc, SĐT sai định dạng, PIN mới quá yếu, ngày không hợp lệ) |
| 6A86 | P1/P2 sai |
| 6D00 / 6E00 | INS / CLA không hỗ trợ |

Không đổi protocol này khi chưa cập nhật tài liệu và được duyệt.
