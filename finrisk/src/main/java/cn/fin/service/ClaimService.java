package cn.fin.service;

import cn.fin.model.*;
import cn.fin.repository.Store;
import cn.fin.risk.Risk;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ClaimService {

    // cache 保存两小时登录态，MySQL 和 Demo 分开命名。
    public final ProcessCache cache;
    final Store db;
    final boolean demo;
    public final AccountService accounts;

    public ClaimService(Store db, boolean demo, AccountService accounts) {
        this.db = db;
        this.demo = demo;
        this.accounts = accounts;
        this.cache = new ProcessCache(demo);
    }

    public boolean isDemo() { return demo; }

    // ok 校验结果，msg 失败提示。
    static void check(boolean ok, String msg) {
        if (!ok) {
            throw new IllegalArgumentException(msg);
        }
    }

    // p 表单，key 字段名，max 允许长度，s 去掉首尾空格后的值。
    static String field(Map<String, String> p, String key, int max) {
        String s = p.getOrDefault(key, "").strip();
        check(
                !s.isBlank() && s.length() <= max && s.chars().noneMatch(Character::isISOControl),
                "请检查字段内容和长度");
        return s;
    }

    // t 本地日期时间，统一转换为数据库与页面使用的格式。
    static String stamp(LocalDateTime t) {
        return t.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    // 校验会话与单据归属。审核入口只对财务和审计开放。
    public synchronized AccountService.Person actor(String token, boolean reviewer) {
        var user = accounts.current(cache.user(token));
        check(!reviewer || !user.staff(), "仅财务和审计可使用审核中心");
        return user;
    }

    public synchronized Claim accessible(String token, int id) {
        var user = actor(token, false);
        Claim c = find(id);
        check(!user.staff() || user.id().equals(c.owner()), "无权查看该单据");
        return c;
    }

    // op 操作名，token 会话令牌，p 表单，s 待检查的会话。单实例内串行分配单号。
    public synchronized Object call(String op, String token, Map<String, String> p) {

        // 登录页只需要运行模式，不向浏览器发送密码。
        if (op.equals("mode"))
            return Map.of("demo", demo, "cache", cache.memory ? "memory" : "redis");
        if (op.equals("login")) {
            // key 随机令牌，有效期两小时。
            String key = UUID.randomUUID().toString();
            cache.login(key, accounts.login(field(p,"user",32),p.get("password")));
            return Map.of("token", key);
        }

        // u 当前账号，now 操作时间，amount 金额文本，校验后转十进制。
        var me = actor(token, false);
        String u = me.id(), role = me.role();
        LocalDateTime now = LocalDateTime.now();
        int savedId = 0; // 本次提交的单号，供事务内关联附件使用。
        switch (op) {
            case "logout" -> {
                cache.logout(token);
                return Map.of();
            }
            case "submit", "resubmit" -> {
                check(me.staff(), "仅员工可提交");
                String amount = field(p, "amount", 12);
                check(amount.matches("[0-9]{1,9}([.][0-9]{1,2})?"), "金额最多两位小数");
                // previous 是本人已驳回或已撤回的原单，重提时沿用原单号。
                Claim previous =
                        op.equals("resubmit") ? find(Integer.parseInt(field(p, "id", 9))) : null;
                if (previous != null) {
                    check(previous.owner().equals(u) && editable(previous), "只能修改本人已驳回或已撤回的单据");
                }
                savedId =
                        apply(
                                previous,
                                u,
                                field(p, "vendor", 80),
                                field(p, "category", 20),
                                field(p, "invoice", 40).toUpperCase(Locale.ROOT),
                                new BigDecimal(amount),
                                field(p, "purpose", 160),
                                now);
            }
            case "review" -> {
                check(role.equals("audit"), "仅复核员可处理");
                review(u,
                        Integer.parseInt(field(p, "id", 9)),
                        field(p, "state", 10),
                        field(p, "opinion", 160),
                        now);
            }
            case "withdraw", "confirm", "pay", "archive" ->
                    advance(op, u, role, find(Integer.parseInt(field(p, "id", 9))), p, now);
            case "list" -> {}
            default -> throw new IllegalArgumentException("未知操作");
        }
        // rows 可见单据，ids 可见单号集合，c 单据，e 日志。日志沿用单据权限。
        var rows =
                db.claims().stream()
                        .filter(c -> !me.staff() || u.equals(c.owner()))
                        .toList();
        var ids = new HashSet<Integer>();
        rows.forEach(c -> ids.add(c.id()));
        var visible = db.events().stream().filter(e -> ids.contains(e.id())).toList();
        var people = new HashSet<String>();
        people.add(u);
        rows.forEach(c -> people.add(c.owner()));
        visible.forEach(e -> people.add(e.actor()));
        return Map.of(
                "role", role,
                "profile", me,
                "user",
                u,
                "savedId",
                savedId,
                "names",
                accounts.names(people),
                "limits",
                Risk.LIMIT,
                "demo",
                demo,
                "claims",
                rows,
                "events",
                visible);
    }

    // u 申请人，vendor 商户，category 类别，invoice 票号，amount 金额，purpose 事由，time 提交时间。
    public void submit(
            String u,
            String vendor,
            String category,
            String invoice,
            BigDecimal amount,
            String purpose,
            LocalDateTime time) {
        apply(null, u, vendor, category, invoice, amount, purpose, time);
    }

    // previous 原单，空值代表新建。重提必须重新检查发票和风险，保留首次创建时间。
    private int apply(
            Claim previous,
            String u,
            String vendor,
            String category,
            String invoice,
            BigDecimal amount,
            String purpose,
            LocalDateTime time) {
        check(Risk.LIMIT.containsKey(category) && amount.signum() > 0, "类别或金额无效");
        check(invoice.matches("[A-Z0-9-]{4,40}"), "发票号需为 4 至 40 位字母、数字或短横线");
        // rows 全部单据，id 新单号，dup 是否与未驳回单据重票，c 历史单据。
        var rows = db.claims();
        int id =
                previous != null
                        ? previous.id()
                        : rows.stream().mapToInt(Claim::id).max().orElse(1000) + 1;
        boolean dup =
                rows.stream()
                        .anyMatch(c ->
                                c.id() != id
                                        && c.invoice().equalsIgnoreCase(invoice)
                                        && !editable(c));
        // history 同类已通过的金额与限额之比，r 风险评分及原因。
        var history =
                rows.stream()
                        .filter(c -> c.category().equals(category) && approved(c))
                        .map(c -> c.amount().doubleValue() / Risk.LIMIT.get(category))
                        .toList();
        var r = Risk.assess(category, amount.doubleValue(), dup, history);
        db.save(
                new Claim(
                        id,
                        u,
                        vendor,
                        category,
                        invoice,
                        amount,
                        purpose,
                        previous == null ? stamp(time) : previous.created(),
                        r.score(),
                        r.evidence(),
                        "待复核"),
                new Event(id, u, previous == null ? "提交报销" : "修改重提", purpose, stamp(time)),
                previous == null ? null : previous.state());
        return id;
    }

    // id 业务单号，c 当前单据。只有退回和撤回的单据可重新编辑。
    private Claim find(int id) {
        return db.claims().stream()
                .filter(c -> c.id() == id)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未找到单据"));
    }

    private boolean editable(Claim c) {
        return Set.of("已驳回", "已撤回").contains(c.state());
    }

    private boolean approved(Claim c) {
        return Set.of("已通过", "已付款", "已归档").contains(c.state());
    }

    // state 财务意见，note 说明，time 处理时间。高风险通过后需独立复审。
    public void review(String reviewer, int id, String state, String note, LocalDateTime time) {
        Claim c = find(id);
        check(!reviewer.equals(c.owner()), "不能审核自己的单据");
        check(c.state().equals("待复核"), "单据已处理，请刷新");
        check(Set.of("已通过", "已驳回").contains(state), "无效结论");
        if (state.equals("已通过") && c.score() >= 70) state = "待复审";
        change(c, reviewer, state, note, time);
    }

    // op 工作流操作，user 当前角色，p 表单，now 操作时间。所有权限和前置状态均在服务端验证。
    private void advance(
            String op, String user, String role, Claim c, Map<String, String> p, LocalDateTime now) {
        check(op.equals("withdraw") || !user.equals(c.owner()),"不能经办自己的单据");
        switch (op) {
            case "withdraw" -> {
                check(
                        role.equals("staff") && c.owner().equals(user) && c.state().equals("待复核"),
                        "仅申请人可在财务复核前撤回");
                change(c, user, "已撤回", "申请人撤回，允许修改重提", now);
            }
            case "confirm" -> {
                check(role.equals("admin") && c.state().equals("待复审"), "仅审计管理员可处理待复审单据");
                check(db.events().stream().noneMatch(e -> e.id()==c.id() && e.actor().equals(user)
                        && e.action().equals("待复审")), "初审人与复审人须不同");
                String decision = field(p, "state", 10); // decision 复审结论
                check(Set.of("已通过", "已驳回").contains(decision), "无效复审结论");
                change(c, user, decision, field(p, "opinion", 160), now);
            }
            case "pay" -> {
                check(role.equals("audit") && c.state().equals("已通过"), "仅财务可登记已通过且未付款的单据");
                // ref 外部付款凭证编号。本系统仅做登记，不发送支付请求。
                String ref = field(p, "reference", 40).toUpperCase(Locale.ROOT);
                check(ref.matches("[A-Z0-9-]{4,40}"), "凭证号需为 4 至 40 位字母、数字或短横线");
                check(
                        db.events().stream()
                                .noneMatch(e ->
                                        e.action().equals("已付款")
                                                && e.opinion().equals("付款凭证 " + ref)),
                        "付款凭证已登记");
                check(
                        db.claims().stream()
                                .noneMatch(a ->
                                        a.id() != c.id()
                                                && a.invoice().equalsIgnoreCase(c.invoice())
                                                && Set.of("已付款", "已归档").contains(a.state())),
                        "该发票已付款，不可重复登记");
                change(c, user, "已付款", "付款凭证 " + ref, now);
            }
            case "archive" -> {
                check(role.equals("admin") && c.state().equals("已付款"), "仅审计管理员可归档已付款单据");
                change(c, user, "已归档", field(p, "opinion", 160), now);
            }
            default -> throw new IllegalArgumentException("未知操作");
        }
    }

    // actor 操作人，next 目标状态，note 处理说明。携带原状态以阻止重复操作。
    private void change(Claim c, String actor, String next, String note, LocalDateTime time) {
        // 同票只能有一笔通过。冲突单仍留在当前审批环节，允许驳回修改。
        if (next.equals("已通过")) {
            check(
                    db.claims().stream()
                            .noneMatch(a ->
                                    a.id() != c.id()
                                            && a.invoice().equalsIgnoreCase(c.invoice())
                                            && approved(a)),
                    "该发票已有通过记录，请驳回并要求核对票号");
        }
        db.save(
                new Claim(
                        c.id(),
                        c.owner(),
                        c.vendor(),
                        c.category(),
                        c.invoice(),
                        c.amount(),
                        c.purpose(),
                        c.created(),
                        c.score(),
                        c.evidence(),
                        next),
                new Event(c.id(), actor, next, note, stamp(time)),
                c.state());
    }
}
