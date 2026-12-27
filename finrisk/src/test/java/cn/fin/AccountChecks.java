package cn.fin;

import cn.fin.service.AccountService;
import cn.fin.service.ClaimService;
import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.util.*;

/** 账号验收。HTTP 用例仅对演示库运行，真实库用例由外层回滚事务包裹。 */
final class AccountChecks {
    static final ObjectMapper JSON = new ObjectMapper();
    static final String secret = "SmokeTest.2026";

    // name 登录名，target 申请角色，两个测试用户刻意使用同一姓名。
    static Map<String,String> form(String name, String target) {
        return Map.of("name","同名员工","login",name,"password",secret,"job","助理",
                "dept","D001","email","test@example.org","target",target,"reason","轮岗实习");
    }

    static void require(boolean value, String msg) {
        if (!value) throw new AssertionError(msg);
    }

    // path 接口路径，token 会话令牌，data 输入参数，为空时执行只读请求。
    static JsonNode api(String path, String token, Map<String,String> data) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+SpringSmoke.port+"/api/"+path))
                .header("X-Session",token).header("Content-Type","application/json");
        if (data!=null) b.POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(data)));
        var response = SpringSmoke.client.send(b.build(), HttpResponse.BodyHandlers.ofString());
        require(response.statusCode()==200,"HTTP "+path+" "+response.statusCode());
        return JSON.readTree(response.body());
    }
    static String login(String login, String raw) throws Exception {
        String token=api("sessions","",Map.of("user",login,"password",raw)).path("token").asText();
        require(!token.isEmpty(),"登录失败");
        return token;
    }

    static void demo(String admin, String audit, String staff) throws Exception {
        var a = api("accounts/register","",form("person_a","audit"));
        var b = api("accounts/register","",form("person_b","staff"));
        require(a.path("id").asText().matches("[a-f0-9]{32}") && !a.path("id").equals(b.path("id")),
                "唯一编号错误");
        require(api("accounts/register","",form("PERSON_A","admin")).has("error"),"重复注册");
        String first=login("person_a",secret), second=login("person_b",secret);
        var center=api("accounts/center",first,null);
        require(center.at("/profile/role").asText().equals("staff") && center.path("people").isEmpty()
                && !center.toString().contains("password"),"越权或敏感字段泄露");
        var request=center.at("/requests/0/id").asText();
        var decision=Map.of("id",request,"decision","已通过","opinion","确认岗位");
        require(api("accounts/decide",first,decision).has("error")
                && api("accounts/decide",audit,decision).has("error"),"越权审批");
        require(api("accounts/request",first,Map.of("target","admin","reason","重复申请")).has("error"),"重复申请");
        require(api("models",staff,null).has("error") && api("models",admin,null).has("gpt"),"模型配置权限");
        require(!api("accounts/center",second,null).toString().contains(request),"他人审批记录泄露");
        SpringSmoke.post("invoice/info",second,"id=1001","无权");
        require(!SpringSmoke.draft(second,"GET","").contains("DraftShop"),"跨用户草稿");
        require(!api("accounts/decide",admin,decision).has("error"),"审批失败");
        require(api("accounts/decide",admin,decision).has("error"),"重复审批");
        require(api("accounts/center",first,null).has("error"),"升级未失效");
        first=login("person_a",secret);
        var auditor=api("accounts/center",first,null);
        require(auditor.at("/profile/role").asText().equals("audit"),"角色未升级");
        for(var p:auditor.path("people"))require("staff".equals(p.path("role").asText()),"同级可见");
        require(!api("accounts/request",second,Map.of("target","admin","reason","职责调整")).has("error"),"申请失败");
        String other=api("accounts/center",second,null).at("/requests/0/id").asText();
        require(!api("accounts/decide",admin,Map.of("id",other,"decision","已驳回","opinion","缺少说明")).has("error"),"驳回失败");
        require(api("accounts/center",second,null).at("/requests/0/decision").asText().equals("已驳回"),"驳回丢失");
        require(!api("accounts/profile",second,Map.of("name","新姓名","job","文员","phone","12345678901","role","admin")).has("error"),"更新档案");
        var after=api("accounts/center",second,null).path("profile");
        require(after.path("id").equals(b.path("id")) && after.path("role").asText().equals("staff")
                && after.path("name").asText().equals("新姓名"),"编号变动或直接提权");
        require(!api("accounts/password",second,Map.of("oldPassword",secret,"password",secret+"x")).has("error"),"修改密码");
        require(api("accounts/center",second,null).has("error") &&
                api("sessions","",Map.of("user","person_b","password",secret)).has("error"),"旧密码仍有效");
        second=login("person_b",secret+"x");
        require(!api("accounts/manage",admin,Map.of("id",b.path("id").asText(),"dept","D004","enabled","0")).has("error"),"停用失败");
        require(api("accounts/center",second,null).has("error")
                && api("sessions","",Map.of("user","person_b","password",secret+"x")).has("error"),"停用仍可访问");
        SpringSmoke.post("logout",first,"","{}");
        System.out.println("PASS HTTP registration, isolation, decisions, password and disabling");
    }

    static void mysql(ClaimService service, String adminToken) {
        AccountService accounts=service.accounts;
        var admin=service.actor(adminToken,false);
        String suffix=UUID.randomUUID().toString().substring(0,8);
        accounts.change(admin,"department",Map.of("name","回滚测试"+suffix));
        var registration=accounts.register(form("user_"+suffix,"audit"));
        var person=accounts.current(accounts.login(registration.get("login"),secret));
        require(person.id().equals(registration.get("id")) && person.staff(),"MySQL 编号与初始权限");
        var request=accounts.requests(person).get(0);
        accounts.change(admin,"decide",Map.of("id",request.id(),"decision","已通过","opinion","岗位匹配"));
        var upgraded=accounts.current(accounts.login(person.login(),secret));
        require(upgraded.role().equals("audit") && upgraded.id().equals(person.id()),"MySQL 审批");
        require(accounts.directory(upgraded).stream().allMatch(AccountService.Person::staff),"权限过滤");
        System.out.println("PASS MySQL department + registration + approval + directory");
    }
}
