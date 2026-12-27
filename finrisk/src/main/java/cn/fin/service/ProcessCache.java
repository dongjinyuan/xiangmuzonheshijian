package cn.fin.service;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.exceptions.JedisException;

import java.util.*;
import java.util.function.Function;

/** 登录态和可恢复表单。生产模式不在 Redis 故障时接受旧会话。 */
public final class ProcessCache {
    // prefix 是缓存键前缀，隔离演示、正式和每次测试的数据。
    private final String prefix;
    // 仅演示模式或显式指定 memory 时启用内存实现。运行中不自动切换存储。
    public final boolean memory;

    private record Entry(String value, long expiry) {}

    private final Map<String, Entry> local = new HashMap<>();

    private synchronized String read(String key) {
        long now = System.currentTimeMillis();
        local.values().removeIf(e -> e.expiry() <= now);
        return local.containsKey(key) ? local.get(key).value() : null;
    }

    private synchronized void put(String key, String value, long seconds) {
        local.put(key, new Entry(value, System.currentTimeMillis() + seconds * 1000));
    }

    // port 是本机 Redis 8 监听端口，password 是可选认证口令。
    private final int port = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
    private final String password = System.getenv().getOrDefault("REDIS_PASSWORD", "");

    public ProcessCache(boolean demo) {
        memory =
                "memory"
                        .equals(
                                System.getenv()
                                        .getOrDefault("CACHE_MODE", demo ? "memory" : "redis"));
        // testRun 是每次测试独有的编号，避免覆盖日常使用的草稿。
        String testRun = System.getProperty("finrisk.testRun", "");
        prefix = "finrisk:v2:" + (testRun.isEmpty() ? "" : "test:" + testRun + ":")
                + (demo ? "demo:" : "mysql:");
        if (!memory) {
            // version 取自正在监听的服务，及时发现误启动的旧版 Redis。
            String version = use(client -> client.info("server")).lines()
                    .filter(line -> line.startsWith("redis_version:"))
                    .map(line -> line.substring("redis_version:".length()).trim())
                    .findFirst().orElse("");
            if (!version.matches("[0-9]+\\..*") || Integer.parseInt(version.split("\\.")[0]) < 8)
                throw new IllegalStateException("请在本机 " + port + " 端口启动 Redis 8.0.3");
            System.out.println("Finrisk Redis " + version + " @ 127.0.0.1:" + port);
        }
    }

    private <T> T use(Function<Jedis, T> operation) {
        try (var client = new Jedis("127.0.0.1", port, 1800)) {
            if (!password.isBlank()) client.auth(password);
            return operation.apply(client);
        } catch (JedisException e) {
            throw new IllegalArgumentException("Redis 不可用，请检查 127.0.0.1:" + port + " 的服务、端口和密码");
        }
    }

    // token 随机登录令牌，user 账户。固定两小时有效，退出立即撤销。
    public void login(String token, String user) {
        if (memory) {
            put(token, user, 7200);
            return;
        }
        use(j -> j.setex(prefix + "session:" + token, 7200, user));
    }

    public String user(String token) {
        if (token == null || !token.matches("[a-f0-9-]{36}")) return null;
        if (memory) return read(token);
        return use(j -> j.get(prefix + "session:" + token));
    }

    public void logout(String token) {
        if (memory) {
            put(token, "", 0);
            return;
        }
        use(j -> j.del(prefix + "session:" + token));
    }

    // key 由后端按用户和原单号生成，revision 为不可复用的版本号。Lua 比较与写入不可分割。
    public Map<String, String> draft(String user, int id) {
        if (memory) {
            String value = read("draft:" + user + ":" + id);
            return value == null
                    ? Map.of()
                    : Map.of("revision", value.substring(0, 36), "fields", value.substring(36));
        }
        return use(j -> j.hgetAll(prefix + "draft:" + user + ":" + id));
    }

    private static final String UPDATE =
            """
            local current = redis.call('HGET',KEYS[1],'revision') or ''
            if current ~= ARGV[1] then return 0 end
            if ARGV[2] == '' then redis.call('DEL',KEYS[1])
            else
              redis.call('HSET',KEYS[1],'revision',ARGV[2],'fields',ARGV[3])
              redis.call('EXPIRE',KEYS[1],86400)
            end
            return 1
            """;

    public synchronized String update(String user, int id, String revision, String fields) {
        String next = fields == null ? "" : UUID.randomUUID().toString();
        if (memory) {
            if (!revision.equals(draft(user, id).getOrDefault("revision", "")))
                throw new IllegalArgumentException("草稿已被修改或过期，请先重新读取，避免覆盖");
            put("draft:" + user + ":" + id, next + fields, fields == null ? 0 : 86400);
            return next;
        }
        Object ok =
                use(j ->
                        j.eval(
                                UPDATE,
                                List.of(prefix + "draft:" + user + ":" + id),
                                List.of(revision, next, fields == null ? "" : fields)));
        if (!Long.valueOf(1).equals(ok))
            throw new IllegalArgumentException("草稿已被修改或过期，请先重新读取，避免覆盖");
        return next;
    }
}
