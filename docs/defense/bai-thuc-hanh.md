# Bài thực hành tổng hợp
Làm trên nhánh riêng, sửa applet xong chạy `scripts\build-applet.bat` rồi `scripts\test.bat`. Bài nào cũng phải trả lại code cũ sau khi thử.

| # | Kiến thức | Việc làm | Phải thấy |
|---|---|---|---|
| 1 | APDU | Mở nhật ký APDU, bấm "Kiểm tra số lần thử", chỉ ra CLA, INS, P1, P2 và 4 byte trả về | `80 22 00 00` → 4 byte + `90 00` |
| 2 | OwnerPIN | Đổi `PIN_MAX_TRIES` từ 3 thành 5 | Test hỏng ở các mã `63C2`; giải thích vì sao |
| 3 | Transient | Nhập PIN, ngắt thẻ, cắm lại, đọc hồ sơ | `69 82`: DEK và cờ PIN đã mất |
| 4 | AES và IV | Lưu cùng một hồ sơ hai lần, đọc dữ liệu mã hóa | IV và bản mã đổi hết |
| 5 | RSA | Đổi `TAG_AUTH` thành `MBOXAUT2` ở applet | Xác thực thẻ thất bại |
| 6 | KDF | Đổi `KDF_ROUNDS` 500 → 5000, so thời gian nhập PIN | Chậm hơn; đổi an toàn lấy thời gian |
| 7 | Giao dịch nguyên tử | Đọc `commitTxn`, nói điều gì xảy ra nếu bỏ `beginTransaction` | Số dư đổi mà nhật ký chưa ghi |
| 8 | Không có `int` | Tính tay `add` với 65.535 + 1 trên 4 byte | `00 01 00 00` |
| 9 | Build option | `DEBUG_BUILD = false` | Lệnh `80 14` trả `6D00` |
| 10 | Nhiều thẻ | `scripts\sim.bat 5`, kết nối tất cả, phát hành 2 thẻ | Mỗi thẻ PIN và số dư riêng |

Bài thực hành **trên lớp** của môn học không có trong thư mục dự án; nhóm tự chép thêm vào đây nếu cô yêu cầu nộp chung.
