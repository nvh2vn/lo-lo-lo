# Câu hỏi ôn bảo vệ

## Ba loại khóa
- **Kể tên và nơi lưu?** RSA (khóa riêng trên thẻ, khóa công khai ở DB), DEK AES ngẫu nhiên (trên thẻ, đã bọc), KEK sinh từ PIN (không lưu).
- **Vì sao không lấy thẳng khóa từ PIN để mã hóa dữ liệu?** Đổi PIN sẽ phải mã hóa lại mọi thứ và quên PIN là mất dữ liệu. Có DEK ở giữa thì chỉ cần bọc lại 16 byte.
- **Hàm dẫn xuất là gì?** SHA-256 lặp 500 vòng trên salt và PIN. Salt làm hai thẻ cùng PIN có khóa khác nhau; lặp làm việc dò chậm đi.
- **Quên PIN thì lấy lại thế nào?** Không lấy lại được PIN cũ. Quản trị dùng PUK mở bản bọc thứ hai, PIN về `123456` và khách phải đổi.
- **PIN 6 số có đủ mạnh?** Trên thẻ thì có, vì sai 3 lần là khóa. Nếu chép được cả EEPROM thì vẫn dò được: đây là giới hạn.

## PIN
- **Vì sao dùng OwnerPIN?** JCRE quản lý bộ đếm, trừ lượt trước khi so sánh nên rút thẻ không giúp thử miễn phí.
- **`63C2`, `6983`, `6982`?** Sai còn 2 lần; đã khóa; chưa nhập PIN.

## AES
- **Vì sao ghi hai lần ra bản mã khác nhau?** IV ngẫu nhiên mới mỗi lần.
- **Vì sao bọc DEK bằng ECB mà không lộ?** DEK chỉ đúng một khối và là số ngẫu nhiên, không có khối lặp.
- **EEPROM có chống sửa không?** Không có MAC cho dữ liệu lưu; đường truyền thì có MAC.

## RSA và kênh mã hóa
- **RSA dùng làm gì?** Ký thử thách (thẻ thật), trao khóa phiên (kênh mã hóa), ký biên nhận.
- **Vì sao không mã hóa mọi thứ bằng RSA?** Chậm và chỉ mã hóa được gói nhỏ. RSA trao khóa, AES mã hóa dữ liệu, giống HTTPS.
- **Vì sao cần cả MAC và số đếm?** MAC chống sửa, số đếm chống gửi lại.
- **Vì sao không lấy khóa công khai từ thẻ lúc xác thực?** Thẻ giả sẽ đưa khóa của chính nó và luôn đúng.
- **PKCS#1 v1.5 có yếu không?** Có kiểu tấn công dò đệm. Thẻ không báo lỗi đệm mà dùng bí mật ngẫu nhiên để chặn. Simulator không hỗ trợ OAEP.

## Ví và phòng hát
- **Biết PIN thì tự nạp tiền được không?** Không, lệnh nạp cần mã xác thực từ khóa chỉ quầy có.
- **Rút thẻ lúc đang trừ tiền?** Trên thẻ: giao dịch nguyên tử, hoặc trừ và ghi nhật ký, hoặc không gì cả. Máy: để `PENDING`, lần cắm sau đối chiếu nhật ký thẻ, không trừ lại.
- **Vì sao số dư ở thẻ mà vẫn cần DB?** Thẻ là số dư thật; DB để báo cáo, tra cứu và khôi phục khi mất thẻ.
- **Không có `int` thì tính tiền sao?** Số 4 byte, cộng trừ từng byte có nhớ.
- **Tiền nạp có phải doanh thu không?** Không, là tiền khách trả trước; doanh thu tính khi thanh toán.

## Nhiều thẻ
- **Thao tác nhiều thẻ cùng lúc là sao?** Mỗi thẻ giả lập là một tiến trình ở một cổng TCP (9101, 9102…). App giữ một kết nối, một kênh, một trạng thái PIN cho từng thẻ và chạy song song được.
- **Có lẫn dữ liệu giữa hai thẻ không?** Không. Đổi thẻ là xóa form, và chỉ cho lưu hồ sơ khi mã thẻ khớp thẻ vừa đọc.

## Chung
- **Ở EEPROM và RAM có gì?** EEPROM: dữ liệu mã hóa, DEK đã bọc, salt, khóa RSA, bộ đếm. RAM: DEK đã mở, khóa phiên, bản rõ tạm; rút thẻ là mất.
- **Vì sao INS không dùng 0x60?** T=0 dành `6x`/`9x` cho byte thủ tục.
- **Giới hạn?** Xem `docs/spec.md` mục 9.
