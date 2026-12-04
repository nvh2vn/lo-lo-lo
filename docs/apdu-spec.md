# Đặc tả APDU (P1–P3)

Applet AID: `12 34 56 78 90 00`. SELECT: `00 A4 04 00 06 <AID>`. CLA ứng dụng `0x80`, P1 = P2 = 0 (khác thì `6A86`), riêng GET_PUBLIC_KEY dùng P1 = 0/1. Giao thức T=0.

| INS | Lệnh | Data vào | Data ra | Điều kiện |
|---|---|---|---|---|
| 10 | INIT_CARD | PIN(6 ASCII) + hồ sơ(77) = 83 byte | – | Thẻ BLANK; chạy được một lần |
| 11 | GET_INFO | – | hồ sơ 77 byte | Thẻ ISSUED, đã VERIFY_PIN |
| 12 | UPDATE_INFO | độ dài tên + tên(48) + độ dài SĐT + SĐT(15) = 65 byte | – | Thẻ ISSUED, đã VERIFY_PIN |
| 13 | GET_CARD_ID | – | mã thẻ 8 byte | Thẻ ISSUED |
| 14 | GET_ENCRYPTED_DATA (chỉ bản demo, `DEBUG_BUILD`) | – | IV(16) + ciphertext(80) | Thẻ ISSUED |
| 20 | VERIFY_PIN | PIN(6) | – | Thẻ ISSUED |
| 21 | CHANGE_PIN | PIN cũ(6) + PIN mới(6) | – | Thẻ ISSUED; PIN cũ bị tính lần thử |
| 22 | GET_PIN_TRIES | – | [còn lại, tối đa, trạng thái 0=BLANK 1=ISSUED] | Không |
| 70 | GENERATE_RSA_KEY | – | – | ISSUED; một lần duy nhất; cùng phiên chọn applet với INIT_CARD |
| 71 | GET_PUBLIC_KEY | P1=0 modulus, P1=1 exponent | 256 byte / 3 byte | Đã sinh khóa RSA |
| 72 | SIGN_CHALLENGE | nonce 32 byte | chữ ký 256 byte | Đã sinh khóa RSA; không cần PIN |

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
| 6985 | Điều kiện chưa thỏa (thẻ BLANK cho lệnh cần ISSUED; hoặc INIT_CARD khi đã ISSUED) |
| 6700 | Sai độ dài Lc |
| 6A80 | Dữ liệu sai (PIN không phải số, độ dài tên/SĐT quá lớn, ngày không hợp lệ) |
| 6A86 | P1/P2 sai |
| 6D00 / 6E00 | INS / CLA không hỗ trợ |

Không đổi protocol này khi chưa cập nhật tài liệu và được duyệt.
