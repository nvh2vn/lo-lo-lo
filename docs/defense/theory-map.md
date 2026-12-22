# Lý thuyết môn học ↔ code
A = `smart_card_music_box/src/smart_card/smart_card.java`. Tìm theo tên hàm.
| Kiến thức | Áp dụng |
|---|---|
| Bài 1: APDU, status word | `ApduCommands`; A `process`, `processPlain`, `processSecure` |
| Bài 1: EEPROM / RAM | A phần khai báo "EEPROM (persistent)" và "RAM (transient)" |
| Bài 1: PC/SC, ISO 7816 | `PcscTransport`, `SocketTransport` |
| Bài 2: vòng đời applet | A `install`, `process`, `deselect` |
| Bài 2: giao dịch nguyên tử | A `initCard`, `changePin`, `commitTxn` |
| Bài 3: không có `int` | A `add`, `subtract`, `compare`: số tiền 4 byte tính trên từng byte |
| Bài 3: mảng một chiều | A `encLog`: nhật ký vòng 10 bản ghi trong một mảng |
| Bài 4: APDU API | A `receive`, `sendPlain` |
| Bài 4: OwnerPIN | A `checkPinAttempt` |
| Bài 4: khóa và mã hóa | A `deriveKek`, `wrapDek`, `store`, `load` (AES); `signHash`, `openChannel` (RSA); `hmacStart/Finish` (SHA-256) |
