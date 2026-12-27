package cn.fin;

import cn.fin.demo.DemoData;
import cn.fin.repository.MysqlStore;
import cn.fin.service.ClaimService;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@SpringBootApplication
public class Application {
    // args 启动参数，open 是否打开浏览器，app 应用，context 运行上下文，url 访问地址，ex 浏览器异常。
    public static void main(String[] args) {
        boolean open = Arrays.asList(args).contains("--open-browser=true");
        var app = new SpringApplication(Application.class);
        if (open) {
            app.setHeadless(false);
        }
        var context = (ServletWebServerApplicationContext) app.run(args);
        String url = "http://127.0.0.1:" + context.getWebServer().getPort() + "/";
        System.out.println("Finrisk ready: " + url);
        if (open) {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ex) {
                System.err.println("Browser launch failed: " + ex + "\nOpen manually: " + url);
            }
        }
    }

    @Bean
    @Profile("demo")
    ClaimService sampleLedger() {
        return DemoData.seed();
    }

    // jdbc 执行 SQL，tx 控制事务。只有演示模式使用内存数据。
    @Bean
    @Profile("!demo")
    ClaimService mysqlLedger(JdbcTemplate jdbc, TransactionTemplate tx) {
        // 启动时只检查列和访问权限，不读取业务数据，避免首次提交才发现连库失败。
        if (System.getenv("DB_PASSWORD") == null || System.getenv("DB_PASSWORD").isBlank()) {
            throw new IllegalStateException("请在 IDEA 运行配置中填写 DB_PASSWORD");
        }
        // 启动时显示实际服务器版本和端口，避免把 JDBC 驱动版本当成数据库版本。
        System.out.println(jdbc.queryForObject("SELECT CONCAT('Finrisk MySQL ', VERSION(), ' @ ', @@port, ' / ', DATABASE())", String.class));
        jdbc.queryForList("SELECT id,owner_id,vendor,category,invoice,amount,purpose,created,score,evidence,state FROM claims LIMIT 0");
        jdbc.queryForList("SELECT seq,claim_id,actor,action_name,opinion,occurred FROM events LIMIT 0");
        return new ClaimService(new MysqlStore(jdbc, tx), false,
                new cn.fin.service.AccountService(jdbc, tx, false));
    }
}
