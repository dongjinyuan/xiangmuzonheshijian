package cn.fin;

import java.net.*;
import java.sql.*;

/** 只读诊断。无密码时仅读取本机服务握手，有密码时验证两张表的查询权限。 */
public class DatabaseCheck {
    public static void main(String[] args) throws Exception {
        // password 数据库口令，仅从当前进程环境获取，绝不打印。
        String password = System.getenv("DB_PASSWORD");
        if (password == null || password.isBlank()) {
            // socket 本机连接，input 握手数据流，version 服务端版本，ch 当前字符。
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 3306), 3000);
                socket.setSoTimeout(3000);
                var input = socket.getInputStream();
                input.skipNBytes(4);
                if (input.read() != 10) throw new IllegalStateException("未收到 MySQL 握手");
                var version = new StringBuilder();
                for (int ch; version.length() < 64 && (ch = input.read()) > 0; )
                    version.append((char) ch);
                System.out.println("MySQL " + version + " @ 127.0.0.1:3306 OK");
                System.out.println("未设置 DB_PASSWORD，仅验证服务，不验证账号。");
            }
            return;
        }
        // url 数据库地址，user 数据库用户，connection 数据库连接，query 查询，rows 汇总结果。
        String url =
                System.getenv()
                        .getOrDefault(
                                "DB_URL",
                                "jdbc:mysql://127.0.0.1:3306/finrisk?sslMode=PREFERRED&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&connectTimeout=3000");
        String user = System.getenv().getOrDefault("DB_USER", "finrisk");
        try (var connection = DriverManager.getConnection(url, user, password);
                var query = connection.createStatement();
                var rows =
                        query.executeQuery(
                                "SELECT VERSION(), DATABASE(), (SELECT COUNT(*) FROM claims),"
                                    + " (SELECT COUNT(*) FROM events)")) {
            rows.next();
            System.out.printf(
                    "MySQL %s 库 %s 报销 %d 笔 日志 %d 条%n",
                    rows.getString(1), rows.getString(2), rows.getLong(3), rows.getLong(4));
        }
    }
}
