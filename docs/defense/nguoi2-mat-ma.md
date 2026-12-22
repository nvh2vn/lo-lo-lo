# Người 2 — Mật mã trên thẻ (tài liệu ôn chi tiết)
A = `smart_card_music_box/src/smart_card/smart_card.java`. Tìm theo tên hàm vì số dòng hay đổi. Phía máy: `SecureChannel`, `CardService`, `Vault`, `TrustStore`.

## 0. Một câu để nhớ
> **RSA** trao khóa và chứng minh thẻ thật. **DEK (AES)** mã hóa dữ liệu nằm trên thẻ. **KEK** sinh từ PIN để khóa cái DEK lại.

```
PIN --SHA-256 x 500, salt--> KEK --mở--> DEK --mở--> hồ sơ, ví, nhật ký, bài yêu thích, khóa nạp tiền
PUK --SHA-256 x 500, salt--> KEK'--mở--> DEK          (đường dự phòng khi quên PIN)

Máy --RSA(khóa công khai của thẻ, bí mật 32 byte)--> thẻ
     cả hai tính K_enc, K_mac --> mọi lệnh sau đó: AES-CBC + HMAC
```

## 1. Khóa dữ liệu và khóa từ PIN
| Lúc | Thẻ làm gì (hàm trong A) |
|---|---|
| Phát hành (`initCard`) | Sinh DEK ngẫu nhiên, bọc hai bản: bằng PIN mặc định và bằng PUK. Mã hóa hồ sơ, ví. Tất cả trong một giao dịch |
| Nhập PIN (`verifyPin`) | `OwnerPIN` đúng → `deriveKek` → `unwrapDek`: DEK vào RAM |
| Đổi PIN (`changePin`) | Mở DEK bằng PIN cũ, salt mới, bọc lại bằng PIN mới. Dữ liệu không đụng tới |
| Quên PIN (`unblockPin`) | Mở DEK bằng PUK, bọc lại bằng `123456`, bắt đổi PIN |
| Rút thẻ | DEK trong RAM mất |

- `deriveKek`: H = SHA-256(salt | PIN), rồi lặp H = SHA-256(H | salt | PIN) cho đủ 500 vòng; KEK là 16 byte đầu.
- Salt 16 byte ngẫu nhiên: hai thẻ cùng PIN vẫn có KEK khác nhau, không tính sẵn bảng dò được.
- Bọc DEK dùng AES một khối, không cần IV vì DEK là 16 byte ngẫu nhiên.
- `store`: IV ngẫu nhiên mới mỗi lần ghi + AES-CBC. Hồ sơ 69 byte đệm 00 thành 80 byte; độ dài cố định nên không mơ hồ.

## 2. RSA làm ba việc
| Việc | Hàm trong A | Nhãn chống dùng lẫn |
|---|---|---|
| Chứng minh thẻ thật | `signChallenge` | `MBOXAUTH` |
| Mở bí mật phiên | `openChannel` | – |
| Ký biên nhận | `getReceipt` | `MBOXRCPT` |

- Cặp khóa sinh trên thẻ khi thẻ còn trống, một lần duy nhất; không có lệnh đọc khóa riêng.
- Máy luôn dùng khóa công khai **đã đăng ký** lúc phát hành.
- `signHash` tự dựng khối `00 01 FF…FF 00 | DigestInfo | hash` vì Java Card 2.2.2 không có SHA256withRSA.

## 3. Kênh mã hóa
1. Máy gửi bí mật 32 byte đã mã hóa RSA (256 byte nên chia hai lệnh).
2. Thẻ góp 16 byte ngẫu nhiên, hai bên tính `K_enc`, `K_mac`. Thẻ trả một mã xác nhận.
3. Mỗi lệnh: mã hóa AES-CBC rồi tính HMAC trên số đếm + tiêu đề + bản mã. Thẻ **kiểm MAC trước khi giải mã**.

| Kẻ xấu làm | Kết quả |
|---|---|
| Nghe lén | Chỉ thấy bản mã |
| Sửa một bit | MAC sai, `6988`, đóng kênh |
| Gửi lại lệnh cũ | Số đếm khác nên MAC sai |
| Ghi cả phiên rồi phát lại | Thẻ góp số ngẫu nhiên mới nên khóa khác |
| Thử nhiều gói RSA để dò | Thẻ không báo lỗi đệm |

## 4. Mã xác thực nạp tiền
Biết PIN vẫn không tự nạp được: lệnh TOPUP cần HMAC bằng `K_topup` riêng của từng thẻ, sinh từ `K_master`. `K_master` niêm phong bằng két quản trị; mỗi nhân viên có một bản bọc bằng mật khẩu của mình.

## 5. Bộ nhớ
| EEPROM | RAM transient |
|---|---|
| DEK đã bọc (2 bản), salt, IV + bản mã, khóa RSA, bộ đếm PIN, mã thẻ | DEK đã mở, KEK (xóa ngay), khóa phiên, bản rõ tạm |

## 6. Giới hạn phải nói thẳng
- Chép được EEPROM thì dò PIN ngoại tuyến được: 1 triệu khả năng × 500 vòng băm là nhanh với máy tính. Thẻ thật dựa vào phần cứng chống đọc EEPROM.
- Dữ liệu trong EEPROM không có MAC.
- PKCS#1 v1.5 thay cho OAEP vì simulator không hỗ trợ; một cặp RSA dùng cho cả ký và giải mã.
- Không chống relay; thẻ không xác thực máy quầy.
- Phản hồi chỉ có status word không có MAC.

## 7. Phải tự làm được
1. Vẽ lại sơ đồ ở mục 0 không nhìn tài liệu.
2. Chỉ vào code: `deriveKek`, `wrapDek`, `unwrapDek`, `openChannel`, `unwrapCommand`, `signHash`.
3. Làm bài 4, 5, 6, 9 trong `bai-thuc-hanh.md`.
4. Mở nhật ký APDU, chỉ ra lệnh `84 20` (nhập PIN) và giải thích vì sao không thấy PIN.
