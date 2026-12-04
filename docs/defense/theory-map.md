# Lý thuyết môn học ↔ code
File A = `smart_card_music_box/src/smart_card/smart_card.java`.
| Kiến thức | Áp dụng (tìm theo tên hàm) |
|---|---|
| Bài 1: cấu trúc APDU, SW | `ApduCommands.build`, `describe`; A `process` |
| Bài 1: EEPROM / RAM | A constructor: `new byte[]` và `makeTransientByteArray` |
| Bài 2: vòng đời applet | A `install`, `process`, `deselect` |
| Bài 2: giao dịch nguyên tử | A `initCard`, `updateInfo`, `storeEncrypted` |
| Bài 3: không int, ép short | A mọi phép cộng offset |
| Bài 4: APDU API | A `receiveExactly`, `getPublicKey` (`sendBytesLong`) |
| Bài 4: security / crypto | A `encryptWorkToOut`, `decryptToWork`, `signChallenge` |
