# Kịch bản demo (dưới 10 phút)
Chuẩn bị: `docker compose up -d`, rồi `scripts\demo.bat 3`. Đăng nhập **quản trị**. Bấm "Nhật ký APDU" ở cuối cửa sổ để mở nhật ký.
Tập một lần từ đầu tới cuối trước buổi báo cáo. Lỡ hỏng giữa chừng: đóng cửa sổ thẻ giả lập, chạy lại `scripts\sim.bat 3`, thẻ mới tự có mã mới.

| # | Thao tác | Kết quả | Chỉ cho cô | Nói |
|---|---|---|---|---|
| 1 | Tổng quan → "Kết nối tất cả thẻ giả lập" | 3 thẻ trống | `SELECT` | "Mỗi thẻ là một simulator riêng ở một cổng" |
| 2 | Phát hành thẻ 9101 (tên, SĐT, ảnh) | Mã `HN01` + ngày + thứ tự | `80 70`, `80 71`, `80 73`, `84 10` | "Thẻ tự sinh RSA và AES; hồ sơ gửi đi đã mã hóa" |
| 3 | Đọc hồ sơ khi chưa nhập PIN | Bị từ chối | `69 82` | "Thẻ tự từ chối, không phải phần mềm" |
| 4 | Nhập `123456` → đổi PIN → nhập PIN mới | Mở quyền | `84 20`, `84 21` | "Đổi PIN chỉ bọc lại khóa AES" |
| 5 | Bảo mật thẻ: đọc dữ liệu mã hóa; so sánh trước / sau mã hóa | Bản mã, IV | `80 14` | Nói ba loại khóa |
| 6 | Xác thực thẻ → Thử thẻ giả | Hợp lệ → từ chối | `80 72` | "Số ngẫu nhiên mới nên chữ ký cũ vô dụng" |
| 7 | Ví: nạp 500.000đ | Số dư 500.000đ | `84 30` | "Có mã xác thực của quầy, khách không tự nạp được" |
| 8 | Phiên hát: mở Phòng 101 → "Chỉnh giờ ra…" (+61 phút) → Thanh toán | 61.000đ, +6 điểm, thẻ ký biên nhận | `84 31`, `84 34` | "Trừ tiền và ghi nhật ký trong một giao dịch nguyên tử" |
| 9 | Mở phòng VIP | Bị từ chối, cần hạng Vàng | – | "Quyền theo hạng" |
| 10 | **Nhiều thẻ:** phát hành thẻ 9102, đổi thẻ bằng tab; Tổng quan → "Xác thực tất cả cùng lúc" | Mỗi thẻ có PIN, số dư riêng | hai tab cùng có dấu xanh | "Mỗi thẻ một kênh và khóa phiên riêng" |
| 11 | Thẻ 9102: nhập sai PIN 3 lần → Mở khóa thẻ (đối chiếu ảnh, mật khẩu) | PIN về mặc định, dữ liệu còn nguyên | `63 C2`, `69 83`, `84 23` | "Khóa AES có bản bọc bằng PUK nên không mất dữ liệu" |
| 12 | Khách hàng: báo mất thẻ 9101 → thử nạp tiền | Bị chặn dù PIN đúng | – | "Trạng thái thẻ ở DB" |
| 13 | Báo cáo | Doanh thu, tiền nạp, nhật ký | – | "Tiền nạp không phải doanh thu" |

Thiếu thời gian thì bỏ 9, 12. Còn thời gian: phát hành thẻ 9103 rồi chuyển số dư từ thẻ mất sang.
