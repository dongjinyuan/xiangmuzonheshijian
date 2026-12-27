package cn.fin.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;
import static cn.fin.service.ClaimService.check;

/** 账号、档案、部门与权限申请。所有身份判定取自数据库，不采信前端传来的角色。 */
public final class AccountService {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final boolean demo;
    // id 账户编号，login 登录名，name 姓名，role 权限，version 会话版本。
    public record Person(String id, String login, String name, String role, String dept,
                         String department, String job, String phone, String email,
                         boolean enabled, String created, int version) {
        public boolean staff() { return role.equals("staff"); }
        public boolean admin() { return role.equals("admin"); }
    }
    public record Department(String id, String name, String contact) {}
    // applicant 申请人编号，target 目标角色，reviewer 审批人，opinion 审批意见。
    public record Request(String id, String applicant, String name, String login, String department,
                          String target, String reason, String decision, String reviewer,
                          String opinion, String created, String decided) {}

    public static AccountService demo() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + uid()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE", "sa", "");
        return new AccountService(new JdbcTemplate(ds),
                new TransactionTemplate(new DataSourceTransactionManager(ds)), true);
    }

    public AccountService(JdbcTemplate jdbc, TransactionTemplate transaction, boolean demo) {
        this.db = jdbc;
        this.tx = transaction;
        this.demo = demo;
        // 已升级的库启动时无需再授予建表权限。
        if (demo || db.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE "
                + "table_schema=DATABASE() AND table_name IN ('fin_department','fin_account','fin_role_request')",
                Integer.class) != 3) {
            var sql = new ResourceDatabasePopulator(new ClassPathResource("db/accounts.sql"));
            sql.setSqlScriptEncoding("UTF-8");
            sql.execute(Objects.requireNonNull(db.getDataSource()));
        }
        tx.executeWithoutResult(status -> {
            if (db.queryForObject("SELECT COUNT(*) FROM fin_department", Integer.class) == 0) {
                db.update("INSERT INTO fin_department(dept_id,dept_name) VALUES "
                        + "('D001','综合办公室'),('D002','财务部'),('D003','审计部'),('D004','技术部')");
            }
            seed("staff","林晓","staff","D001","职员");
            seed("audit","周宁","audit","D002","财务复核员");
            seed("admin","系统管理员","admin","D003","审计管理员");
            if (demo) {
                seed("chen","陈宇","staff","D004","工程师");
                seed("wu","吴桐","staff","D001","职员");
            }
        });
    }

    // 只在第一次建档时读取原来的口令，之后保留用户自行修改的密码和资料。
    private void seed(String login, String name, String role, String dept, String job) {
        if (idOf(login) != null) return;
        String raw = demo ? "demo123" : System.getenv(login.toUpperCase(Locale.ROOT) + "_PASSWORD");
        check(demo || raw != null && raw.length() >= 8, "首次启动请配置 " + login + " 的初始口令");
        String id = uid();
        insert(id, login, name, role, dept, job, "", "", raw);
        if (!demo) {
            // 仅将旧系统固定身份改为独立编号，不改金额、状态、文件和审批意见。
            db.update("UPDATE claims SET owner_id=? WHERE owner_id=?", id, login);
            db.update("UPDATE events SET actor=? WHERE actor=?", id, login);
            db.update("UPDATE model_review SET actor=? WHERE actor=?", id, login);
        }
    }

    public String idOf(String login) {
        return db.queryForList("SELECT account_id FROM fin_account WHERE login_name=?", String.class, login)
                .stream().findFirst().orElse(null);
    }

    private static String uid() { return UUID.randomUUID().toString().replace("-", ""); }
    private static String now() { return ClaimService.stamp(LocalDateTime.now()); }
    private static String field(Map<String,String> data, String key, int max) {
        return ClaimService.field(data, key, max);
    }
    private static String optional(Map<String,String> data, String key, int max) {
        String value = data.getOrDefault(key, "").strip();
        check(value.length() <= max && value.chars().noneMatch(Character::isISOControl), "请检查输入长度和格式");
        return value;
    }

    private void insert(String id, String login, String name, String role, String dept, String job,
                        String phone, String email, String password) {
        db.update("INSERT INTO fin_account(account_id,login_name,full_name,role_code,dept_id,job_title,"
                + "phone,email,password_hash,created_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                id, login, name, role, dept, job, phone, email, Passwords.hash(password), now());
    }

    // 查询明确列出公开档案字段，不将密码摘要装入响应对象。
    private List<Person> people(String where, Object... args) {
        return db.query("SELECT a.*, d.dept_name FROM fin_account a JOIN fin_department d ON d.dept_id=a.dept_id "
                + where + " ORDER BY a.created_at DESC,a.login_name",
                (r,i) -> new Person(r.getString("account_id"),r.getString("login_name"),r.getString("full_name"),
                        r.getString("role_code"),r.getString("dept_id"),r.getString("dept_name"),
                        r.getString("job_title"),r.getString("phone"),r.getString("email"),
                        r.getInt("enabled")==1,r.getString("created_at"),r.getInt("auth_version")), args);
    }

    private Person get(String id) {
        return people("WHERE a.account_id=?",id).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("账号不存在"));
    }

    private boolean valid(String id, String raw) {
        String hash = db.queryForObject("SELECT password_hash FROM fin_account WHERE account_id=?",String.class,id);
        return Passwords.matches(raw, hash);
    }

    public String login(String login, String password) {
        String id = idOf(login.strip().toLowerCase(Locale.ROOT));
        check(id != null && valid(id,password), "账号或密码错误");
        Person p = get(id);
        check(p.enabled(), "账号已停用，请联系管理员");
        return id + ":" + p.version();
    }

    public Person current(String session) {
        check(session != null && session.matches("[a-f0-9]{32}:[0-9]+"), "请重新登录");
        var rows = people("WHERE a.account_id=? AND a.enabled=1 AND a.auth_version=?",
                session.substring(0,32), Integer.parseInt(session.substring(33)));
        check(rows.size() == 1, "请重新登录");
        return rows.get(0);
    }

    public Map<String,String> names(Set<String> ids) {
        var result = new HashMap<String,String>();
        db.query("SELECT account_id,full_name FROM fin_account", (org.springframework.jdbc.core.RowCallbackHandler) r -> {
            if (ids.contains(r.getString(1))) result.put(r.getString(1),r.getString(2));
        });
        return result;
    }

    public List<Department> departments(boolean internal) {
        return db.query("SELECT dept_id,dept_name,contact FROM fin_department ORDER BY dept_id",
                (r,i) -> new Department(r.getString(1),r.getString(2),internal ? r.getString(3) : ""));
    }

    private String dept(Map<String,String> data) {
        String id = field(data,"dept",32);
        check(db.queryForObject("SELECT COUNT(*) FROM fin_department WHERE dept_id=?",Integer.class,id)==1,
                "请先选择有效部门");
        return id;
    }

    private void checkContact(String phone, String email) {
        check(!phone.isEmpty() || !email.isEmpty(), "请至少填写手机或邮箱中的一项");
        check(phone.isEmpty() || phone.matches("[+0-9][0-9 -]{5,23}"), "联系电话格式错误");
        check(email.isEmpty() || email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"), "邮箱格式错误");
    }

    private String password(Map<String,String> data) {
        String value = data.getOrDefault("password","");
        check(value.length() >= 8 && value.length() <= 128 && !value.isBlank(), "密码需为 8 到 128 位");
        return value;
    }

    public Map<String,String> register(Map<String,String> data) {
        return tx.execute(status -> {
            String login = field(data,"login",32).toLowerCase(Locale.ROOT);
            check(login.matches("[a-z][a-z0-9_.-]{2,31}"), "账号需用字母开头，允许 3 到 32 位字母、数字、点、横线和下划线");
            check(idOf(login)==null, "该登录名已注册");
            String id = uid(), phone = optional(data,"phone",24), email = optional(data,"email",100);
            checkContact(phone,email);
            insert(id,login,field(data,"name",40),"staff",dept(data),field(data,"job",40),phone,email,password(data));
            String target = data.getOrDefault("target","staff");
            if (!target.equals("staff")) request(get(id),target,field(data,"reason",160));
            return Map.of("id",id,"login",login);
        });
    }

    // 权限顺序用于人员档案的可见范围。报销审批另按岗位分工校验。
    private static int rank(String role) {
        return switch(role) {
            case "staff" -> 1;
            case "audit" -> 2;
            case "admin" -> 3;
            default -> throw new IllegalArgumentException("未知角色");
        };
    }

    public List<Person> directory(Person p) {
        check(!p.staff(),"无权查看人员档案");
        return people(p.admin() ? "WHERE a.role_code IN ('staff','audit')" : "WHERE a.role_code='staff'");
    }

    public List<Request> requests(Person p) {
        String sql = "SELECT q.*,a.full_name,a.login_name,d.dept_name,v.full_name AS reviewer "
                + "FROM fin_role_request q JOIN fin_account a ON a.account_id=q.applicant_id "
                + "JOIN fin_department d ON a.dept_id=d.dept_id LEFT JOIN fin_account v ON v.account_id=q.reviewer_id "
                + (p.admin() ? "" : "WHERE q.applicant_id=? ")
                + "ORDER BY q.pending_id IS NULL, q.created_at DESC";
        return db.query(sql,(r,i) -> new Request(r.getString("request_id"),r.getString("applicant_id"),
                r.getString("full_name"),r.getString("login_name"),r.getString("dept_name"),
                r.getString("target_role"),r.getString("reason"),r.getString("decision"),
                r.getString("reviewer"),r.getString("opinion"),r.getString("created_at"),r.getString("decided_at")),
                p.admin() ? new Object[0] : new Object[]{p.id()});
    }

    private void request(Person p, String target, String reason) {
        check(rank(target)>rank(p.role()),"只能申请比当前级别更高的角色");
        check(db.queryForObject("SELECT COUNT(*) FROM fin_role_request WHERE pending_id=?",Integer.class,p.id())==0,
                "已有待审批申请");
        db.update("INSERT INTO fin_role_request(request_id,applicant_id,pending_id,target_role,reason,decision,"
                + "created_at) VALUES(?,?,?,?,?,'待审批',?)",uid(),p.id(),p.id(),target,reason,now());
    }

    // 先锁定待审记录，再在同一事务内更新决定和角色，拒绝重复审批与自批。
    private void decide(Person actor, Map<String,String> data) {
        String id = field(data,"id",32), decision = field(data,"decision",10);
        check(Set.of("已通过","已驳回").contains(decision),"请选择审批结论");
        var rows = db.queryForList("SELECT applicant_id,target_role FROM fin_role_request "
                + "WHERE request_id=? AND pending_id IS NOT NULL FOR UPDATE",id);
        check(rows.size()==1,"申请已处理或不存在");
        String applicant = rows.get(0).get("applicant_id").toString();
        String target = rows.get(0).get("target_role").toString();
        check(!actor.id().equals(applicant),"不能审批自己的申请");
        if (decision.equals("已通过")) {
            Person owner = get(applicant);
            check(owner.enabled() && rank(owner.role()) < rank(target), "请检查申请人的账号状态和权限");
            check(db.update("UPDATE fin_account SET role_code=?,auth_version=auth_version+1 "
                    + "WHERE account_id=? AND enabled=1 AND role_code=?",target,applicant,owner.role())==1,"账号已变更");
        }
        check(db.update("UPDATE fin_role_request SET decision=?,reviewer_id=?,opinion=?,decided_at=?,"
                + "pending_id=NULL WHERE request_id=? AND pending_id IS NOT NULL",decision,actor.id(),
                field(data,"opinion",160),now(),id)==1,"该申请已处理");
    }

    public void change(Person actor, String op, Map<String,String> data) {
        tx.executeWithoutResult(status -> {
            switch (op) {
                case "profile" -> {
                    String phone = optional(data,"phone",24), email = optional(data,"email",100);
                    checkContact(phone,email);
                    db.update("UPDATE fin_account SET full_name=?,job_title=?,phone=?,email=? WHERE account_id=?",
                            field(data,"name",40),field(data,"job",40),phone,email,actor.id());
                }
                case "password" -> {
                    check(valid(actor.id(),data.get("oldPassword")),"原密码错误");
                    db.update("UPDATE fin_account SET password_hash=?,auth_version=auth_version+1 WHERE account_id=?",
                            Passwords.hash(password(data)),actor.id());
                }
                case "request" -> request(actor,field(data,"target",12),field(data,"reason",160));
                case "decide","department","manage" -> {
                    check(actor.admin(),"仅管理员可操作");
                    if (op.equals("decide")) decide(actor,data);
                    if (op.equals("department")) {
                        String id = optional(data,"id",32), name = field(data,"name",60);
                        String contact = optional(data,"contact",80);
                        if (id.isEmpty()) db.update("INSERT INTO fin_department(dept_id,dept_name,contact) VALUES(?,?,?)",
                                uid(),name,contact);
                        else check(db.update("UPDATE fin_department SET dept_name=?,contact=? WHERE dept_id=?",
                                name,contact,id)==1,"部门不存在");
                    }
                    if (op.equals("manage")) {
                        Person target = get(field(data,"id",32));
                        check(!target.admin(),"不能操作同级管理员");
                        String enabled = field(data,"enabled",1);
                        check(Set.of("1","0").contains(enabled),"启用状态无效");
                        // 管理页只能收回复核权或调部门，授予新权限必须走申请审批。
                        String role = "yes".equals(data.get("revoke")) ? "staff" : target.role();
                        check(db.update("UPDATE fin_account SET dept_id=?,enabled=?,role_code=?,"
                                + "auth_version=auth_version+1 WHERE account_id=? AND role_code=?",
                                dept(data),Integer.parseInt(enabled),role,target.id(),target.role())==1,"账号已变更");
                    }
                }
                default -> throw new IllegalArgumentException("不支持此操作");
            }
        });
    }
}
