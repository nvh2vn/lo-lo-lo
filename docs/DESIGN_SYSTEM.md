# Design system Music Box

Phong cách: **Minimalist SaaS Dashboard × Windows Fluent**, giao diện sáng. Công nghệ: Java Swing + FlatLaf (không thêm thư viện).
Toàn bộ token và component nằm ở `host-application/src/musicbox/Ui.java`; `MainWindow.java` chỉ lắp ráp. Cấu hình Look and Feel ở `Main.java`.
Khi thêm màn hình hoặc component mới: dùng token trong `Ui`, không viết màu, cỡ chữ hay khoảng cách rời trong `MainWindow`.

## Phạm vi
Chỉ lớp trình bày. Không đổi `CardService`, `ApduCommands`, `PcscTransport`, `TrustStore`, `Profile`, applet hay giao thức APDU.
Mọi nút vẫn gọi đúng hàm nghiệp vụ cũ với cùng tham số và điều kiện.

## Màu (token trong `Ui`)
| Token | Giá trị | Dùng cho |
|---|---|---|
| `BG` | #F8F9FB | nền vùng làm việc |
| `SIDEBAR` | #F1F3F5 | nền thanh bên |
| `SURFACE` | #FFFFFF | thẻ, form, console |
| `TEXT` | #111827 | chữ chính |
| `MUTED` | #64748B | chữ phụ (4.76:1 trên trắng) |
| `MUTED_ON_SIDEBAR` | #4B5563 | chữ phụ trên nền thanh bên (đạt 4.5:1) |
| `BORDER` / `BORDER_STRONG` | #E2E5E9 / #CBD1D8 | viền thẻ / viền ô nhập |
| `PRIMARY` | #2563EB (hover #1D4FD8, pressed #1E40AF) | hành động chính, focus, mục đang chọn |
| `SELECTED` | #E7EEF9 | nền mục điều hướng đang chọn |
| `OK_FILL` / `WARN_FILL` / `ERR_FILL` | #16A34A / #D97706 / #DC2626 | chấm, biểu tượng |
| `OK` / `WARN` / `ERR` | #15803D / #B45309 / #B91C1C | **chữ** trạng thái (đậm hơn để đạt tương phản ≥ 4.5:1) |

Quy tắc: không gradient trang trí, không tím bão hòa, không thanh bên tối.

## Chữ
Segoe UI (Windows; dự phòng sans-serif của JVM). Monospace: Consolas.
| Vai trò | Cỡ | Đậm |
|---|---|---|
| Tiêu đề trang `title()` | 22 | semibold |
| Tiêu đề khối `section()` | 15 | semibold |
| Nội dung `body()` / `paragraph()` | 13 | thường |
| Nhãn ô nhập, chip | 12 | semibold |
| Chú thích | 12 | thường |

Không dùng chữ in hoa cho nhãn. Không dùng cỡ dưới 12.
Lưu ý khi dùng HTML trong `JLabel`: Swing đổi `px` thành điểm ×4/3, nên `Ui.paragraph(text, width)` đã quy đổi; hãy dùng hàm này thay vì tự viết `width:..px`.

## Khoảng cách và hình khối
Lưới 4px: `S1=4, S2=8, S3=12, S4=16, S5=20, S6=24, S8=32`. Bo góc: ô nhập, nút, mục điều hướng 8px; thẻ 10px.
Viền 1px, không đổ bóng. Padding thẻ `S5`. Khoảng cách giữa hai thẻ `S4`.

## Component (`Ui`)
- `card()` / `RoundPanel`: khung trắng, viền mảnh.
- `Pill` + `Tone`: chip trạng thái. Chưa có dữ liệu thật **luôn** là `NEUTRAL` (xám), không bao giờ màu thành công.
- `NavButton` + `Glyph`: mục thanh bên có biểu tượng vector; chọn = nền `SELECTED` + vạch xanh bên trái + chữ xanh; focus bàn phím = viền xanh 2px.
- `Metric`: ô chỉ số ở Tổng quan, dùng đúng dữ liệu của các chip.
- `primary()`, `secondary()`, `link()`: nút. Có trạng thái hover, pressed, focus, disabled (FlatLaf).
- `field()`, `block()`, `pair()`: ô nhập và nhãn; mọi ô cùng chiều cao, margin, focus xanh.
- `Dots`: số lần thử PIN. `clear()` = chấm rỗng khi chưa có dữ liệu thật (chưa kết nối hoặc chưa phát hành).
- `CardView`: hình thẻ thành viên (nền phẳng).
- `statusIcon()`, `chevron()`: biểu tượng vector.

## Khung ứng dụng
- Thanh bên 236px: logo + tên; nhóm "Quản lý thẻ" và "Bảo mật"; dưới cùng khung đầu đọc (chọn đầu đọc, nút kết nối, chip trạng thái kết nối thật).
- Header: tiêu đề trang, mô tả một dòng, hàng chip Thẻ / PIN / Thẻ thật.
- Banner thông báo dưới header: thành công (xanh), lỗi (đỏ), "Đang xử lý…" (trung tính). Tự ẩn sau 5s (lỗi 9s).
- Vùng làm việc cuộn dọc khi cửa sổ thấp; kích thước tối thiểu 1020×700.
- Console APDU: thu gọn/mở rộng, monospace; lệnh `>>` xanh dương, phản hồi `9000` xanh lá, phản hồi lỗi đỏ. Nội dung log do `CardService` tạo, giao diện chỉ tô màu.

## Quy tắc trạng thái
- Không hiện số liệu giả: chưa kết nối thì chấm PIN rỗng, ô Tổng quan ghi "Chưa có dữ liệu".
- Mọi trạng thái đi qua `setConn/setCard/setAuth/setReal` trong `MainWindow` để chip và ô Tổng quan luôn khớp nhau.
- Màu không phải kênh duy nhất: mọi trạng thái đều có chữ.

## Khả năng truy cập
Tab đi theo thứ tự hiển thị; nút điều hướng, nút, ô nhập đều có focus nhìn thấy. `AccessibleName` đặt cho ô nhập, banner, console, chip, thẻ, chấm PIN.
Không dùng animation chuyển trang.

## Kiểm tra hình ảnh
`tools/Shot.java` chụp một trang: `java -cp <out;lib/*;shotout> Shot <overview|issue|pin|profile|tech> <file.png>` (chạy trong `host-application`).
