package cn.fin;

import cn.fin.service.ProcessCache;
import java.util.UUID;
import redis.clients.jedis.Jedis;

/** 在 IDEA 中直接运行。仅检查和删除本次生成的两个临时键，不扫描真实会话和草稿。 */
public final class RedisSmoke {
    public static void main(String[] args) {
        // run 测试批次，token 临时登录令牌，owner 虚构申请人编号。
        String run = UUID.randomUUID().toString(), token = UUID.randomUUID().toString();
        String owner = UUID.randomUUID().toString().replace("-", "");
        System.setProperty("finrisk.testRun",run);
        var cache = new ProcessCache(false);
        if (cache.memory) throw new IllegalStateException("请设置 CACHE_MODE=redis 后重试");
        String prefix = "finrisk:v2:test:" + run + ":mysql:";
        String sessionKey = prefix + "session:" + token, draftKey = prefix + "draft:" + owner + ":0";
        int port = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT","6379"));
        try (var client = new Jedis("127.0.0.1",port,1800)) {
            String password = System.getenv().getOrDefault("REDIS_PASSWORD","");
            if (!password.isBlank()) client.auth(password);
            try {
                cache.login(token,owner + ":1");
                String revision = cache.update(owner,0,"","{}");
                long session = client.ttl(sessionKey), draft = client.ttl(draftKey);
                if (session < 7190 || session > 7200 || draft < 86390 || draft > 86400)
                    throw new AssertionError("过期时间不符合预期");
                System.out.println("PASS session TTL=" + session + "s, draft TTL=" + draft + "s");
                if (!revision.equals(cache.draft(owner,0).get("revision")))
                    throw new AssertionError("草稿版本不符");
                cache.update(owner,0,revision,null);
                cache.logout(token);
                if (client.exists(draftKey) || client.exists(sessionKey))
                    throw new AssertionError("临时键未删除");
                System.out.println("PASS draft removal and logout");
            } finally {
                client.del(sessionKey,draftKey);
            }
        }
    }
}
