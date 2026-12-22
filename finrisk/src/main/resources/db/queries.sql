-- 在 IDEA 的 MySQL 查询控制台逐段执行。所有语句均为只读。
USE finrisk;
SELECT VERSION(), DATABASE(), CURRENT_USER();
SHOW TABLES;

-- 最近提交的二十张单据
SELECT id AS 单号, owner_id AS 申请人, vendor AS 商户, amount AS 金额,
       score AS 风险分, state AS 状态, created AS 提交时间
FROM claims ORDER BY id DESC LIMIT 20;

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
