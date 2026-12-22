# Music Box – thẻ thành viên karaoke bằng Java Card

Thẻ giữ hồ sơ, số dư, điểm và bài hát yêu thích của khách (mã hóa trên thẻ). Phần mềm ở quầy phát hành thẻ, nạp tiền, mở phòng, tính tiền và báo cáo.

## Cần có
Windows, JDK 17, JCIDE ở `C:\JavaCardKit` (chỉ dùng bộ công cụ và simulator đi kèm, không cần mở JCIDE), Docker Desktop.
JDK 17 ở chỗ khác thì đặt biến môi trường `JDK17`.

## Chạy
| Bước | Lệnh |
|---|---|
| 1. Cấu hình (một lần) | Chép `host-application\db.properties.example` thành `host-application\db.properties` |
| 2. Bật database | `docker compose up -d` |
| 3. Bật 3 thẻ giả lập và mở app | `scripts\demo.bat` (hoặc `scripts\demo.bat 5` để có 5 thẻ) |

Bật riêng: `scripts\sim.bat 3` (thẻ) và `scripts\build.bat run` (app). Mỗi thẻ giả lập ở một cổng: 9101, 9102, 9103…
Đóng cửa sổ thẻ giả lập là **mất dữ liệu trên thẻ**; chạy lại thì có thẻ trống mới. Sửa applet xong chạy `scripts\build-applet.bat`.

## Kiểm thử
| Lệnh | Nội dung | Cần |
|---|---|---|
| `scripts\test.bat` | Quy tắc, tài khoản, ảnh, 117 kiểm tra applet trên một thẻ giả lập mới | – |
| `scripts\test-db.bat` | Database và nghiệp vụ trên MySQL tạm + 3 thẻ giả lập; không đụng database thật | Docker |

## Tài liệu
`docs/spec.md` (đặc tả), `docs/apdu-spec.md` (lệnh thẻ), `docs/DATABASE.md`, `docs/defense/` (ôn bảo vệ, kịch bản demo), `PLAN.md`, `PROGRESS.md`.
