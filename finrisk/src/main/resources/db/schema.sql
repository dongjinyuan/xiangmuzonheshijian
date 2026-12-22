-- 仅供新库初始化。claims 保存报销单，events 保存提交和复核记录。
-- owner_id 申请账号，vendor 商户，category 类别，invoice 发票号，amount 金额。
-- purpose 事由，created 提交时间，score 风险分，evidence 评分依据，state 状态。
CREATE TABLE IF NOT EXISTS claims (
 id INT PRIMARY KEY,
 owner_id VARCHAR(32) NOT NULL,
 vendor VARCHAR(80) NOT NULL,
 category VARCHAR(20) NOT NULL,
 invoice VARCHAR(40) NOT NULL,
 amount DECIMAL(12,2) NOT NULL,
 purpose VARCHAR(160) NOT NULL,
 created VARCHAR(19) NOT NULL,
 score INT NOT NULL,
 evidence VARCHAR(250) NOT NULL,
 state VARCHAR(16) NOT NULL,
 INDEX ix_invoice(invoice),
 INDEX ix_owner(owner_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- seq 日志序号，claim_id 单号，actor 操作者，action_name 操作，opinion 意见，occurred 时间。
CREATE TABLE IF NOT EXISTS events (
 seq INT AUTO_INCREMENT PRIMARY KEY,
 claim_id INT NOT NULL,
 actor VARCHAR(32) NOT NULL,
 action_name VARCHAR(20) NOT NULL,
 opinion VARCHAR(160) NOT NULL,
 occurred VARCHAR(19) NOT NULL,
 FOREIGN KEY (claim_id) REFERENCES claims(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
