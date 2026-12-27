package cn.fin.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.*;
import java.util.Map;

/** 仅模拟最后一步网络传输。校验各平台实际生成的请求以及失败响应，不读取真实单据。 */
public final class ModelContractChecks extends ModelAuditService {
    private static final String TEST_KEY = "synthetic-only-for-checks";
    private final ObjectMapper mapper = new ObjectMapper();
    // expected 期望的地址，status 模拟 HTTP 状态，empty 模拟缺少内容的响应。
    private String expected;
    private int status = 200;
    private boolean empty;

    private ModelContractChecks() { super(new ObjectMapper()); }

    @Override
    Reply send(HttpRequest request) throws java.io.IOException {
        if (!request.uri().toString().equals(expected) || !"POST".equals(request.method())
                || !request.headers().firstValue("Authorization").orElse("").equals("Bearer " + TEST_KEY)
                || !request.headers().firstValue("Content-Type").orElse("").startsWith("application/json"))
            throw new AssertionError("请求地址、方法或认证头错误");
        var subscriber = HttpResponse.BodySubscribers.ofByteArray();
        request.bodyPublisher().orElseThrow().subscribe(new java.util.concurrent.Flow.Subscriber<java.nio.ByteBuffer>() {
            public void onSubscribe(java.util.concurrent.Flow.Subscription s) { subscriber.onSubscribe(s); }
            public void onNext(java.nio.ByteBuffer item) { subscriber.onNext(java.util.List.of(item)); }
            public void onError(Throwable t) { subscriber.onError(t); }
            public void onComplete() { subscriber.onComplete(); }
        });
        var body = mapper.readTree(subscriber.getBody().toCompletableFuture().join());
        if (body.toString().contains(TEST_KEY) || !body.path("model").asText().equals("sample-model")
                || !body.at("/messages/1/content").asText().contains("DEMO-120")
                || body.path("stream").asBoolean(true))
            throw new AssertionError("请求正文或密钥隔离错误");
        if (status != 200) return new Reply(status, TEST_KEY);
        return new Reply(200, empty ? "{}" :
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"模拟结果\"}}]}");
    }

    private void rejected(String provider, boolean consent, String reason) {
        try {
            probe(provider, consent);
            throw new AssertionError("应拒绝请求");
        } catch (IllegalArgumentException ex) {
            if (!ex.getMessage().contains(reason) || ex.getMessage().contains(TEST_KEY))
                throw new AssertionError("接口异常分类或脱敏失败");
        }
    }

    public static void run() {
        var check = new ModelContractChecks();
        var urls = Map.of("gpt","https://api.openai.com/v1/chat/completions",
                "deepseek","https://api.deepseek.com/chat/completions",
                "doubao","https://ark.cn-beijing.volces.com/api/v3/chat/completions");
        urls.forEach((id,url) -> {
            check.expected = url;
            check.configure(id,"sample-model",TEST_KEY,false);
            check.rejected(id,false,"确认云端");
            var result = check.probe(id,true);
            if (!id.equals(result.get("provider")) || result.toString().contains(TEST_KEY)
                    || check.options().toString().contains(TEST_KEY))
                throw new AssertionError("测试结果不匹配");
            System.out.println("PASS offline request and consent " + id);
        });
        check.expected = urls.get("gpt");
        for (int code : new int[]{400,401,402,403,404,422,429,503}) {
            check.status = code;
            check.rejected("gpt",true,"HTTP " + code);
        }
        check.status = 200;
        check.empty = true;
        check.rejected("gpt",true,"choices");
        check.configure("gpt","sample-model","",true);
        check.rejected("gpt",true,"API Key");
        System.out.println("PASS HTTP failures, redaction, invalid response and cleared key");
    }
}
