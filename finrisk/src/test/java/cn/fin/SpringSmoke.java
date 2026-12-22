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
public class SpringSmoke {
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
            var ctx =
                    org.springframework.boot.SpringApplication.run(
                            Application.class, "--spring.profiles.active=demo", "--server.port=0");
            port =
                    ((org.springframework.boot.web.servlet.context
                                            .ServletWebServerApplicationContext)
                                    ctx)
                            .getWebServer()
                            .getPort();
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
                            "/js/invoice.js",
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
            post("submit", employee, form + "0", "上传发票");
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(320, 120, 1), "png", png);
            String boundary = "Finrisk123";
            var parts = new java.io.ByteArrayOutputStream();
            for (String pair : (form + "6800").split("&")) {
                String[] kv = pair.split("=", 2);
                parts.write(
                        ("--"
                                        + boundary
                                        + "\r\nContent-Disposition: form-data; name=\""
                                        + kv[0]
                                        + "\"\r\n\r\n"
                                        + URLDecoder.decode(kv[1], "UTF-8")
                                        + "\r\n")
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            parts.write(
                    ("--"
                                    + boundary
                                    + "\r\n"
                                    + "Content-Disposition: form-data; name=\"attachment\";"
                                    + " filename=\"test.png\"\r\n"
                                    + "Content-Type: image/png\r\n\r\n")
                            .getBytes());
            parts.write(png.toByteArray());
            parts.write(("\r\n--" + boundary + "--\r\n").getBytes());
            var request =
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/submit"))
                            .header("X-Session", employee)
                            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                            .POST(HttpRequest.BodyPublishers.ofByteArray(parts.toByteArray()))
                            .build();
            String result = client.send(request, HttpResponse.BodyHandlers.ofString()).body();
            if (!result.contains("发票号重复"))
                throw new AssertionError(result.substring(0, Math.min(180, result.length())));
            String info = post("invoice/info", audit, "id=1039", "test.png");
            String fileId =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(info)
                            .path("files")
                            .get(0)
                            .path("fileId")
                            .asText();
            var download =
                    HttpRequest.newBuilder(
                                    URI.create(
                                            "http://127.0.0.1:"
                                                    + port
                                                    + "/api/invoice/download?id=1039&fileId="
                                                    + fileId))
                            .header("X-Session", audit)
                            .GET()
                            .build();
            if (!Arrays.equals(
                    png.toByteArray(),
                    client.send(download, HttpResponse.BodyHandlers.ofByteArray()).body()))
                throw new AssertionError("下载内容不一致");
            post(
                    "invoice/review",
                    audit,
                    "id=1039&fileId=" + fileId + "&provider=deepseek",
                    "确认云端");
            if ("http://127.0.0.1:19099/v1/chat/completions"
                    .equals(System.getenv("LOCAL_MODEL_URL"))) {
                // mock 只接收合成测试数据，不访问真实云服务。
                var mock =
                        com.sun.net.httpserver.HttpServer.create(
                                new InetSocketAddress("127.0.0.1", 19099), 0);
                mock.createContext(
                        "/v1/chat/completions",
                        exchange -> {
                            String body =
                                    new String(
                                            exchange.getRequestBody().readAllBytes(),
                                            java.nio.charset.StandardCharsets.UTF_8);
                            if (!body.contains("FP202636") || !body.contains("messages"))
                                throw new AssertionError();
                            byte[] response =
                                    "{\"choices\":[{\"message\":{\"content\":\"Mock invoice review\"}}]}"
                                            .getBytes();
                            exchange.sendResponseHeaders(200, response.length);
                            exchange.getResponseBody().write(response);
                            exchange.close();
                        });
                mock.start();
                try {
                    post(
                            "invoice/review",
                            audit,
                            "id=1039&fileId=" + fileId + "&provider=local",
                            "Mock invoice review");
                    post("invoice/info", admin, "id=1039", "Mock invoice review");
                } finally {
                    mock.stop(0);
                }
            }
            post("invoice/info", employee, "id=1002", "无权");
            post("invoice/review", employee, "id=1039&fileId=no&provider=local", "仅财务");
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
            ctx.close();
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }
}
