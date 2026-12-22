-- Lược đồ database Music Box. Đây là nơi DUY NHẤT khai báo bảng:
--   * Docker tự chạy file này lần đầu tạo container (xem docker-compose.yml);
--   * phần mềm cũng chạy lại file này mỗi lần mở (mọi lệnh đều "nếu chưa có" nên không mất dữ liệu).
-- Nguyên tắc: KHÔNG lưu PIN, khóa AES, khóa riêng RSA. Những thứ đó chỉ nằm trên thẻ.
-- Mỗi lệnh kết thúc bằng dấu ; ở cuối dòng.
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS musicbox CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE musicbox;

-- Thẻ đã phát hành, khóa công khai RSA tin cậy và trạng thái thẻ.
CREATE TABLE IF NOT EXISTS cards (
  card_id       CHAR(15)     NOT NULL COMMENT 'đơn vị cấp + ngày cấp + thứ tự + số kiểm tra',
  public_key    TEXT         NOT NULL COMMENT 'RSA X.509, Base64',
  issued_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  status        VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE | LOST | REVOKED',
  status_reason VARCHAR(200) NULL,
  status_by     VARCHAR(30)  NULL,
  status_at     DATETIME     NULL,
  PRIMARY KEY (card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Danh bạ khách: bản sao hồ sơ trên thẻ để tra cứu khi không có thẻ. Thẻ vẫn là nguồn gốc của hồ sơ.
CREATE TABLE IF NOT EXISTS members (
  card_id       CHAR(15)     NOT NULL,
  full_name     VARCHAR(100) NOT NULL,
  phone         VARCHAR(15)  NOT NULL,
  registered_on DATE         NOT NULL,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (card_id),
  CONSTRAINT fk_members_card FOREIGN KEY (card_id) REFERENCES cards (card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Tài khoản đăng nhập. Mật khẩu chỉ lưu dạng băm PBKDF2 (có muối). wrapped_key là khóa bọc bằng mật khẩu của chính họ:
-- quản trị giữ khóa riêng của két, nhân viên giữ khóa nạp tiền gốc.
CREATE TABLE IF NOT EXISTS users (
  username    VARCHAR(30) NOT NULL PRIMARY KEY,
  role        VARCHAR(10) NOT NULL COMMENT 'ADMIN | STAFF',
  pw_salt     VARCHAR(64) NOT NULL,
  pw_hash     VARCHAR(64) NOT NULL,
  wrapped_key TEXT        NULL,
  active      TINYINT(1)  NOT NULL DEFAULT 1,
  created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- vault.public: khóa công khai của két quản trị; wallet.master: khóa nạp tiền gốc đã niêm phong bằng két.
CREATE TABLE IF NOT EXISTS app_settings (
  k VARCHAR(50) NOT NULL PRIMARY KEY,
  v TEXT        NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- PUK của từng thẻ, đã niêm phong bằng khóa công khai của két (RSA-OAEP): chỉ quản trị đăng nhập mới mở được.
CREATE TABLE IF NOT EXISTS card_puk (
  card_id    CHAR(15)  NOT NULL PRIMARY KEY,
  sealed     TEXT      NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Ảnh thành viên (JPEG 240x320) để quản trị đối chiếu khi mở khóa thẻ.
CREATE TABLE IF NOT EXISTS member_photos (
  card_id    CHAR(15)   NOT NULL PRIMARY KEY,
  photo      MEDIUMBLOB NOT NULL,
  updated_at TIMESTAMP  NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS rooms (
  id     INT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name   VARCHAR(50) NOT NULL UNIQUE,
  vip    TINYINT(1)  NOT NULL DEFAULT 0,
  rate   INT         NOT NULL COMMENT 'giá một giờ (đồng)',
  active TINYINT(1)  NOT NULL DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Phiên hát. Hai cột open_* chỉ có giá trị khi phiên đang mở, cùng ràng buộc UNIQUE:
-- database tự chặn một phòng (hoặc một thẻ) có hai phiên mở cùng lúc.
CREATE TABLE IF NOT EXISTS sing_sessions (
  id        INT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
  room_id   INT         NOT NULL,
  card_id   CHAR(15)    NOT NULL,
  start_at  DATETIME    NOT NULL,
  end_at    DATETIME    NULL COMMENT 'giờ ra đã chốt; phiên vẫn mở tới khi thanh toán xong',
  rate      INT         NOT NULL COMMENT 'đơn giá lúc mở phiên',
  gross     INT         NULL,
  discount  INT         NULL,
  paid      INT         NULL,
  status    VARCHAR(10) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN | CLOSED',
  opened_by VARCHAR(30) NOT NULL,
  closed_by VARCHAR(30) NULL,
  open_room INT         AS (IF(status = 'OPEN', room_id, NULL)) STORED,
  open_card CHAR(15)    AS (IF(status = 'OPEN', card_id, NULL)) STORED,
  UNIQUE KEY uq_open_room (open_room),
  UNIQUE KEY uq_open_card (open_card),
  CONSTRAINT fk_session_room FOREIGN KEY (room_id) REFERENCES rooms (id),
  CONSTRAINT fk_session_card FOREIGN KEY (card_id) REFERENCES cards (card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Giao dịch ví. PENDING ghi trước khi gửi lệnh cho thẻ, DONE sau khi thẻ xác nhận. UNIQUE (thẻ, số thứ tự) chống ghi trùng;
-- UNIQUE (ref_card) bảo đảm mỗi thẻ mất chỉ được chuyển số dư một lần.
CREATE TABLE IF NOT EXISTS transactions (
  id            INT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
  card_id       CHAR(15)    NOT NULL,
  counter       INT         NOT NULL,
  type          TINYINT     NOT NULL COMMENT '1 nạp tiền, 2 thanh toán, 3 chuyển từ thẻ cũ',
  amount        INT         NOT NULL,
  balance_after INT         NULL,
  points_after  INT         NULL,
  session_id    INT         NULL,
  ref_card      CHAR(15)    NULL COMMENT 'thẻ cũ bị mất (loại 3)',
  username      VARCHAR(30) NOT NULL,
  at            DATETIME    NOT NULL,
  status        VARCHAR(10) NOT NULL COMMENT 'PENDING | DONE',
  receipt       TEXT        NULL COMMENT 'chữ ký RSA của thẻ trên giao dịch, Base64',
  UNIQUE KEY uq_card_counter (card_id, counter),
  UNIQUE KEY uq_ref_card (ref_card),
  CONSTRAINT fk_txn_card FOREIGN KEY (card_id) REFERENCES cards (card_id),
  CONSTRAINT fk_txn_session FOREIGN KEY (session_id) REFERENCES sing_sessions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS audit_log (
  id       INT          NOT NULL AUTO_INCREMENT PRIMARY KEY,
  at       DATETIME     NOT NULL,
  username VARCHAR(30)  NOT NULL,
  action   VARCHAR(40)  NOT NULL,
  card_id  CHAR(15)     NULL,
  detail   VARCHAR(300) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS songs (
  id     SMALLINT     NOT NULL PRIMARY KEY COMMENT 'mã bài 1..32767, ghi được lên thẻ bằng 2 byte',
  title  VARCHAR(100) NOT NULL,
  artist VARCHAR(100) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Dữ liệu ban đầu: chỉ thêm khi bảng còn trống.
INSERT INTO rooms (name, vip, rate)
SELECT * FROM (SELECT 'Phòng 101' AS name, 0 AS vip, 60000 AS rate UNION ALL SELECT 'Phòng 102', 0, 60000 UNION ALL SELECT 'Phòng 103', 0, 60000
  UNION ALL SELECT 'VIP 201', 1, 120000 UNION ALL SELECT 'VIP 202', 1, 120000) seed
WHERE NOT EXISTS (SELECT 1 FROM rooms);

INSERT IGNORE INTO songs (id, title, artist) VALUES
  (1, 'Diễm xưa', 'Trịnh Công Sơn'), (2, 'Hạ trắng', 'Trịnh Công Sơn'), (3, 'Nối vòng tay lớn', 'Trịnh Công Sơn'),
  (4, 'Hà Nội mùa vắng những cơn mưa', 'Trương Quý Hải'), (5, 'Mong ước kỷ niệm xưa', 'Xuân Phương'),
  (6, 'Bèo dạt mây trôi', 'Dân ca'), (7, 'Trống cơm', 'Dân ca'), (8, 'Lý cây bông', 'Dân ca'),
  (9, 'Xuân đã về', 'Minh Kỳ'), (10, 'Happy Birthday', 'Quốc tế'), (11, 'Auld Lang Syne', 'Quốc tế'), (12, 'Jingle Bells', 'Quốc tế');
