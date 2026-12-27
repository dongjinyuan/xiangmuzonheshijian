-- 在 IDEA 的 MySQL 查询控制台逐段执行。所有语句均为只读。
USE finrisk;
SELECT VERSION(), DATABASE(), CURRENT_USER();
SHOW TABLES;

-- 最近提交的二十张单据
SELECT c.id AS 单号, a.full_name AS 申请人, c.owner_id AS 申请人编号, c.vendor AS 商户, c.amount AS 金额,
       c.score AS 风险分, c.state AS 状态, c.created AS 提交时间
FROM claims c LEFT JOIN fin_account a ON a.account_id=c.owner_id ORDER BY c.id DESC LIMIT 20;

-- 待复核的中高风险报销
SELECT id, invoice, amount, score, evidence FROM claims
WHERE state = '待复核' AND score >= 35 ORDER BY score DESC, id DESC;

-- 把 1001 换成要追踪的单号，按日志顺序查看处理过程
SELECT c.id, c.invoice, e.actor, e.action_name, e.opinion, e.occurred
FROM claims c JOIN events e ON e.claim_id = c.id
WHERE c.id = 1001 ORDER BY e.seq;

-- 按当前处理环节汇总，不包含已驳回、已撤回或已归档记录
SELECT state AS 处理状态, COUNT(*) AS 单数, SUM(amount) AS 申请金额
FROM claims WHERE state IN ('待复核','待复审','已通过','已付款')
GROUP BY state;

-- 显示每张单据的附件版本与模型意见数量，包含无附件的历史单据。
SELECT c.id AS 单号, c.state AS 审批状态, f.revision AS 版本, f.filename AS 发票文件,
       f.bytes_count AS 文件字节数, COUNT(m.seq) AS 审核建议数
FROM claims c LEFT JOIN invoice_file f ON f.claim_id=c.id
LEFT JOIN model_review m ON m.file_id=f.file_id
GROUP BY c.id,c.state,f.revision,f.filename,f.bytes_count
ORDER BY c.id DESC, f.revision DESC;

-- 账户与所属部门。仅显示档案字段，不查询密码摘要。
SELECT a.account_id AS 永久识别码, a.login_name AS 登录账号, a.full_name AS 姓名,
       d.dept_name AS 部门, a.job_title AS 岗位, a.role_code AS 权限, a.enabled AS 启用
FROM fin_account a JOIN fin_department d ON a.dept_id=d.dept_id
ORDER BY a.created_at DESC;

-- 查看申请与审批结果，重名时按编号辨别
SELECT q.applicant_id AS 申请人编号, a.full_name AS 申请人, q.target_role AS 申请角色,
       q.created_at AS 申请时间, q.decision AS 审批状态, v.full_name AS 审批人,
       q.opinion AS 审批意见, q.decided_at AS 审批时间
FROM fin_role_request q JOIN fin_account a ON a.account_id=q.applicant_id
LEFT JOIN fin_account v ON v.account_id=q.reviewer_id
ORDER BY q.created_at DESC;
