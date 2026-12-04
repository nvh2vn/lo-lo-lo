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
