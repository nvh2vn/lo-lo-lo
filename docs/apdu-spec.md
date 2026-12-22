# Đặc tả APDU

Applet AID `12 34 56 78 90 00`; SELECT: `00 A4 04 00 06 <AID>`. Giao thức T=0. Số nhiều byte: big-endian.
- **CLA 80:** lệnh thường, dữ liệu rõ, không có gì bí mật.
- **CLA 84:** lệnh qua **kênh mã hóa**. Gửi lệnh nhóm này bằng CLA 80 thì thẻ trả `6987`.

## Lệnh thường (CLA 80)
| INS | Lệnh | Data vào | Data ra | Điều kiện |
|---|---|---|---|---|
| 13 | GET_CARD_ID | – | mã thẻ 15 | Đã phát hành |
| 14 | GET_ENCRYPTED_DATA (`DEBUG_BUILD`) | – | IV 16 + bản mã hồ sơ 80 | Đã phát hành |
| 22 | GET_PIN_TRIES | – | [lượt còn, tối đa, 0 = trống / 1 = đã phát hành, 1 = phải đổi PIN] | – |
| 70 | GENERATE_RSA_KEY | – | – | Thẻ trống, một lần duy nhất |
| 71 | GET_PUBLIC_KEY | P1 = 0 modulus / 1 exponent | 256 / 3 | Đã sinh khóa |
| 72 | SIGN_CHALLENGE | nonce 32 | chữ ký 256 | Đã sinh khóa; không cần PIN |
| 73 | OPEN_CHANNEL | P1 = 0: 128 byte đầu; P1 = 1: 128 byte sau của gói RSA | P1 = 1: ngẫu nhiên 16 + xác nhận 16 | Đã sinh khóa |

## Lệnh qua kênh (CLA 84) – độ dài là dữ liệu rõ trước khi mã hóa
| INS | Lệnh | Data vào | Data ra | Điều kiện |
|---|---|---|---|---|
| 10 | INIT_CARD | mã thẻ 15 + hồ sơ 69 + PUK 8 + khóa nạp tiền 16 = 108 | – | Thẻ trống, đã sinh khóa RSA |
| 11 | GET_INFO | – | mã thẻ 15 + hồ sơ 69 | PIN |
| 12 | UPDATE_INFO | tên + SĐT = 65 (đầu hồ sơ) | – | PIN |
| 20 | VERIFY_PIN | PIN 6 | – | Đã phát hành |
| 21 | CHANGE_PIN | PIN cũ 6 + PIN mới 6 | – | Sai PIN cũ cũng mất lượt |
| 23 | UNBLOCK_PIN | PUK 8 | – | PIN về `123456`, bắt đổi lại |
| 30 | TOPUP | loại 1 + số thứ tự 2 + số tiền 4 + thời gian 5 + điểm 2 + mã xác thực 16 = 30 | ví 8 | PIN + mã xác thực của quầy |
| 31 | PAY | số thứ tự 2 + số tiền 4 + thời gian 5 = 11 | ví 8 | PIN |
| 32 | GET_WALLET | – | số dư 4 + số thứ tự 2 + điểm 2 | PIN |
| 33 | GET_HISTORY | – | tối đa 10 × 16, mới nhất trước (chưa có thì 1 byte 00) | PIN |
| 34 | GET_RECEIPT | – | chữ ký 256 (trả rõ) trên giao dịch gần nhất | PIN |
| 40 / 41 | GET / SET_FAVORITES | – / số bài 1 + mã bài 2 × n (tối đa 5) | như SET / – | PIN |

"PIN" nghĩa là đã VERIFY_PIN trong lần cắm này **và** đã đổi PIN mặc định.

**Hồ sơ (69 byte):** độ dài tên 1, tên UTF-8 48, độ dài SĐT 1, SĐT 15, ngày đăng ký 4 (năm 2, tháng, ngày).
**Bản ghi giao dịch (16 byte):** số thứ tự 2, loại 1 (1 nạp, 2 trả, 3 chuyển từ thẻ mất), số tiền 4, số dư sau 4, thời gian 5 (YY MM DD hh mm).
**Mã thẻ (15 ký tự):** đơn vị cấp 4 (`HN01`) + ngày cấp YYMMDD + thứ tự trong ngày 4 + số kiểm tra Luhn trên 11 chữ số. Ví dụ `HN0126122200012`.
**SĐT:** 10 chữ số, đầu 03/05/07/08/09.
**PIN mới bị từ chối (6A80)** nếu trùng PIN mặc định hoặc PIN cũ, 6 số giống nhau, dãy liên tiếp.

## Kênh mã hóa
1. Máy sinh bí mật 32 byte, mã hóa bằng khóa công khai **đã đăng ký** của thẻ (RSA-2048, PKCS#1 v1.5), gửi OPEN_CHANNEL hai lần.
2. Thẻ mở bằng khóa riêng, góp 16 byte ngẫu nhiên `rnd`:
   `K_enc = SHA-256("MBOXSENC" | bí mật | rnd)[0..16)`, `K_mac = SHA-256("MBOXSMAC" | bí mật | rnd)`.
   Trả `rnd | HMAC(K_mac, rnd)[0..16)`; máy kiểm để biết thẻ thật có khóa riêng.
3. Mỗi lệnh: data = `AES-128-CBC(K_enc, dữ liệu đệm 80 00…) | MAC`, trong đó
   `MAC = HMAC-SHA256(K_mac, 'C' | số đếm 2 | CLA INS P1 P2 | bản mã)[0..16)`, `IV = AES(K_enc, 'C' | số đếm | 00…)`.
   Phản hồi có dữ liệu làm tương tự với nhãn `'R'`. Phản hồi chỉ có status word thì không có MAC.
4. Số đếm tăng sau mỗi lệnh nên gửi lại hoặc đổi thứ tự đều sai MAC: thẻ trả `6988`, đóng kênh, quên PIN đã nhập.

Gói RSA sai phần đệm: thẻ **không báo lỗi** mà dùng bí mật ngẫu nhiên, nên máy chỉ thấy xác nhận không khớp. Làm vậy để không ai dò được bản rõ qua thông báo lỗi (Bleichenbacher).

## Chữ ký và mã xác thực
- SIGN_CHALLENGE: RSA PKCS#1 v1.5 trên `SHA-256("MBOXAUTH" | nonce)`.
- GET_RECEIPT: RSA trên `SHA-256("MBOXRCPT" | mã thẻ | bản ghi 16)`.
- TOPUP: `HMAC-SHA256(K_topup, "MBOXTOPU" | mã thẻ | 14 byte đầu)[0..16)`, `K_topup = HMAC-SHA256(K_master, mã thẻ)[0..16)`.

## Status word
| SW | Ý nghĩa |
|---|---|
| 9000 | Thành công |
| 63Cx / 63Dx | PIN / PUK sai, còn x lần |
| 6982 | Chưa nhập PIN |
| 6983 / 6984 | PIN / PUK đã khóa |
| 6985 | Sai trạng thái thẻ (chưa hoặc đã phát hành) |
| 6986 | Phải đổi PIN mặc định trước |
| 6987 | Chưa mở kênh mã hóa |
| 6988 | MAC của kênh sai; thẻ đã đóng kênh |
| 6700 | Sai độ dài |
| 6A80 | Dữ liệu sai quy tắc |
| 6A83 | Chưa có giao dịch nào |
| 6A84 | Ngoài giới hạn tiền: 1.000–5.000.000đ mỗi lần, số dư tối đa 10.000.000đ |
| 6A86 | P1/P2 sai |
| 6A90 | Không đủ số dư |
| 6A91 | Mã xác thực nạp tiền sai |
| 6A92 | Sai số thứ tự giao dịch (lệnh cũ gửi lại) |
| 6D00 / 6E00 | INS / CLA không hỗ trợ |

Mã INS không dùng `6x`/`9x`: trên T=0 đó là byte thủ tục (simulator trả `6F00`).
