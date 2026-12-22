# Tiến độ

## P0 — xong
- Probe thuật toán trên simulator JCIDE: AES-128 CBC/ECB, RSA-2048 keygen, SHA-256, SECURE_RANDOM đều chạy (JCIDE shell + PC/SC, 9 byte `00`).
- Kênh PC/SC tới simulator hoạt động (cần bật *use port/PC/SC* và restart simulator). Không cần phương án B.
- Đã tạo spec.md, apdu-spec.md, .gitignore, git init.

## P1 — test thẻ thật đạt, chờ user thử UI và duyệt M1
- Applet `smart_card_music_box/src/smart_card/smart_card.java`: build + convert 2.2.2 sạch, đã cài vào simulator JCIDE.
- Test tích hợp `scripts/test.sh` (loại: **JCIDE simulator qua PC/SC, thẻ thật mô phỏng**): **23/23 đạt** ngày 2026-12-03. Gồm: phát hành, không phát hành lại, PIN sai/đúng, khóa sau 3 lần, đổi PIN, hồ sơ tiếng Việt, mất xác thực khi chọn lại applet, không vượt khóa bằng INIT/CHANGE_PIN.
- Desktop `host-application/` biên dịch và khởi động không lỗi; **chưa thử UI bằng tay** (đang chờ user).
- Chưa kiểm chứng: dữ liệu còn sau reset simulator (simulator chạy `-reset`).
- Còn thiếu để đóng P1: user đọc `docs/defense/P1.md` và làm bài tự kiểm tra; `demo-script.md`, `qa.md`, `theory-map.md`.

## M1
- User duyệt giao diện (2026-12-03), yêu cầu làm tiếp.

## P2–P4 — test thẻ đạt 42/42, chờ user demo và duyệt M2 (2026-12-04)
- AES-128-CBC, RSA-2048, trang "Bảo mật thẻ", TrustStore.
- Chạy thật trên simulator JCIDE (PC/SC): phần P1 + 2 kiểm tra đầu P2 đạt qua test; xác thực RSA đúng/sửa chữ ký và ghi/đọc hồ sơ tên dài đạt qua chương trình thử riêng.
- Đã sửa sau đó: GET_ENCRYPTED_DATA đổi INS 0x60 -> 0x14 (6x cấm trên T=0).
- **Chạy trọn bộ `scripts/test.sh` trên JCIDE simulator (PC/SC): 42/42 đạt.** Log (PIN đã che): `docs/evidence/test-M2-2026-12-04.log`.
- Lần chạy đầu ngay sau restart simulator lỗi SCARD_E_PROTO_MISMATCH, chạy lại thì đạt; chưa rõ nguyên nhân.
- Còn lại cho M2: user demo theo demo-script, chụp ảnh UI; UI chưa được kiểm tự động trên thẻ.
- Tài liệu: docs/defense/P2-P4.md, qa.md, demo-script.md, theory-map.md; scripts/reset-demo.bat.

## Sửa theo góp ý của cô (2026-12-06) — host đã build + test không cần thẻ; applet CHƯA build/test trên JCIDE
- Mã thẻ có quy tắc `MB` + 5 số thứ tự + Luhn; SĐT VN 10 số, chuẩn hóa +84; kiểm ở host và applet.
- PIN mặc định `123456` do thẻ đặt, cờ "phải đổi PIN" (6986 tới khi đổi), PIN mới không được yếu.
- Phân quyền: đăng nhập, vai trò Quản trị/Nhân viên, két RSA niêm phong PUK của thẻ.
- Mở khóa thẻ bằng PUK (lệnh 0x23), đối chiếu ảnh thành viên (lưu DB), nhập lại mật khẩu.
- Test: `scripts\test-profile.bat` (19), `test-auth.bat` (21), `test-photo.bat` (8) chạy được ngay. `scripts/test.sh` (thẻ thật) đã cập nhật nhưng cần build lại applet trong JCIDE, cài lại, reset simulator.
- **Giao thức đổi** (INIT_CARD 85 byte, GET_PIN_TRIES 4 byte, thêm UNBLOCK_PIN): đã cập nhật docs/apdu-spec.md. Thẻ/applet cũ không tương thích.

## P4b, P4c, P5, P6a, P6b, P7a, P7b — code xong, test tự động đạt (2026-12-22)
- Khóa AES bọc bằng PIN và PUK; kênh mã hóa RSA + AES + HMAC; mã thẻ 15 ký tự.
- Ví, nạp tiền có mã xác thực, thanh toán, nhật ký 10 giao dịch, biên nhận thẻ ký, bài yêu thích.
- Phòng, phiên hát, điểm/hạng, VIP, báo mất/thu hồi/cấp lại, báo cáo + CSV, nhật ký thao tác, đổi mật khẩu.
- Nhiều thẻ cùng lúc; bật thẻ giả lập không cần mở JCIDE (`scripts\sim.bat`).
- **Test** (simulator `jcvm_Default.exe` của JCIDE qua TCP, MySQL 8.4 tạm): applet 117/117, nghiệp vụ 53/53, database đạt, quy tắc 18, mã thẻ/SĐT 20, tài khoản 29, ảnh 8. Log: `docs/evidence/test-2026-12-22.log`.
- **Giao diện:** đã chạy tự động trọn luồng trên app thật với tài khoản quản trị và nhân viên, 3 thẻ, database tạm; xem ảnh từng trang.
- Khác kế hoạch: simulator không có RSA-OAEP nên dùng PKCS#1 v1.5; lệnh nạp có thêm điểm để giữ hạng khi cấp lại thẻ.
- **Chưa chạy:** applet mới qua PC/SC của JCIDE; thẻ vật lý; nâng cấp database thật của nhóm (app sẽ hỏi khi mở).
- Còn lại: P8 (nhóm tự làm).
