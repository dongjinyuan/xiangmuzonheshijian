package cn.fin;

import cn.fin.service.ClaimService;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URLEncoder;
import java.util.*;

/** 使用真实 HTTP 登录，业务变更只在同线程的回滚事务中执行。 */
public class MySqlWorkflowSmoke {
    // service 业务服务，tokens 各角色令牌，id 测试单号。
    static ClaimService service;
    static final Map<String, String> tokens = new HashMap<>();
    static int id;

    // actor 当前角色，op 操作，fields 按名称和值成对传入。
    static void act(String actor, String op, String... fields) {
        Map<String, String> form = new HashMap<>();
        form.put("id", String.valueOf(id));
        for (int i = 0; i < fields.length; i += 2) form.put(fields[i], fields[i + 1]);
        service.call(op, tokens.get(actor), form);
        System.out.println("PASS " + op);
    }

    static void reject(String actor, String op, String... fields) {
        try {
            act(actor, op, fields);
        } catch (IllegalArgumentException expected) {
            System.out.println("BLOCKED " + op);
            return;
        }
        throw new AssertionError(op);
    }

    public static void main(String[] args) throws Exception {
        // 本次测试使用独立的缓存前缀，避免修改实际用户的草稿。
        System.setProperty("finrisk.testRun", UUID.randomUUID().toString());
        // ctx 应用上下文，jdbc 数据库查询，tx 事务，before 原有行数。
        try (var ctx =
                (ServletWebServerApplicationContext)
                        SpringApplication.run(
                                Application.class,
                                "--server.port=0",
                                "--spring.sql.init.mode=never")) {
            SpringSmoke.port = ctx.getWebServer().getPort();
            SpringSmoke.post("mode", "", "", "false");
            SpringSmoke.post("login", "", "user=staff&password=demo123", "错误");
            for (String role : List.of("staff", "audit", "admin")) {
                String password = System.getenv(role.toUpperCase(Locale.ROOT) + "_PASSWORD");
                String body =
                        SpringSmoke.post(
                                "login",
                                "",
                                "user="
                                        + role
                                        + "&password="
                                        + URLEncoder.encode(password, "UTF-8"),
                                "token");
                String token =
                        new com.fasterxml.jackson.databind.ObjectMapper()
                                .readTree(body)
                                .get("token")
                                .asText();
                tokens.put(role, token);
                SpringSmoke.post("list", token, "", "claims");
            }
            service = ctx.getBean(ClaimService.class);
            var jdbc = ctx.getBean(JdbcTemplate.class);
            var tx = ctx.getBean(TransactionTemplate.class);
            if (jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.tables WHERE"
                                + " table_schema=DATABASE() AND table_name IN ('claims','events')"
                                + " AND engine='InnoDB'",
                            Integer.class)
                    != 2) throw new IllegalStateException("需要两张 InnoDB 表");
            String counts =
                    "SELECT (SELECT COUNT(*) FROM claims) AS c,(SELECT COUNT(*) FROM events) AS e,"
                    + " (SELECT COUNT(*) FROM fin_account) AS accounts, (SELECT COUNT(*) FROM fin_department) AS depts,"
                    + " (SELECT COUNT(*) FROM fin_role_request) AS applications";
            var before = jdbc.queryForMap(counts);
            tx.executeWithoutResult(status -> {
                status.setRollbackOnly();
                AccountChecks.mysql(service,tokens.get("admin"));
                String number = UUID.randomUUID().toString();
                String[] form = {
                    "invoice",
                    number,
                    "amount",
                    "90000",
                    "category",
                    "办公采购",
                    "vendor",
                    "自测",
                    "purpose",
                    "事务回滚"
                };
                act("staff", "submit", form);
                id =
                        jdbc.queryForObject(
                                "SELECT id FROM claims WHERE invoice=?", Integer.class, number);
                // files 发票仓库，payload 模拟大附件，用来验证 1 MB 以上的分块存储。
                var files = ctx.getBean(cn.fin.repository.InvoiceStore.class);
                byte[] payload = new byte[1400000];
                new Random(7).nextBytes(payload);
                files.save(id, "一号.png", "image/png", "原版", payload);
                var original = files.versions(id).get(0);
                if (!Arrays.equals(payload, files.download(original)))
                    throw new AssertionError("大文件不一致");
                files.add(
                        original.fileId(),
                        new cn.fin.repository.InvoiceStore.Advice(
                                "audit", "local", "test", "模拟建议", ""));
                if (files.history(original.fileId()).size() != 1)
                    throw new AssertionError("模型历史丢失");
                files.save(id, "二号.pdf", "application/pdf", "修订版", new byte[] {1, 2});
                if (files.versions(id).size() != 2
                        || !files.history(files.versions(id).get(0).fileId()).isEmpty())
                    throw new AssertionError("版本隔离失败");
                System.out.println("PASS 1.4MB + 2 revisions + advice isolation");
                act("staff", "withdraw");
                reject("audit", "review", "state", "已通过", "opinion", "test");
                act("staff", "resubmit", form);
                act("audit", "review", "state", "已驳回", "opinion", "补充说明");
                form[9] = "补充后再次提交";
                act("staff", "resubmit", form);
                act("audit", "review", "state", "已通过", "opinion", "需要复审");
                reject("audit", "pay", "reference", number);
                reject("staff", "confirm", "state", "已通过", "opinion", "test");
                act("admin", "confirm", "state", "已通过", "opinion", "核实");
                reject("staff", "pay", "reference", number);
                act("audit", "pay", "reference", number);
                reject("audit", "pay", "reference", number);
                act("admin", "archive", "opinion", "已核验");
                reject("admin", "archive", "opinion", "重复");
                if (!"已归档"
                                .equals(
                                        jdbc.queryForObject(
                                                "SELECT state FROM claims WHERE id=?",
                                                String.class,
                                                id))
                        || jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM events WHERE claim_id=?",
                                        Integer.class,
                                        id)
                                != 9) throw new AssertionError("归档状态或日志条数错误");
                System.out.println("PASS archive + 9 events");
            });
            if (!before.equals(jdbc.queryForMap(counts))) throw new AssertionError("回滚后数量不一致");
            System.out.println("PASS rollback " + before);
            for (String token : tokens.values()) SpringSmoke.post("logout", token, "", "{}");
        }
    }
}
