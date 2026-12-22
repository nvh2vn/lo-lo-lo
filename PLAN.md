# Music Box Smart Card — Implementation Plan (v3)

> Bản v1 giữ ở `PLAN.v1.md`. v2 sửa: spike kết nối sớm, tích hợp thẻ thật từ phase đầu, bậc dự phòng thuật toán, tách MVP / mở rộng, định nghĩa khâu phát hành, thêm yếu tố "music" tối thiểu.
> v3 (giữ nguyên nghiệp vụ): tối ưu cho buổi bảo vệ — code dễ đọc và dễ giải thích, tài liệu "hiểu để trả lời" sau mỗi phase, log APDU hiển thị trên UI, dữ liệu demo dựng lại được, bộ câu hỏi ôn tập, chương nối lý thuyết môn học (mục 11).

## 1. Mục tiêu và phạm vi

Hệ thống thẻ thành viên cho Music Box (karaoke mini): phát hành thẻ, PIN, hồ sơ mã hóa, xác thực thẻ, ví trả trước, thanh toán phiên hát, lịch sử giao dịch.
Không làm phát nhạc thật hay điều khiển thiết bị. Yếu tố "music" ở mức dữ liệu: danh mục bài hát có giá (DB) và danh sách bài yêu thích lưu trên thẻ (xem mục 3, quyết định D4).

### Mốc nghiệm thu
| Mốc | Yêu cầu | Phase |
|---|---|---|
| M1 | Giao diện desktop, mô tả nghiệp vụ, tạo/đổi/kiểm tra PIN + giới hạn nhập sai, lưu thông tin lên thẻ | P0–P1 |
| M2 | Giữ M1 + mã hóa dữ liệu thẻ bằng AES + xác thực thẻ bằng RSA | P2–P4 |
| Cuối kỳ | Desktop ↔ thẻ, CSDL, chức năng đã chốt, báo cáo Word + PowerPoint | P5–P8 |

### Phân loại chức năng (cập nhật 22/12/2026)
Mốc cuối kỳ yêu cầu đủ chức năng đã mô tả trong bài toán, nên phạm vi bám theo 11 chức năng ở `docs/spec.md` mục 2.

| Nhóm | Chức năng | Trạng thái | Phase |
|---|---|---|---|
| Đã có code | Phát hành, PIN, PUK, hồ sơ AES, RSA, phân quyền, ảnh, DB thẻ + khóa công khai | Xong, có log test trên simulator | P1–P4 |
| Bắt buộc | Khóa AES bọc bằng PIN, mã thẻ mới | Xong, test đạt 22/12/2026 | P4b |
| Bắt buộc | Mã hóa dữ liệu trao đổi thẻ ↔ host bằng khóa phiên trao qua RSA | Xong, test đạt 22/12/2026 | P4c |
| Bắt buộc | Số dư, nạp tiền, thanh toán, lịch sử | Xong, test đạt 22/12/2026 | P6a |
| Bắt buộc | Phòng, phiên hát, tính tiền theo giờ | Xong, test đạt 22/12/2026 | P6b |
| Bắt buộc theo spec | Khóa/thu hồi thẻ, báo cáo doanh thu, tích điểm + hạng, phòng VIP theo hạng | Xong, test đạt 22/12/2026 | P7a |
| Bắt buộc | Báo cáo Word, PowerPoint, demo | Nhóm tự làm | P8 |
| Theo ghi chú của cô | Demo nhiều thẻ cùng lúc | Xong | P7c |
| Theo ghi chú của cô | Bài thực hành tổng hợp, phân công | Có khung, nhóm điền | P7c |
| Nếu còn thời gian | Danh sách/tìm kiếm thành viên, danh mục bài hát, bài yêu thích, thẻ ký biên nhận | Xong, test đạt 22/12/2026 | P7b |

Nếu trễ lịch, cắt P7b trước, rồi tới phòng VIP, rồi tích điểm + hạng. Chức năng nào bị cắt thì phải bỏ khỏi `spec.md` và báo cáo, và hỏi giảng viên trước.

## 2. Công nghệ và ràng buộc
- JCIDE là môi trường build và giả lập chính. jCardSim **chỉ** được dùng theo phương án B (mục 4), không thay thế JCIDE khi lấy bằng chứng nghiệm thu.
- Java Card SDK / JDK: xác định từ JCIDE và project mẫu trước khi chọn. Applet không dùng API Java SE, không `int`/`String`/`List`, không cấp phát trong `process()`.
- Desktop: Java Swing, FlatLaf nếu tương thích, build bằng `scripts/build.bat`, MySQL 8.4 qua Docker (thay cho SQLite dự kiến ban đầu).
- Giao tiếp APDU: kênh cụ thể (PC/SC, socket, adapter) do spike P0 quyết định, không giả định.
- Git: `git init` + `.gitignore` ở P0. Không commit PIN thật, khóa bí mật, dữ liệu cá nhân, file cấu hình chứa bí mật.

### Bậc dự phòng thuật toán (mỗi lần hạ bậc phải được người dùng duyệt và ghi vào báo cáo)
| Chức năng | Bậc 1 (ưu tiên) | Bậc 2 | Bậc 3 |
|---|---|---|---|
| AES | AES-128 CBC, IV ngẫu nhiên mỗi lần ghi, padding tự cài nếu chỉ có NOPAD | AES-128 ECB (ghi rõ hạn chế) | — |
| RSA | RSA-2048 + SHA-256 trên thẻ | RSA-1024 | Host băm SHA-256, thẻ ký bản băm đã dựng sẵn (NOPAD) |
| Số ngẫu nhiên | `RandomData.ALG_SECURE_RANDOM` | `ALG_PSEUDO_RANDOM` (ghi rõ) | — |

## 3. Quyết định cần người dùng chốt (mặc định áp dụng nếu chưa trả lời)
| # | Câu hỏi | Mặc định |
|---|---|---|
| D1 | Phiên bản JCIDE, SDK, JDK (kết quả `java -version`, `javac -version`) | Lấy từ máy ở P0 |
| D2 | Yêu cầu của giảng viên về AES: khóa gắn PIN hay khóa ngẫu nhiên trên thẻ? | **Đổi ngày 22/12/2026:** khóa dữ liệu (DEK) ngẫu nhiên sinh trên thẻ, lưu dạng đã mã hóa AES bằng khóa dẫn xuất từ PIN (KEK). Chi tiết ở P4b |
| D3 | Cách desktop giao tiếp JCIDE theo yêu cầu giảng viên (nếu có) | Theo kết quả spike P0 |
| D4 | Yếu tố "music" | Danh mục bài hát có giá trong DB (P5) + 3–5 bài yêu thích lưu trên thẻ (mở rộng) |
| D5 | Hạn nghiệm thu M1, M2, cuối kỳ | M1: 30/11/2026. M2: 14/12/2026. Cuối kỳ: dự kiến 28/12/2026 |
| D6 | Đơn vị tiền | VND, số dư 4 byte (hai `short` ghép), không làm tròn nghìn đồng |
| D7 | Chính sách điểm (mở rộng) | 1 điểm / 10.000đ thực trả; Member 0–99, Silver 100–499 giảm 5%, Gold 500–999 giảm 10%, Platinum ≥1.000 giảm 15% |
| D8 | Quy tắc mã thẻ | Đơn vị cấp (4) + ngày cấp YYMMDD (6) + thứ tự cấp trong ngày (4) + số kiểm tra Luhn (1) = 15 ký tự. Ví dụ dạng `HN01` `261222` `0001` + số kiểm tra. Mã đơn vị `HN01` là tạm, chờ người dùng chốt |
| D9 | Hàm dẫn xuất khóa từ PIN (giảng viên cho tùy chọn) | SHA-256 lặp N vòng với salt ngẫu nhiên, lấy 16 byte đầu. N = 500 |
| D10 | Giới hạn tiền | Số dư tối đa 10.000.000đ; mỗi giao dịch 1.000đ–5.000.000đ |
| D11 | Giá phòng (số liệu demo) | Thường 60.000đ/giờ, VIP 120.000đ/giờ; tính theo phút, làm tròn lên, tối thiểu 30 phút; tiền làm tròn lên 1.000đ |
| D12 | Phòng VIP | Từ hạng Gold trở lên |
| D13 | Ai được nạp tiền | Nhân viên và quản trị; khách nhập PIN và thẻ kiểm mã xác thực (MAC) của quầy |
| D14 | Thẻ mất | Khóa mã thẻ trong DB, phát hành thẻ mới; quản trị chuyển số dư cuối cùng theo DB |
| D15 | Mã hóa trao đổi thẻ ↔ host | Host mã hóa bí mật phiên bằng khóa công khai của thẻ; thẻ giải mã bằng khóa riêng; dữ liệu sau đó mã hóa AES + MAC. Simulator không hỗ trợ OAEP nên dùng PKCS#1 v1.5, thẻ không báo lỗi đệm |

### Ba loại khóa theo yêu cầu (22/12/2026)
| # | Yêu cầu | Cách làm | Nơi lưu | Phase |
|---|---|---|---|---|
| 1 | Khóa riêng RSA để mã hóa trao đổi dữ liệu với host | Mở bí mật phiên do host gửi; đồng thời ký thử thách để chứng minh thẻ thật | Khóa riêng: chỉ trên thẻ. Khóa công khai: DB | P3 (ký, đã có), P4c (trao đổi) |
| 2 | Khóa AES để mã hóa thông tin | DEK ngẫu nhiên, mã hóa hồ sơ, ví, lịch sử | Trên thẻ, chỉ ở dạng đã bọc | P4b |
| 3 | Khóa sinh từ PIN để mã hóa khóa AES | KEK = hàm dẫn xuất(PIN, salt), bọc DEK | Không lưu, tính lại mỗi lần nhập PIN | P4b |

## 4. Quy tắc xử lý khi JCIDE không nối được desktop
1. P0 có một spike giới hạn thời gian (đề xuất tối đa 2–3 ngày) để tìm kênh APDU thật tới simulator JCIDE.
2. Nếu có kênh: dùng kênh đó cho mọi phase.
3. Nếu không có: **phương án B** — (a) jCardSim chạy test tự động và demo desktop, gắn nhãn rõ "jCardSim"; (b) cùng applet vẫn build/cài/chạy APDU thủ công trong JCIDE để lấy log và ảnh làm bằng chứng; (c) hỏi giảng viên có chấp nhận không. Phải được người dùng duyệt trước khi áp dụng.
4. Báo cáo luôn ghi rõ phần nào chạy trên JCIDE, phần nào trên jCardSim hoặc mock.

## 5. Quy tắc cho Claude Code
- Đầu mỗi phiên: đọc PLAN.md, CLAUDE.md, PROGRESS.md; kiểm tra repo.
- Tạo `CLAUDE.md` (quy tắc làm việc), `PROGRESS.md` (tiến độ + kết quả test), `BLOCKERS.md` (vấn đề mở). Chỉ tạo thêm tài liệu khi có phase cần.
- Làm một phase mỗi lần. Trước phase: nêu file dự kiến sửa, giả định, cách kiểm thử. Không sang phase mới khi chưa được người dùng chấp thuận.
- Không báo pass khi chưa chạy. Ghi rõ loại test: unit desktop / mock / jCardSim / JCIDE / thẻ thật. Mock và jCardSim không được tính là tích hợp JCIDE.
- Không ghi đè project mẫu, không tự cài phần mềm hay đổi môi trường hệ thống khi chưa hỏi.
- Khi cần người dùng thao tác JCIDE (build/install/select/gửi APDU), đưa hướng dẫn từng bước và yêu cầu log thật, đã che PIN/khóa.
- Commit nhỏ cuối phase nếu người dùng cho phép.

### Quy tắc viết code để dễ bảo vệ
- **Đơn giản hơn khéo léo:** applet là một lớp chính, `process()` là một `switch` theo INS gọi tới từng hàm xử lý ngắn (mỗi hàm một lệnh). Không dùng design pattern, reflection, generic phức tạp hay thư viện ngoài khi không thật cần.
- **Hằng số có tên:** INS, status word, offset, độ dài đặt thành hằng có tên (`INS_VERIFY_PIN`, `MAX_NAME_LEN`…), không để số ma thuật.
- **Comment tiếng Việt** ở đầu mỗi hàm applet: lệnh APDU nào, điều kiện trước (đã xác thực PIN chưa…), dữ liệu vào/ra, status word trả về, và kiến thức môn học liên quan (EEPROM/RAM, giao dịch nguyên tử, ép kiểu `short`…).
- **Host tách lớp rõ, ít tầng:** UI (Swing) → Service (nghiệp vụ) → CardTransport (gửi APDU) / Repository (MySQL). Một lớp `ApduCommands` duy nhất tạo mọi APDU để dễ chỉ vào khi bị hỏi.
- **Tên biến, tên lớp tiếng Anh nhất quán; thông báo UI tiếng Việt.**
- Mỗi thay đổi lớn phải giải thích được trong 2–3 câu; nếu không giải thích gọn được thì đơn giản hóa lại.

## 6. Cấu trúc dự kiến
```text
MusicBox-SmartCard/
  PLAN.md  PLAN.v1.md  CLAUDE.md  PROGRESS.md  BLOCKERS.md
  card-applet/        # giữ cấu trúc project JCIDE thực tế
  host-application/   # Swing, service, transport, security, repository
  database/           # schema, migration, seed giả lập (từ P5)
  tests/              # test host, vector APDU, hướng dẫn test JCIDE
  docs/
    spec.md           # yêu cầu, use case, dữ liệu thẻ, vòng đời, threat model
    apdu-spec.md      # lệnh, status word, quyền từng lệnh
    test-plan.md      # ca kiểm thử + kết quả
    report/           # nguồn cho báo cáo Word / slide
    defense/          # tài liệu ôn bảo vệ (mục 11)
      P1.md P2.md …   # "hiểu để trả lời" cho từng phase
      qa.md           # bộ câu hỏi – trả lời ôn tập
      demo-script.md  # kịch bản demo từng bước
      theory-map.md   # nối lý thuyết môn học ↔ code
  scripts/            # reset dữ liệu demo, build nhanh
```

### Sản phẩm bắt buộc cuối mỗi phase (từ P1)
`docs/defense/Px.md`, tối đa 2 trang, gồm:
1. Phase này làm gì, bằng 3–5 câu dễ hiểu.
2. Luồng chính dạng sơ đồ text: UI → Service → APDU (hex mẫu) → applet → phản hồi.
3. 3–5 đoạn code quan trọng nhất: file:dòng, giải thích từng dòng khó.
4. Kiến thức môn học áp dụng (bài nào trong slide).
5. 5–10 câu hỏi giảng viên có thể hỏi kèm câu trả lời ngắn; bổ sung vào `qa.md`.
6. Bài tự kiểm tra: người dùng tự sửa một chi tiết nhỏ (ví dụ đổi số lần thử PIN từ 3 lên 5) và chạy lại test, để chắc chắn hiểu code.

Phase chỉ được coi là xong khi người dùng đã đọc `Px.md` và làm bài tự kiểm tra.

## 7. Các phase

### P0 — Spike kết nối, khảo sát, đặc tả (→ M1 chuẩn bị)
- Kiểm tra SDK/JDK/JCIDE, build và SELECT applet mẫu, có log thật.
- **Spike kết nối:** tìm kênh APDU tới simulator (PC/SC, socket, adapter). Thử gửi SELECT từ chương trình Java nhỏ. Kết luận: có kênh / dùng phương án B.
- **Probe thuật toán:** applet thử nghiệm kiểm tra AES-128, RSA-2048, SHA-256, SECURE_RANDOM, độ lớn EEPROM/transient trên simulator → chọn bậc ở bảng mục 2.
- Viết `docs/spec.md` và `docs/apdu-spec.md`: AID, UTF-8, giới hạn độ dài, byte order, status word, quyền từng lệnh, vòng đời thẻ (blank → issued → locked), **quy trình phát hành** (xem mục 8).
- `git init`, `.gitignore`, CLAUDE.md, PROGRESS.md, BLOCKERS.md.
- Nghiệm thu: SELECT thành công có log; kết luận kênh kết nối; bảng bậc thuật toán đã chốt; người dùng duyệt spec.

### P1 — Applet PIN + desktop trên transport thật (→ M1)
- Applet: INIT_CARD một lần, lưu mã thành viên, tên, điện thoại, ngày đăng ký (có version, giới hạn byte). OwnerPIN 6 số, 3 lần thử, đổi PIN cần PIN cũ, reset xác thực khi deselect. Kiểm tra CLA/INS/P1/P2/Lc, xử lý lỗi rõ ràng.
- Desktop Swing: màn hình kết nối, phát hành, thông tin, PIN. `CardTransport` interface với adapter thật (theo P0) và mock (chỉ cho UI, hiển thị rõ nhãn MOCK).
- **Bảng log APDU** trên UI (bật/tắt được): mỗi lệnh hiện tên lệnh, APDU gửi, phản hồi, status word và ý nghĩa tiếng Việt; PIN/khóa được che. Đây là công cụ chính khi demo để chỉ cho giảng viên thấy thẻ thực sự xử lý.
- Nghiệm thu: init/read/update, PIN đúng/sai/đổi, khóa sau 3 lần, từ chối đọc khi chưa xác thực, không init lại để vượt khóa, dữ liệu còn sau reset simulator (nếu hỗ trợ). Chạy qua UI + log thật. Có `demo-script.md` phần M1 và script reset dữ liệu demo. **Dừng, người dùng duyệt M1.**

### P2 — AES trên thẻ
- Sinh khóa AES lúc phát hành, không xuất khóa. Mã hóa/giải mã trong applet; lưu ciphertext + IV trong EEPROM; không lưu plaintext song song; transient buffer cho plaintext, xóa sau dùng.
- Dùng bậc đã chốt ở mục 2. MAC/AEAD là tùy chọn; nếu bỏ qua, ghi rõ không bảo đảm toàn vẹn.
- Lệnh debug đọc ciphertext chỉ có trong bản demo (build flag), tắt ở bản cuối.
- UI thêm: tab hiển thị ciphertext/IV (che khóa).
- Nghiệm thu: round-trip tiếng Việt, ghi cùng plaintext hai lần ra ciphertext khác nhau, đọc đúng sau reset, từ chối khi chưa xác thực PIN, test biên độ dài/padding, test vector AES.

### P3 — RSA xác thực thẻ
- Sinh key pair trên thẻ một lần trong lúc phát hành; private key không xuất; không cho sinh lại. Đăng ký public key vào file tin cậy trên host trong **phiên phát hành** (mục 8).
- Xác thực: host sinh nonce 32 byte bằng `SecureRandom`; thẻ ký (domain tag + nonce); host kiểm tra bằng public key đã đăng ký, không nhận khóa mới lúc xác thực.
- Nghiệm thu: chữ ký đúng pass; nonce khác, chữ ký bị sửa, khóa sai, thẻ chưa đăng ký, chữ ký cũ với nonce mới đều fail. Chữ ký ở phase này chỉ chứng minh thẻ thật, không bảo mật kênh APDU (kênh làm ở P4c) và không chống relay.

### P4 — Hợp nhất và nghiệm thu M2
- Ghép PIN + AES + RSA trong UI, thông báo lỗi rõ ràng, màn hình kỹ thuật (ciphertext, IV, challenge, chữ ký, kết quả verify; che PIN/khóa).
- Chạy end-to-end, lưu log APDU đã che bí mật, ảnh kết quả, hướng dẫn chạy, kịch bản demo. Hồi quy M1.
- Cập nhật `demo-script.md` phần M2 và `qa.md` (câu hỏi về AES/RSA thường gặp nhất khi bảo vệ).
- Nghiệm thu: toàn bộ M1 + M2 có bằng chứng; người dùng tự demo được M2 theo kịch bản. **Dừng, người dùng duyệt M2.**

### P4b — Bọc khóa AES bằng PIN và mã thẻ mới (xong 22/12/2026)
Lý do: yêu cầu nhóm nhận được ngày 22/12/2026. Làm trước ví tiền vì đổi bố cục dữ liệu trên thẻ.

**Hai khóa**
- DEK: AES-128 ngẫu nhiên, sinh trên thẻ lúc phát hành, mã hóa hồ sơ (CBC, IV mới mỗi lần ghi như hiện tại).
- KEK: dẫn xuất từ PIN theo D9, chỉ dùng để mã hóa DEK. Không lưu KEK.
- EEPROM lưu: `saltPin`, `AES(KEK_PIN, DEK)`, `saltPuk`, `AES(KEK_PUK, DEK)`, IV + hồ sơ đã mã hóa. Không lưu DEK dạng rõ.
- DEK đã giải mã chỉ nằm ở khóa transient (`TYPE_AES_TRANSIENT_DESELECT`), mất khi rút thẻ hoặc chọn lại applet.

**Luồng**
| Lệnh | Xử lý khóa |
|---|---|
| INIT_CARD | Sinh DEK, bọc một bản bằng PIN mặc định và một bản bằng PUK |
| VERIFY_PIN | `OwnerPIN` đúng thì tính KEK, giải mã DEK vào RAM |
| CHANGE_PIN | Mở DEK bằng PIN cũ, bọc lại bằng PIN mới với salt mới; hồ sơ không phải mã hóa lại |
| UNBLOCK_PIN (mất PIN) | Mở DEK bằng PUK, bọc lại bằng PIN mặc định, bắt khách đổi PIN |

- Đổi PIN và bản bọc DEK phải nằm trong cùng một giao dịch nguyên tử; tính khóa xong mới `beginTransaction`.
- Giữ `OwnerPIN` (3 lần thử): PIN 6 số chỉ có 1 triệu khả năng nên KDF không thay được giới hạn nhập sai.

**Mã thẻ (D8)**
- Lưu ngoài phần mã hóa, vì xác thực RSA cần đọc mã trước khi khách nhập PIN.
- Đổi 8 -> 15 ký tự ở applet, `Profile`, `ApduCommands`, 4 bảng DB, ảnh và test. Thứ tự đếm lại theo từng đơn vị và từng ngày, tối đa 9999.
- Thẻ cũ phải phát hành lại. Xóa hoặc chuyển đổi DB demo cũ: hỏi người dùng trước.

**Sửa kèm**
- Ngắt kết nối phải xóa form hồ sơ, và chỉ cho lưu khi mã thẻ trong đầu đọc khớp thẻ vừa đọc (hiện có thể ghi hồ sơ thẻ A lên thẻ B).
- Cập nhật chữ cũ ở trang Tổng quan, `spec.md`, `apdu-spec.md`, `demo-script.md`, tài liệu ôn bảo vệ.

**Nghiệm thu (thẻ mới trên JCIDE, lưu log)**
- Đọc hồ sơ đúng sau đổi PIN, sau mở khóa bằng PUK và sau khi chọn lại applet.
- Chưa nhập PIN thì không đọc được; sau UNBLOCK_PIN, PIN cũ không dùng được.
- Đọc mã thẻ và xác thực RSA được khi chưa nhập PIN; mã sai đơn vị, ngày hoặc Luhn bị từ chối.
- Hồi quy toàn bộ `CardFlowTest`.

**Giới hạn ghi vào báo cáo:** ai chép được toàn bộ EEPROM có thể dò PIN ngoại tuyến; thẻ chưa đổi PIN mặc định thì lớp bọc gần như không có tác dụng.

### P4c — Mã hóa dữ liệu trao đổi bằng khóa phiên RSA (xong 22/12/2026)
RSA-2048 chậm và chỉ mã hóa được gói nhỏ, nên chỉ dùng để trao bí mật phiên; dữ liệu từng lệnh mã hóa bằng AES.

**Mở kênh**
1. Host đọc mã thẻ, lấy khóa công khai đã đăng ký trong DB (không lấy từ thẻ), xác thực thẻ bằng chữ ký như P3.
2. Host sinh bí mật ngẫu nhiên 32 byte, mã hóa bằng khóa công khai của thẻ, gửi OPEN_CHANNEL. Gói 256 byte vượt Lc tối đa 255 nên chia hai lệnh 128 byte.
3. Thẻ giải mã bằng khóa riêng, sinh 16 byte ngẫu nhiên, trả về kèm MAC xác nhận.
4. Hai bên tính `K_enc`, `K_mac` bằng SHA-256(nhãn, bí mật, số ngẫu nhiên của thẻ). Phiên nào cũng có khóa mới, ghi lại phiên cũ để phát lại sẽ không khớp.

**Lệnh trong kênh**
- Data = AES-128-CBC(`K_enc`) + 16 byte MAC (HMAC-SHA256 cắt ngắn) trên tiêu đề lệnh, số đếm và bản mã. Phản hồi có dữ liệu cũng làm như vậy.
- Số đếm tăng sau mỗi lệnh, dùng để tạo IV và chống gửi lại. MAC sai thì trả `6988` và đóng kênh.
- Khóa phiên chỉ ở RAM transient, mất khi rút thẻ hoặc chọn lại applet.
- Bắt buộc qua kênh: INIT_CARD, GET_INFO, UPDATE_INFO, VERIFY_PIN, CHANGE_PIN, UNBLOCK_PIN và các lệnh ví ở P6a. Chưa mở kênh thì trả `6987`.
- Không cần kênh: SELECT, GET_CARD_ID, GET_PIN_TRIES, GENERATE_RSA_KEY, GET_PUBLIC_KEY, SIGN_CHALLENGE, OPEN_CHANNEL, GET_ENCRYPTED_DATA.

**Đổi thứ tự phát hành:** GENERATE_RSA_KEY (khi thẻ còn trống) -> GET_PUBLIC_KEY -> mở kênh -> INIT_CARD, để hồ sơ và PUK không đi dạng rõ. Lần này khóa công khai lấy trực tiếp từ thẻ trống, nên phải phát hành ở quầy tin cậy.

**Giao diện:** nhật ký APDU hiện bản mã thật; trang Bảo mật có mục so sánh trước/sau mã hóa bằng dữ liệu mẫu, không hiện PIN hay khóa phiên.

**Nghiệm thu:** PIN và hồ sơ không xuất hiện dạng rõ trong log APDU; sửa một bit bản mã hoặc MAC bị từ chối; gửi lại lệnh cũ bị từ chối; mở kênh với khóa của thẻ khác thất bại; chưa mở kênh thì các lệnh bắt buộc bị từ chối; hai phiên cùng dữ liệu cho bản mã khác nhau.

**Giới hạn ghi vào báo cáo:** một cặp RSA dùng cho cả ký và giải mã (thực tế nên tách hai cặp); thẻ không xác thực máy quầy khi mở kênh, nên nạp tiền vẫn cần `K_topup`; không chống tấn công chuyển tiếp (relay).

### P5 — Database và thành viên (MVP)
- Ưu tiên (22/12/2026): giảng viên quan tâm DB lưu mã thẻ và khóa công khai (đã có ở bảng `cards`), không quan tâm thông tin người dùng. Trang danh sách/tìm kiếm thành viên làm sau P6.
- Đã có (MySQL): `cards`, `members`, `users`, `app_settings`, `card_puk`, `member_photos`. Bảng phòng, phiên, giao dịch thêm ở P6–P7.
- Đăng nhập nhân viên/admin (password hash phù hợp), quản lý/tra cứu thành viên, trạng thái thẻ, danh mục bài hát có giá. DB không lưu PIN hay private key.
- Nghiệm thu: CRUD, phân quyền, liên kết thẻ ↔ thành viên đúng, dữ liệu còn sau restart.

### P6a — Ví trên thẻ: số dư, nạp tiền, thanh toán, lịch sử (bắt buộc)
**Dữ liệu trên thẻ** (mã hóa bằng DEK của P4b)
- Khối ví: số dư 4 byte, số thứ tự giao dịch (counter) 2 byte, điểm 2 byte.
- Nhật ký vòng 10 giao dịch gần nhất, mỗi bản ghi 16 byte: counter 2, loại 1, số tiền 4, số dư sau 4, thời gian 5.
- Số 4 byte xử lý bằng hai `short` (so sánh không dấu, cộng/trừ có nhớ, chống tràn), không dùng `int`.

**Lệnh**
| Lệnh | Điều kiện | Xử lý trên thẻ |
|---|---|---|
| TOPUP | PIN + MAC nạp tiền đúng | Kiểm counter, MAC nạp tiền, giới hạn tiền; cộng số dư |
| PAY | PIN | Kiểm counter, số tiền, đủ số dư; trừ tiền, cộng điểm |
| GET_WALLET | PIN | Trả số dư, điểm, counter |
| GET_HISTORY | PIN | Trả tối đa 10 giao dịch gần nhất |

- Số dư, điểm, counter và nhật ký ghi trong cùng một giao dịch nguyên tử.
- Số tiền, thời gian do máy quầy gửi; thẻ không có đồng hồ nên không kiểm được thời gian.

**Chống tự nạp tiền**
- Mỗi thẻ có khóa nạp riêng `K_topup = HMAC(K_master, mã thẻ)`, ghi xuống thẻ lúc phát hành.
- MAC nạp tiền (khác MAC của kênh P4c) = HMAC-SHA256 trên (nhãn lệnh, mã thẻ, loại, counter kế tiếp, số tiền, thời gian, điểm). Điểm chỉ khác 0 khi chuyển từ thẻ mất, để khách giữ hạng. Gửi lại lệnh cũ sẽ sai counter.
- `K_master` chỉ lưu dạng đã bọc bằng mật khẩu từng tài khoản, theo cách `Vault` đang làm. Tài khoản cũ phải tạo lại hoặc bọc bổ sung.

**DB và mất kết nối**
- Bảng `transactions`: mã thẻ, counter, loại, số tiền, số dư sau, phiên hát, nhân viên, thời gian, trạng thái; UNIQUE (mã thẻ, counter).
- Ghi `PENDING` trước khi gửi lệnh, xong chuyển `DONE`. Nếu mất kết nối, đọc counter và lịch sử trên thẻ để đối soát; không tự gửi lại lệnh.

**Giao diện:** trang Ví (số dư, nạp tiền, lịch sử trên thẻ và trong DB).

**Nghiệm thu:** nạp/trả đúng; thiếu tiền; số tiền 0 hoặc vượt giới hạn; tràn số; chưa nhập PIN; MAC sai; gửi lại lệnh cũ; rút thẻ giữa chừng rồi đối soát; đủ 11 giao dịch thì bản ghi cũ nhất bị thay.

### P6b — Phòng và phiên hát (bắt buộc)
- Bảng `rooms` (tên, loại, giá/giờ, trạng thái) và `sessions` (phòng, mã thẻ, giờ vào, giờ ra, đơn giá lúc mở, tiền gốc, giảm giá, thực trả, trạng thái).
- **Mở phiên:** xác thực thẻ RSA -> kiểm thẻ không bị khóa -> kiểm phòng trống và quyền VIP -> ghi giờ vào. Một thẻ chỉ có một phiên đang mở.
- **Đóng phiên:** tính tiền theo D11 -> trừ ưu đãi hạng -> khách nhập PIN -> PAY -> đóng phiên. Thiếu tiền thì nạp thêm rồi thanh toán lại, phiên vẫn mở.
- Quản trị thêm/sửa/ngưng phòng và giá. Đổi giá không ảnh hưởng phiên đang mở.
- Demo không cần chờ một giờ: hàm tính tiền nhận giờ vào/ra làm tham số, test bằng dữ liệu mẫu.
- **Nghiệm thu:** 0, 30, 31, 60, 61 phút; phiên qua nửa đêm; phòng đang dùng; thẻ có hai phiên; thiếu tiền; thanh toán lỗi không làm mất phiên.

### P7a — Nghiệp vụ còn lại theo spec
- **Tích điểm, hạng (D7):** thẻ cộng điểm trong lệnh PAY; nạp tiền không được điểm. Hạng tính từ điểm; ưu đãi dùng hạng trước lần thanh toán.
- **Phòng VIP (D12):** app kiểm khi mở phiên.
- **Khóa/thu hồi thẻ:** cột trạng thái trong `cards` (ACTIVE, LOST, REVOKED), kèm lý do và người thực hiện. Thẻ không ACTIVE bị chặn mở phiên, nạp tiền, thanh toán.
- **Cấp lại thẻ mất (D14):** chỉ quản trị; thẻ mới có mã mới, số dư chuyển bằng giao dịch loại TRANSFER; mỗi thẻ mất chỉ chuyển được một lần.
- **Báo cáo doanh thu:** theo ngày, tháng, phòng; xuất CSV. Doanh thu tính theo tiền thanh toán; tiền nạp hiển thị riêng vì là tiền khách trả trước.
- **Nhật ký thao tác và đổi mật khẩu:** ghi ai phát hành, nạp, mở khóa, thu hồi thẻ; đổi mật khẩu phải bọc lại khóa của tài khoản.
- **Nghiệm thu:** điểm ở biên 99/100, 499/500, 999/1.000; thẻ bị khóa không dùng được dù PIN đúng; tổng báo cáo khớp `transactions`; nhân viên không thu hồi hoặc chuyển số dư được.

### P7b — Nếu còn thời gian
- Danh sách/tìm kiếm thành viên; danh mục bài hát; bài yêu thích trên thẻ; thẻ ký RSA biên nhận thanh toán.

### P7c — Nhiều thẻ, bài thực hành, phân công (xong phần code)
- Mỗi thẻ giả lập là một tiến trình simulator ở một cổng TCP (9101, 9102…). `scripts\sim.bat 3` bật thẻ và cài applet, không cần mở JCIDE.
- App giữ riêng cho từng thẻ: kết nối, kênh mã hóa, trạng thái PIN. Chuyển thẻ bằng tab; "Xác thực tất cả cùng lúc" chạy song song.
- `docs/defense/bai-thuc-hanh.md`: 10 bài gắn với code. `docs/defense/phan-cong.md`: chia phần, nhóm điền tên.

### P8 — Kiểm thử, báo cáo và tập bảo vệ
- **Word:** đặt vấn đề, mô tả bài toán, use case, kiến trúc, thiết kế thẻ và APDU, AES/RSA/bọc khóa, CSDL, giao diện, kết quả test, giới hạn, hướng phát triển.
- **PowerPoint:** khoảng 12–15 slide, có sơ đồ PIN -> khóa bọc -> khóa dữ liệu -> hồ sơ, luồng xác thực RSA và luồng mở kênh mã hóa.
- Bản nộp: chốt với giảng viên việc giữ hay tắt lệnh xem dữ liệu mã hóa (`DEBUG_BUILD`).
- Hồi quy, lỗi APDU, bảo mật, reset simulator, luồng nghiệp vụ, thử trên máy sạch nếu có thể.
- README, UML, apdu-spec, báo cáo Word, slide PowerPoint, danh sách giới hạn hệ thống.
- Báo cáo có chương **"Áp dụng lý thuyết môn học"** lấy từ `theory-map.md` (mục 11).
- Hoàn thiện `demo-script.md`, `qa.md`; quay video demo dự phòng.
- Buổi bảo vệ thử: Claude đóng vai giảng viên hỏi ngẫu nhiên từ `qa.md` và hỏi xoáy vào code; người dùng trả lời không nhìn tài liệu; ghi lại câu trả lời yếu để ôn.
- Nghiệm thu: người dùng tự chạy được dự án, demo theo kịch bản dưới 10 phút, giải thích PIN/AES/RSA, kiến trúc, dữ liệu, giao dịch; báo cáo chỉ ghi kết quả thực tế.

### Lịch (điền khi biết D5)
| Phase | Hạn dự kiến |
|---|---|
| P0 | … |
| P1 (M1) | 30/11/2026 |
| P2–P4 (M2) | 14/12/2026 |
| P4b + P4c | 22–24/12/2026 |
| P6a + P6b | 25/12/2026 |
| P7a | 26/12/2026 |
| P8 (Word, PowerPoint, demo) | 27/12/2026, xong trước buổi 28/12 |
| P7b | Chỉ làm nếu các phase trên xong sớm |

Lịch đề xuất, chưa có ngày dự phòng; thêm P4c nên P6a và P6b dồn vào một ngày. Mỗi phase applet cần người dùng build và chạy trên JCIDE. Làm Word/PowerPoint song song từ P6a nếu nhóm chia được người.

## 8. Khâu phát hành thẻ (cần chốt ở P0)
- Chỉ một chương trình phát hành (issuer tool) làm INIT_CARD và GENERATE_RSA_KEY; hai lệnh này chỉ chạy được khi thẻ ở trạng thái blank và chỉ một lần.
- Từ P4c: sinh khóa RSA và mở kênh mã hóa trước, rồi mới INIT_CARD.
- Public key được lấy và đăng ký vào host **trong cùng phiên phát hành**, trước khi thẻ chuyển sang trạng thái issued. Sau đó host không chấp nhận public key mới cho cùng mã thẻ.
- Khóa/mã quản trị dùng cho nạp tiền (P6) được nạp lúc phát hành; phương án cụ thể nêu trong `docs/spec.md`.
- PIN không còn đi rõ qua APDU: đã có kênh mã hóa (P4c).

## 9. APDU dự kiến (CLA 0x80, chưa phải đặc tả cuối)
| INS | Lệnh | Phase |
|---|---|---|
| 10 | INIT_CARD | P1 |
| 11 | GET_INFO | P1 |
| 12 | UPDATE_INFO | P1 |
| 20 | VERIFY_PIN | P1 |
| 21 | CHANGE_PIN | P1 |
| 22 | GET_PIN_TRIES | P1 |
| 14 | GET_ENCRYPTED_DATA (debug) | P2 |
| 23 | UNBLOCK_PIN | P4 |
| 70 | GENERATE_RSA_KEY (issuance) | P3 |
| 71 | GET_PUBLIC_KEY | P3 |
| 72 | SIGN_CHALLENGE | P3 |
| 73 | OPEN_CHANNEL (P1 = 0/1: hai nửa gói RSA) | P4c |
| 30 / 31 / 32 / 33 | TOPUP / PAY / GET_WALLET / GET_HISTORY | P6a |
| 34 | GET_RECEIPT (thẻ ký biên nhận) | P7b |
| 40 / 41 | GET / SET_FAVORITES | P7b |

Thêm ở P4c: `6987` chưa mở kênh, `6988` MAC của kênh sai. Thêm ở P6a: `6A91` MAC nạp tiền sai, `6A84` vượt giới hạn tiền, `6A90` không đủ số dư, `6A92` sai số thứ tự (tự định nghĩa).

Status word: `9000`, `63Cx`, `6700`, `6982`, `6983`, `6985`, `6A80`, `6A82`, `6A84`, `6A86`, `6B00`, `6D00`, `6E00`, `6F00`. Không đổi protocol giữa host và applet khi chưa cập nhật `docs/apdu-spec.md` và được người dùng duyệt.

## 10. Prompt khởi động Claude Code
Đọc PLAN.md (đặc biệt mục 5 và 11). Chỉ thực hiện P0. Kiểm tra môi trường và project mẫu JCIDE, không giả định phiên bản SDK hay khả năng kết nối simulator. Làm spike kết nối và probe thuật toán, rồi tạo CLAUDE.md, PROGRESS.md, BLOCKERS.md, `docs/spec.md`, `docs/apdu-spec.md`, `git init` + `.gitignore`. Khi cần tôi thao tác JCIDE, hướng dẫn từng bước và yêu cầu log thật. Không sang phase khác khi chưa có kết quả nghiệm thu và chưa được tôi chấp thuận. Báo cáo đã làm, đã kiểm thử, chưa kiểm thử, blocker và bước tiếp theo.

## 11. Chuẩn bị bảo vệ đồ án

### 11.1 Nối lý thuyết môn học với code (`docs/defense/theory-map.md`)
Cập nhật dần theo phase; mỗi dòng trỏ tới file:dòng cụ thể.
| Kiến thức (slide) | Áp dụng trong đồ án |
|---|---|
| Bài 1 — Cấu trúc APDU lệnh/phản hồi (CLA INS P1 P2 Lc Data Le / Data SW1 SW2) | Bảng lệnh mục 9, lớp `ApduCommands`, bảng log APDU trên UI |
| Bài 1 — EEPROM giữ dữ liệu, ghi chậm; RAM tạm thời | Hồ sơ, ciphertext, số dư ở EEPROM; plaintext, nonce ở mảng transient |
| Bài 1 — Thẻ vi xử lý kiểm soát truy cập bằng mật khẩu, mã hóa | PIN chặn đọc/ghi; AES mã hóa hồ sơ; RSA chứng minh thẻ thật và trao khóa phiên |
| Bài 1 — Chuẩn PC/SC, ISO 7816 | Kênh desktop ↔ thẻ (theo kết quả P0), SELECT theo ISO 7816-4, status word `ISO7816.SW_*` |
| Bài 2 — Vòng đời applet, JCRE, `install/select/process/deselect` | Cấu trúc lớp applet; reset xác thực PIN khi deselect |
| Bài 2 — Đối tượng persistent / transient, giao dịch nguyên tử | `JCSystem.makeTransientByteArray`; `beginTransaction/commitTransaction` khi trừ tiền |
| Bài 2 — Lịch sử phiên bản (2.2.2 thêm hàm băm) | Lý do có bảng bậc dự phòng SHA-256 / RSA |
| Bài 3 — Không có `int` trên mọi nền tảng, phải ép kiểu `short`/`byte` | Số dư 4 byte ghép hai `short`, phép cộng trừ có kiểm tra tràn |
| Bài 3 — Chỉ mảng một chiều, `Util.arrayCopy` | Lưu trữ dữ liệu bằng mảng byte có offset cố định |
| Bài 4 — `APDU.setIncomingAndReceive`, `setOutgoingAndSend` | Mọi hàm xử lý lệnh |
| Bài 4 — `javacard.security`, `javacardx.crypto` | `Cipher` AES, `KeyPair` + `Signature` RSA, `RandomData` |

### 11.2 Kịch bản demo (`docs/defense/demo-script.md`)
- Dưới 10 phút, đi theo câu chuyện một khách hàng: phát hành thẻ → đặt PIN → nhập sai 3 lần bị khóa (thẻ khác) → xem hồ sơ đã mã hóa → xác thực RSA, thử chữ ký giả bị từ chối → nạp tiền → hát, thanh toán → xem lịch sử.
- Mỗi bước ghi: thao tác, kết quả mong đợi trên UI, dòng log APDU cần chỉ cho giảng viên, câu nói ngắn để giải thích.
- `scripts/` có lệnh reset dữ liệu demo (DB + thẻ mới) để chạy lại từ đầu trong 1 phút.
- Có video demo dự phòng và ảnh chụp kết quả, phòng khi máy bảo vệ lỗi JCIDE.

### 11.3 Bộ câu hỏi ôn tập (`docs/defense/qa.md`)
Gom từ các `Px.md`, nhóm theo chủ đề; mỗi câu trả lời 2–4 câu. Tối thiểu có:
- Vì sao dùng `OwnerPIN` mà không tự so sánh mảng? Điều gì xảy ra khi rút thẻ giữa chừng lúc đang nhập PIN?
- Khóa AES nằm ở đâu, ai sinh, có ra khỏi thẻ không? Vì sao ghi cùng dữ liệu hai lần lại ra ciphertext khác nhau?
- RSA ở đây dùng để làm gì (ký xác thực thẻ, trao khóa phiên)? Vì sao không mã hóa mọi lệnh trực tiếp bằng RSA? Vì sao phải có nonce?
- Ba loại khóa (RSA, AES dữ liệu, khóa từ PIN) khác nhau thế nào, mỗi khóa nằm ở đâu?
- Vì sao số dư lưu trên thẻ mà vẫn cần DB? Nếu mất kết nối ngay sau khi trừ tiền thì xử lý thế nào?
- Vì sao không dùng `int`? Số dư lớn nhất bao nhiêu?
- Dữ liệu nào ở EEPROM, dữ liệu nào ở RAM, vì sao?
- Giới hạn của hệ thống (không chống relay, dò PIN ngoại tuyến nếu chép được EEPROM, simulator thay thẻ thật…) và hướng phát triển.

### 11.4 Nguyên tắc trung thực khi bảo vệ
- Báo cáo ghi rõ có dùng Claude Code hỗ trợ viết code (nếu giảng viên yêu cầu khai báo); người dùng phải hiểu và giải thích được mọi phần được demo.
- Chỉ trình bày kết quả đã chạy thật; phần nào chạy trên mock/jCardSim phải nói rõ.
