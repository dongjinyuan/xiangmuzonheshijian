-- 兼容 MySQL 5.5 和 H2。dept_id 部门编号，contact 部门联系方式。
CREATE TABLE IF NOT EXISTS fin_department (
 dept_id VARCHAR(32) PRIMARY KEY, dept_name VARCHAR(60) NOT NULL UNIQUE,
 contact VARCHAR(80) NOT NULL DEFAULT ''
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- account_id 随机编号，auth_version 权限版本，enabled 是否启用。
CREATE TABLE IF NOT EXISTS fin_account (
 account_id CHAR(32) PRIMARY KEY, login_name VARCHAR(32) NOT NULL UNIQUE,
 password_hash VARCHAR(160) NOT NULL, full_name VARCHAR(40) NOT NULL,
 dept_id VARCHAR(32) NOT NULL, job_title VARCHAR(40) NOT NULL,
 phone VARCHAR(24) NOT NULL, email VARCHAR(100) NOT NULL,
 role_code VARCHAR(12) NOT NULL, enabled INT NOT NULL DEFAULT 1,
 auth_version INT NOT NULL DEFAULT 1, created_at VARCHAR(19) NOT NULL,
 FOREIGN KEY(dept_id) REFERENCES fin_department(dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- pending_id 待审时等于申请人，结案后置空，唯一约束避免并发重复申请。
CREATE TABLE IF NOT EXISTS fin_role_request (
 request_id CHAR(32) PRIMARY KEY, applicant_id CHAR(32) NOT NULL,
 pending_id CHAR(32) NULL UNIQUE, target_role VARCHAR(12) NOT NULL,
 reason VARCHAR(160) NOT NULL, decision VARCHAR(16) NOT NULL,
 reviewer_id CHAR(32) NULL, opinion VARCHAR(160) NOT NULL DEFAULT '',
 created_at VARCHAR(19) NOT NULL, decided_at VARCHAR(19) NULL,
 FOREIGN KEY(applicant_id) REFERENCES fin_account(account_id),
 FOREIGN KEY(reviewer_id) REFERENCES fin_account(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
