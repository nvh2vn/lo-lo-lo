-- Lược đồ database Music Box. Docker tự chạy file này lần đầu tạo container (xem docker-compose.yml).
-- Nguyên tắc: KHÔNG lưu PIN, khóa AES, khóa riêng RSA. Những thứ đó chỉ nằm trên thẻ.
CREATE DATABASE IF NOT EXISTS musicbox CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE musicbox;

-- Thẻ đã phát hành và khóa công khai RSA tin cậy (thay cho data/trusted-cards.properties).
CREATE TABLE IF NOT EXISTS cards (
  card_id    CHAR(8)   NOT NULL,
  public_key TEXT      NOT NULL COMMENT 'RSA X.509, Base64',
  issued_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Danh bạ khách: bản sao hồ sơ trên thẻ để tra cứu khi không có thẻ. Thẻ vẫn là nguồn gốc của hồ sơ.
CREATE TABLE IF NOT EXISTS members (
  card_id       CHAR(8)      NOT NULL,
  full_name     VARCHAR(100) NOT NULL,
  phone         VARCHAR(15)  NOT NULL,
  registered_on DATE         NOT NULL,
  updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (card_id),
  CONSTRAINT fk_members_card FOREIGN KEY (card_id) REFERENCES cards (card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Phân quyền: tài khoản đăng nhập. Mật khẩu chỉ lưu dạng băm PBKDF2 (có muối); wrapped_key là khóa riêng của két quản trị
-- bọc bằng mật khẩu của chính quản trị đó (NULL với nhân viên). App cũng tự tạo các bảng này nếu thiếu (database có từ trước).
CREATE TABLE IF NOT EXISTS users (
  username    VARCHAR(30) NOT NULL PRIMARY KEY,
  role        VARCHAR(10) NOT NULL COMMENT 'ADMIN | STAFF',
  pw_salt     VARCHAR(64) NOT NULL,
  pw_hash     VARCHAR(64) NOT NULL,
  wrapped_key TEXT        NULL,
  active      TINYINT(1)  NOT NULL DEFAULT 1,
  created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Khóa công khai của két quản trị (RSA X.509 Base64) và cấu hình khác.
CREATE TABLE IF NOT EXISTS app_settings (
  k VARCHAR(50) NOT NULL PRIMARY KEY,
  v TEXT        NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- PUK của từng thẻ, đã niêm phong bằng khóa công khai của két (RSA-OAEP): chỉ quản trị đăng nhập mới mở được.
CREATE TABLE IF NOT EXISTS card_puk (
  card_id    CHAR(8)   NOT NULL PRIMARY KEY,
  sealed     TEXT      NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Ảnh thành viên (JPEG 240x320) để quản trị đối chiếu khi mở khóa thẻ.
CREATE TABLE IF NOT EXISTS member_photos (
  card_id    CHAR(8)    NOT NULL PRIMARY KEY,
  photo      MEDIUMBLOB NOT NULL,
  updated_at TIMESTAMP  NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
