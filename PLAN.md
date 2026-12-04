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

### Phân loại chức năng
- **MVP (bắt buộc):** phát hành, PIN, hồ sơ AES, RSA, DB thành viên, nạp tiền, thanh toán, số dư, lịch sử.
- **Mở rộng (chỉ làm khi MVP xong và còn thời gian):** tích điểm/hạng, thống kê doanh thu, khóa/phục hồi thẻ, bài yêu thích, chống replay nâng cao.

## 2. Công nghệ và ràng buộc
- JCIDE là môi trường build và giả lập chính. jCardSim **chỉ** được dùng theo phương án B (mục 4), không thay thế JCIDE khi lấy bằng chứng nghiệm thu.
- Java Card SDK / JDK: xác định từ JCIDE và project mẫu trước khi chọn. Applet không dùng API Java SE, không `int`/`String`/`List`, không cấp phát trong `process()`.
- Desktop: Java Swing, FlatLaf nếu tương thích, Maven (hoặc wrapper), SQLite từ P5.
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
| D2 | Yêu cầu của giảng viên về AES: khóa gắn PIN hay khóa ngẫu nhiên trên thẻ? | Khóa ngẫu nhiên sinh trên thẻ, chỉ dùng được sau khi xác thực PIN. Nếu giảng viên yêu cầu dẫn xuất từ PIN thì đổi ở P2 |
| D3 | Cách desktop giao tiếp JCIDE theo yêu cầu giảng viên (nếu có) | Theo kết quả spike P0 |
| D4 | Yếu tố "music" | Danh mục bài hát có giá trong DB (P5) + 3–5 bài yêu thích lưu trên thẻ (mở rộng) |
| D5 | Hạn nghiệm thu M1, M2, cuối kỳ | Chưa có; điền ngày vào mục 6 khi biết |
| D6 | Đơn vị tiền | VND, số dư 4 byte (hai `short` ghép), không làm tròn nghìn đồng |
| D7 | Chính sách điểm (mở rộng) | 1 điểm / 10.000đ thực trả; Member 0–99, Silver 100–499 giảm 5%, Gold 500–999 giảm 10%, Platinum ≥1.000 giảm 15% |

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
- **Host tách lớp rõ, ít tầng:** UI (Swing) → Service (nghiệp vụ) → CardTransport (gửi APDU) / Repository (SQLite). Một lớp `ApduCommands` duy nhất tạo mọi APDU để dễ chỉ vào khi bị hỏi.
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
- Nghiệm thu: chữ ký đúng pass; nonce khác, chữ ký bị sửa, khóa sai, thẻ chưa đăng ký, chữ ký cũ với nonce mới đều fail. Không tuyên bố RSA bảo mật kênh APDU hay chống relay.

### P4 — Hợp nhất và nghiệm thu M2
- Ghép PIN + AES + RSA trong UI, thông báo lỗi rõ ràng, màn hình kỹ thuật (ciphertext, IV, challenge, chữ ký, kết quả verify; che PIN/khóa).
- Chạy end-to-end, lưu log APDU đã che bí mật, ảnh kết quả, hướng dẫn chạy, kịch bản demo. Hồi quy M1.
- Cập nhật `demo-script.md` phần M2 và `qa.md` (câu hỏi về AES/RSA thường gặp nhất khi bảo vệ).
- Nghiệm thu: toàn bộ M1 + M2 có bằng chứng; người dùng tự demo được M2 theo kịch bản. **Dừng, người dùng duyệt M2.**

### P5 — Database và thành viên (MVP)
- SQLite: members, cards, trusted_public_keys, employees, songs, rooms, sessions, transactions; khóa ngoại, unique, migration.
- Đăng nhập nhân viên/admin (password hash phù hợp), quản lý/tra cứu thành viên, trạng thái thẻ, danh mục bài hát có giá. DB không lưu PIN hay private key.
- Nghiệm thu: CRUD, phân quyền, liên kết thẻ ↔ thành viên đúng, dữ liệu còn sau restart.

### P6 — Ví và thanh toán (MVP)
- Số dư 4 byte (VND). Mở/đóng phiên, host tính phí theo thời gian + bảng giá, applet giữ số dư.
- Nạp tiền: cần xác thực quản trị **ngay trên thẻ** (cơ chế chọn ở P0, ví dụ khóa/PIN admin riêng), không chỉ ở UI. Thanh toán: cần PIN, số dư đủ, số tiền dương, chống tràn.
- Mỗi giao dịch có mã/counter tăng dần để chống lặp. Cập nhật số dư trong transaction nguyên tử. Mất kết nối sau commit: đối soát số dư thẻ với DB, không gửi lại lệnh trừ tiền mù quáng.
- Nghiệm thu: nạp, thanh toán, thiếu tiền, lệnh không quyền, tràn số, giao dịch trùng, mất kết nối + đối soát. Lịch sử giao dịch khớp DB.

### P7 — Mở rộng (tùy thời gian, mỗi mục độc lập)
- Tích điểm/hạng theo D7; thống kê doanh thu; khóa/phục hồi thẻ có xác thực quản trị (không có lệnh reset PIN công khai); bài yêu thích trên thẻ.
- Chốt từng mục với người dùng trước khi code. Nghiệm thu từng mục theo biên và làm tròn.

### P8 — Kiểm thử, báo cáo và tập bảo vệ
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
| P1 (M1) | … |
| P2–P4 (M2) | … |
| P5–P6 | … |
| P7–P8 | … |

## 8. Khâu phát hành thẻ (cần chốt ở P0)
- Chỉ một chương trình phát hành (issuer tool) làm INIT_CARD và GENERATE_RSA_KEY; hai lệnh này chỉ chạy được khi thẻ ở trạng thái blank và chỉ một lần.
- Public key được lấy và đăng ký vào host **trong cùng phiên phát hành**, trước khi thẻ chuyển sang trạng thái issued. Sau đó host không chấp nhận public key mới cho cùng mã thẻ.
- Khóa/mã quản trị dùng cho nạp tiền (P6) được nạp lúc phát hành; phương án cụ thể nêu trong `docs/spec.md`.
- Giới hạn đã biết: PIN gửi rõ qua APDU (không secure messaging) — chấp nhận trong phạm vi môn học và ghi vào báo cáo.

## 9. APDU dự kiến (CLA 0x80, chưa phải đặc tả cuối)
| INS | Lệnh | Phase |
|---|---|---|
| 10 | INIT_CARD | P1 |
| 11 | GET_INFO | P1 |
| 12 | UPDATE_INFO | P1 |
| 20 | VERIFY_PIN | P1 |
| 21 | CHANGE_PIN | P1 |
| 22 | GET_PIN_TRIES | P1 |
| 60 | GET_ENCRYPTED_DATA (debug) | P2 |
| 70 | GENERATE_RSA_KEY (issuance) | P3 |
| 71 | GET_PUBLIC_KEY | P3 |
| 72 | SIGN_CHALLENGE | P3 |
| 30–3F | Ví: TOPUP, PAY, GET_BALANCE, GET_TXN_COUNTER | P6 |
| 40–4F | Mở rộng: điểm, khóa/phục hồi, bài yêu thích | P7 |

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
| Bài 1 — Thẻ vi xử lý kiểm soát truy cập bằng mật khẩu, mã hóa | PIN chặn đọc/ghi; AES mã hóa hồ sơ; RSA chứng minh thẻ thật |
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
- RSA ở đây dùng để làm gì (xác thực thẻ) và **không** làm gì (không mã hóa kênh)? Vì sao phải có nonce?
- Vì sao số dư lưu trên thẻ mà vẫn cần DB? Nếu mất kết nối ngay sau khi trừ tiền thì xử lý thế nào?
- Vì sao không dùng `int`? Số dư lớn nhất bao nhiêu?
- Dữ liệu nào ở EEPROM, dữ liệu nào ở RAM, vì sao?
- Giới hạn của hệ thống (PIN gửi rõ qua APDU, simulator thay thẻ thật…) và hướng phát triển.

### 11.4 Nguyên tắc trung thực khi bảo vệ
- Báo cáo ghi rõ có dùng Claude Code hỗ trợ viết code (nếu giảng viên yêu cầu khai báo); người dùng phải hiểu và giải thích được mọi phần được demo.
- Chỉ trình bày kết quả đã chạy thật; phần nào chạy trên mock/jCardSim phải nói rõ.
