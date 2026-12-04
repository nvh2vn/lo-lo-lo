# Câu hỏi ôn bảo vệ

## PIN
- **Vì sao dùng OwnerPIN?** JCRE quản lý bộ đếm và khóa; cờ validated tự xóa khi reset. Tự so mảng thì phải tự lo đếm, ghi EEPROM, và dễ bị rút thẻ để thử miễn phí.
- **`63C2` là gì?** PIN sai, còn 2 lần. `6983` là đã khóa, `6982` là chưa xác thực.
- **Phát hành lại để mở khóa được không?** Không, INIT_CARD chỉ chạy khi thẻ BLANK.

## AES
- **Khóa nằm đâu, có ra khỏi thẻ không?** Trong đối tượng AESKey trên thẻ, sinh bằng RandomData; không có lệnh đọc khóa.
- **Ghi cùng dữ liệu hai lần sao ra ciphertext khác?** Mỗi lần ghi dùng IV ngẫu nhiên mới.
- **Vì sao 80 byte?** NOPAD cần bội của 16; hồ sơ 77 byte đệm 00, độ dài cố định nên không mơ hồ.
- **CBC có chống sửa dữ liệu không?** Không. Cần MAC; đồ án chưa làm.
- **PIN có mã hóa dữ liệu không?** Không. PIN chỉ cấp quyền; khóa AES ngẫu nhiên nên đổi PIN không phải mã hóa lại.

## RSA
- **RSA dùng làm gì?** Chứng minh thẻ giữ khóa riêng đã đăng ký. Không mã hóa kênh, không chống relay.
- **Vì sao cần nonce?** Mỗi lần một thử thách mới nên chữ ký cũ vô dụng.
- **Vì sao không lấy khóa công khai từ thẻ lúc xác thực?** Thẻ giả sẽ đưa khóa của chính nó và luôn qua được.
- **Vì sao tự dựng khối PKCS#1?** Java Card 2.2.2 không có Signature SHA256withRSA, chỉ có SHA-256 và RSA NOPAD.
- **AUTH_TAG để làm gì?** Gắn chữ ký với mục đích xác thực, không bị dùng làm chữ ký cho việc khác.
- **Vì sao đọc khóa công khai hai lần?** Modulus 256 + exponent vượt 256 byte của một APDU ngắn.

## Chung
- **Dữ liệu nào ở EEPROM / RAM?** EEPROM: IV, ciphertext, khóa, trạng thái, bộ đếm PIN. RAM transient: bản rõ, khối ký, cờ phiên phát hành.
- **Vì sao không dùng `int`?** Java Card không bắt buộc hỗ trợ.
- **Vì sao INS không dùng 0x60?** Trên T=0, `6x`/`9x` là byte thủ tục, không được làm INS.
- **Giới hạn hệ thống?** PIN/hồ sơ đi rõ qua APDU, không MAC, thử trên simulator, chưa có ví/CSDL.
