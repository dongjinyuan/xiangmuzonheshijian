package cn.fin;

import static java.nio.charset.StandardCharsets.UTF_8;

import cn.fin.demo.DemoData;

import com.sun.net.httpserver.*;

import java.net.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/**
 * 纯 JDK 演示入口。o 待序列化对象，s 字符串，list 列表，m 映射，fields 字段集合， f 为记录字段或拆分后的键值对，e 为映射项或异常，args 启动参数，ignored
 * 可忽略的浏览器异常。 port 监听端口，l 演示服务，server HTTP 服务，x 请求上下文，path 路径，body 响应字节， type 内容类型，p 表单参数集合，pair
 * 单个键值对。
 */
public class Demo {
    static String json(Object o) {
        if (o instanceof Number || o instanceof Boolean) return o.toString();
        if (o instanceof String s)
            return "\""
                    + s.replace("\\", "\\\\")
                            .replace("\"", "\\\"")
                            .replace("\n", "\\n")
                            .replace("\r", "\\r")
                            .replace("\t", "\\t")
                    + "\"";
        if (o instanceof List<?> list)
            return "[" + String.join(",", list.stream().map(Demo::json).toList()) + "]";
        if (o instanceof Map<?, ?> m)
            return "{"
                    + String.join(
                            ",",
                            m.entrySet().stream()
                                    .map(e -> json(e.getKey()) + ":" + json(e.getValue()))
                                    .toList())
                    + "}";
        Map<String, Object> fields = new HashMap<>();
        try {
            for (var f : o.getClass().getRecordComponents())
                fields.put(f.getName(), f.getAccessor().invoke(o));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return json(fields);
    }

    public static void main(String[] args) throws Exception {
        start(8096);
        if (args.length > 0 && java.awt.Desktop.isDesktopSupported()) {
            try {
                java.awt.Desktop.getDesktop().browse(URI.create("http://127.0.0.1:8096"));
            } catch (Exception ignored) {
                System.out.println("Open the printed URL in your browser.");
            }
        }
    }

    static int start(int port) throws Exception {
        var l = DemoData.seed();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext(
                "/",
                x -> {
                    try (x) {
                        String path = x.getRequestURI().getPath();
                        byte[] body;
                        String type;
                        if (path.startsWith("/api/") && x.getRequestMethod().equals("POST")) {
                            type = "application/json";
                            try {
                                Map<String, String> p = new HashMap<>();
                                for (String pair :
                                        new String(x.getRequestBody().readNBytes(8192), UTF_8)
                                                .split("&")) {
                                    String[] f = pair.split("=", 2);
                                    if (f.length == 2) p.put(f[0], URLDecoder.decode(f[1], UTF_8));
                                }
                                body =
                                        json(l.call(
                                                        path.substring(5),
                                                        Objects.toString(
                                                                x.getRequestHeaders()
                                                                        .getFirst("X-Session"),
                                                                ""),
                                                        p))
                                                .getBytes(UTF_8);
                            } catch (IllegalArgumentException e) {
                                body = json(Map.of("error", e.getMessage())).getBytes(UTF_8);
                            }
                        } else {
                            if (path.equals("/")) path = "/index.html";
                            if (!Set.of(
                                            "/index.html",
                                            "/js/common.js",
                                            "/js/login.js",
                                            "/js/rules.js",
                                            "/js/audit.js",
                                            "/js/navigation.js",
                                            "/js/dashboard.js",
                                            "/js/claims.js",
                                            "/js/review.js",
                                            "/js/invoice.js", "/js/main.js",
                                            "/css/style.css",
                                            "/images/sky.png")
                                    .contains(path)) {
                                x.sendResponseHeaders(404, -1);
                                return;
                            }
                            type =
                                    path.endsWith(".png")
                                            ? "image/png"
                                            : path.endsWith("js")
                                                    ? "text/javascript"
                                                    : path.endsWith("css")
                                                            ? "text/css"
                                                            : "text/html";
                            body = Files.readAllBytes(Path.of("src/main/resources/static" + path));
                        }
                        x.getResponseHeaders()
                                .set(
                                        "Content-Type",
                                        type.equals("image/png") ? type : type + "; charset=utf-8");
                        x.getResponseHeaders().set("Cache-Control", "no-store");
                        x.sendResponseHeaders(200, body.length);
                        x.getResponseBody().write(body);
                    }
                });
        server.start();
        System.out.println("http://127.0.0.1:" + server.getAddress().getPort());
        return server.getAddress().getPort();
    }
}
