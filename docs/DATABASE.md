# Database Music Box

MySQL 8.4 chạy bằng Docker. Ứng dụng nối qua JDBC thuần (`mysql-connector-j-9.5.0.jar` trong `host-application/lib/`, giấy phép GPLv2 kèm FOSS exception).

## Chạy
```powershell
docker compose up -d          # trong thư mục smart_card_musicbox; chờ container musicbox_mysql báo healthy
scripts\build.bat run         # app tự đọc host-application\db.properties
scripts\test-db.bat           # test database + nghiệp vụ trên MySQL TẠM, không đụng dữ liệu thật
docker compose down           # dừng (dữ liệu còn trong volume); thêm -v để xóa sạch dữ liệu
```
- Container nghe ở `127.0.0.1:3307` (không mở ra mạng). Tài khoản demo `musicbox` / `musicbox_demo` nằm trong `docker-compose.yml` và `host-application/db.properties` (file này không lên git; mẫu: `db.properties.example`).
- Không có `db.properties` thì app lưu khóa tin cậy ra file `data/trusted-cards.properties` như trước. Có file mà không kết nối được thì app **báo lỗi và không mở**, không âm thầm chuyển sang file (tránh dữ liệu tin cậy bị chia đôi).
- Rê chuột vào chữ "Đầu đọc thẻ" ở thanh bên để xem nơi lưu dữ liệu.
- Phòng, ví, báo cáo, tài khoản cần database.

## Lược đồ (`db/schema.sql`, nơi duy nhất khai báo bảng)
| Bảng | Vai trò |
|---|---|
| `cards` | Mã thẻ, khóa công khai RSA, trạng thái ACTIVE / LOST / REVOKED kèm lý do, người làm |
| `members` | Bản sao hồ sơ để tra cứu |
| `users` | Tài khoản, vai trò, mật khẩu băm PBKDF2, khóa bọc bằng mật khẩu |
| `app_settings` | Khóa công khai của két, khóa nạp tiền gốc đã niêm phong |
| `card_puk` | PUK đã niêm phong RSA-OAEP |
| `member_photos` | Ảnh đối chiếu |
| `rooms`, `sing_sessions` | Phòng và phiên hát. UNIQUE trên cột sinh `open_room`, `open_card`: DB tự chặn hai phiên mở trên một phòng hoặc một thẻ |
| `transactions` | Giao dịch ví, PENDING → DONE. UNIQUE (thẻ, số thứ tự) và UNIQUE (`ref_card`): không ghi trùng, thẻ mất chỉ chuyển số dư một lần |
| `audit_log` | Ai làm gì, lúc nào |
| `songs` | Danh mục bài hát |

**Nâng cấp từ bản cũ:** app thấy database bản cũ (mã thẻ 8 ký tự) thì hỏi trước khi nâng cấp; dữ liệu cũ được giữ. Thẻ cũ không dùng được với applet mới nên phải phát hành lại. Nên sao lưu trước:
```powershell
docker exec musicbox_mysql sh -c 'mysqldump --no-tablespaces -umusicbox -pmusicbox_demo musicbox > /tmp/backup.sql'; docker cp musicbox_mysql:/tmp/backup.sql .
```

## Nguyên tắc
- **Không bao giờ lưu PIN, khóa AES, khóa riêng RSA.** Chỉ nằm trên thẻ.
- Thẻ là nguồn gốc của hồ sơ; `members` là bản sao. Ghi vào `members` khi: phát hành thẻ, đọc hồ sơ từ thẻ, lưu hồ sơ (cần đã đọc hồ sơ để biết mã thẻ). Lỗi database lúc đó chỉ **cảnh báo** trong banner, thao tác trên thẻ vẫn thành công.
- Quy tắc tin cậy giữ nguyên: mã thẻ đã có khóa A thì từ chối khóa B; đăng ký lại cùng khóa là hợp lệ.
- `members` có khóa ngoại tới `cards`: khách chỉ lưu được cho thẻ đã đăng ký khóa.

## Mã nguồn
`Db` (kết nối), `Schema` (tạo và nâng cấp bảng), `TrustStore` (khóa tin cậy), `MemberRepository`, `UserStore`, `PhotoStore`, `ShopStore` (SQL phòng, phiên, giao dịch), `ShopService` (nghiệp vụ, kiểm quyền).

## Xem dữ liệu
```powershell
docker exec musicbox_mysql mysql -umusicbox -pmusicbox_demo musicbox -e "SELECT * FROM members;"
```
