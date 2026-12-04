# Kịch bản demo M2 (dưới 10 phút)
Chuẩn bị: `scripts\reset-demo.bat`, F5 trong JCIDE, `scripts\build.bat run`.

| # | Thao tác | Kết quả | APDU chỉ cho giảng viên | Câu nói |
|---|---|---|---|---|
| 1 | Kết nối thẻ | "Thẻ trống" | SELECT `00 A4 04 00`, `80 22` | Chọn applet theo AID |
| 2 | Phát hành, PIN 123456 | "Đã phát hành" | `80 10` (PIN bị che), `80 70`, `80 71` | Khóa AES, RSA sinh trên thẻ |
| 3 | Hồ sơ: đọc khi chưa nhập PIN | Lỗi 6982 | `80 11` -> `69 82` | Thẻ tự từ chối |
| 4 | PIN sai 1 lần rồi đúng | còn 2/3, rồi mở | `80 20` -> `63 C2`, `90 00` | Bộ đếm do OwnerPIN giữ |
| 5 | Đọc, sửa hồ sơ | hiện đúng tiếng Việt | `80 11`, `80 12` | |
| 6 | Bảo mật thẻ: đọc dữ liệu mã hóa, sửa lại cùng dữ liệu, đọc lại | IV, ciphertext đổi | `80 14` | EEPROM không có bản rõ |
| 7 | Xác thực thẻ, rồi "Thử thẻ giả" | hợp lệ / từ chối | `80 72` | Nonce chống phát lại |
| 8 | Đổi PIN | phải nhập lại | `80 21` | |
| 9 | Sai PIN 3 lần | thẻ khóa, PIN đúng cũng bị từ chối | `69 83` | |
