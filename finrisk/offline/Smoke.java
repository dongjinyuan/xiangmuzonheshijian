package cn.fin;

import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * 演示数据回归测试。port 随机端口，client 请求客户端，op 接口名，token 登录凭证， form 表单，expected 预期片段，req 请求，body 响应，role 角色，m
 * 令牌匹配器。 args 启动参数，ctx 应用上下文，path 资源路径，res 资源响应，wallpaper 背景图响应。 employee、audit、admin
 * 分别为员工、复核、审计令牌，result 提交结果，review 复核表单，t 失败原因。
 */
public class Smoke {
    static int port;
    static HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    static String post(String op, String token, String form, String expected) throws Exception {
        var req =
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + op))
                        .header("X-Session", token)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form))
                        .build();
        var body = client.send(req, HttpResponse.BodyHandlers.ofString()).body();
        if (!body.contains(expected))
            throw new AssertionError(op + " " + body.substring(0, Math.min(150, body.length())));
        System.out.println("PASS " + op + " " + expected);
        return body;
    }

    static String login(String role) throws Exception {
        var m =
                Pattern.compile("[a-f0-9-]{36}")
                        .matcher(post("login", "", "user=" + role + "&password=demo123", "token"));
        if (!m.find()) throw new AssertionError();
        return m.group();
    }

    public static void main(String[] args) {
        try {
            port = Demo.start(0);
            for (String path :
                    List.of(
                            "/",
                            "/js/common.js",
                            "/js/login.js",
                            "/js/rules.js",
                            "/js/audit.js",
                            "/js/navigation.js",
                            "/js/dashboard.js",
                            "/js/claims.js",
                            "/js/review.js",
                            "/js/main.js",
                            "/css/style.css")) {
                var res =
                        client.send(
                                HttpRequest.newBuilder(
                                                URI.create("http://127.0.0.1:" + port + "" + path))
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() != 200 || res.body().isBlank()) throw new AssertionError(path);
                System.out.println("PASS " + path);
            }
            var wallpaper =
                    client.send(
                            HttpRequest.newBuilder(
                                            URI.create(
                                                    "http://127.0.0.1:" + port + "/images/sky.png"))
                                    .build(),
                            HttpResponse.BodyHandlers.ofByteArray());
            if (wallpaper.statusCode() != 200
                    || !wallpaper
                            .headers()
                            .firstValue("Content-Type")
                            .orElse("")
                            .startsWith("image/png")
                    || javax.imageio.ImageIO.read(
                                    new java.io.ByteArrayInputStream(wallpaper.body()))
                            == null) throw new AssertionError("Invalid login background");
            System.out.println("PASS /images/sky.png");
            post("login", "", "user=audit&password=x", "错误");
            String employee = login("staff"), audit = login("audit"), admin = login("admin");
            String form =
                    "vendor=Test&category="
                            + URLEncoder.encode("办公采购", "UTF-8")
                            + "&invoice=FP202636&purpose=test&amount=";
            post("submit", employee, form + "0", "无效");
            String result = post("submit", employee, form + "6800", "发票号重复");
            if (result.contains("\"owner\":\"wu\"") || !result.contains("\"score\":100"))
                throw new AssertionError();
            String review =
                    "id=1039&state=" + URLEncoder.encode("已驳回", "UTF-8") + "&opinion=duplicate";
            post("review", employee, review, "仅复核员");
            post("review", admin, review, "仅复核员");
            post("review", audit, review, "duplicate");
            post("review", audit, review, "已处理");
            post("list", employee, "", "duplicate");
            post("logout", employee, "", "{}");
            post("list", employee, "", "重新登录");
            System.exit(0);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }
}
