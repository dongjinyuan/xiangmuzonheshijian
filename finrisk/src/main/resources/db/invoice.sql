-- 增量升级，保留旧单据和事件。每次重提保留一份独立的票据版本。
CREATE TABLE IF NOT EXISTS invoice_file (
  file_id CHAR(36) PRIMARY KEY, claim_id INT NOT NULL, revision INT NOT NULL,
  filename VARCHAR(150) NOT NULL, mime VARCHAR(32) NOT NULL, bytes_count INT NOT NULL,
  extracted TEXT NOT NULL, uploaded DATETIME NOT NULL,
  UNIQUE KEY uq_revision (claim_id,revision),
  FOREIGN KEY (claim_id) REFERENCES claims(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- part_no 从零开始，每块最多 256 KiB，适配 MySQL 5.5 的包大小。
CREATE TABLE IF NOT EXISTS invoice_part (
  file_id CHAR(36) NOT NULL, part_no INT NOT NULL, payload MEDIUMBLOB NOT NULL,
  PRIMARY KEY(file_id,part_no), FOREIGN KEY(file_id) REFERENCES invoice_file(file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- 按附件版本留存每次模型建议，不覆盖算法评分或人工结论。
CREATE TABLE IF NOT EXISTS model_review (
  seq INT AUTO_INCREMENT PRIMARY KEY, file_id CHAR(36) NOT NULL, actor VARCHAR(32) NOT NULL,
  provider VARCHAR(20) NOT NULL, model_name VARCHAR(140) NOT NULL, report TEXT NOT NULL,
  reviewed DATETIME NOT NULL, FOREIGN KEY(file_id) REFERENCES invoice_file(file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
