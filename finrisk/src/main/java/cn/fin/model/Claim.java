package cn.fin.model;

import java.math.BigDecimal;

/**
 * id 单号，owner 申请账号，vendor 商户，category 类别，invoice 票号，amount 金额（元）。 purpose 事由，created 提交时间，score
 * 风险分，evidence 评分依据，state 审批状态。
 */
public record Claim(
        int id,
        String owner,
        String vendor,
        String category,
        String invoice,
        BigDecimal amount,
        String purpose,
        String created,
        int score,
        String evidence,
        String state) {}
