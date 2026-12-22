# Database Music Box

MySQL 8.4 chạy bằng Docker. Ứng dụng nối qua JDBC thuần (`mysql-connector-j-9.5.0.jar` trong `host-application/lib/`, giấy phép GPLv2 kèm FOSS exception).

## Chạy
```powershell
docker compose up -d          # trong thư mục smart_card_musicbox; chờ container musicbox_mysql báo healthy
scripts\build.bat run         # app tự đọc host-application\db.properties
scripts\test-db.bat           # kiểm tra lớp database (14 kiểm tra)
docker compose down           # dừng (dữ liệu còn trong volume); thêm -v để xóa sạch dữ liệu
```
- Container nghe ở `127.0.0.1:3307` (không mở ra mạng). Tài khoản demo `musicbox` / `musicbox_demo` nằm trong `docker-compose.yml` và `host-application/db.properties` (file này không lên git; mẫu: `db.properties.example`).
- Không có `db.properties` thì app lưu khóa tin cậy ra file `data/trusted-cards.properties` như trước. Có file mà không kết nối được thì app **báo lỗi và không mở**, không âm thầm chuyển sang file (tránh dữ liệu tin cậy bị chia đôi).
- Sidebar hiện "Lưu trữ: database" hoặc "Lưu trữ: file cục bộ"; rê chuột để xem đích cụ thể.

## Lược đồ (`db/schema.sql`, Docker tự chạy lần đầu)
| Bảng | Cột | Vai trò |
|---|---|---|
| `cards` | `card_id` (PK), `public_key` (RSA X.509 Base64), `issued_at` | Khóa công khai tin cậy, thay `trusted-cards.properties` |
| `members` | `card_id` (PK, FK → cards), `full_name`, `phone`, `registered_on`, `updated_at` | Danh bạ khách, tra cứu khi không có thẻ |
| `users` | `username` (PK), `role` (ADMIN/STAFF), `pw_salt`, `pw_hash` (PBKDF2), `wrapped_key`, `active` | Tài khoản đăng nhập, phân quyền |
| `app_settings` | `k`, `v` | Khóa công khai của két quản trị (`vault.public`) |
| `card_puk` | `card_id` (PK), `sealed` | PUK của thẻ, niêm phong RSA-OAEP: chỉ quản trị mở được |
| `member_photos` | `card_id` (PK), `photo` (JPEG 240x320) | Ảnh đối chiếu khi mở khóa thẻ |

App tự `CREATE TABLE IF NOT EXISTS` bốn bảng mới khi khởi động, nên database tạo từ trước vẫn dùng được. Chế độ file: `data/security.properties` (tài khoản, khóa két, PUK) và `data/photos/*.jpg`.

## Nguyên tắc
- **Không bao giờ lưu PIN, khóa AES, khóa riêng RSA.** Chỉ nằm trên thẻ.
- Thẻ là nguồn gốc của hồ sơ; `members` là bản sao. Ghi vào `members` khi: phát hành thẻ, đọc hồ sơ từ thẻ, lưu hồ sơ (cần đã đọc hồ sơ để biết mã thẻ). Lỗi database lúc đó chỉ **cảnh báo** trong banner, thao tác trên thẻ vẫn thành công.
- Quy tắc tin cậy giữ nguyên: mã thẻ đã có khóa A thì từ chối khóa B; đăng ký lại cùng khóa là hợp lệ.
- `members` có khóa ngoại tới `cards`: khách chỉ lưu được cho thẻ đã đăng ký khóa.

## Mã nguồn
`Db.java` (cấu hình và kết nối), `TrustStore.java` (hai nơi lưu: file hoặc database, cùng giao diện), `MemberRepository.java` (bảng `members`). `CardService` và `ApduCommands` không đổi.

## Xem dữ liệu
```powershell
docker exec musicbox_mysql mysql -umusicbox -pmusicbox_demo musicbox -e "SELECT * FROM members;"
```
