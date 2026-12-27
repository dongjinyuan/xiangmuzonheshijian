package cn.fin.controller;

import cn.fin.model.Claim;
import cn.fin.repository.InvoiceStore;
import cn.fin.repository.InvoiceStore.Ticket;
import cn.fin.service.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api")
public class ClaimController {
    private final ClaimService service;
    private final InvoiceStore invoices;
    private final InvoiceReader reader;
    private final ModelAuditService models;
    // running 防止同一附件重复发起相同模型的并发请求。
    private final Set<String> running = ConcurrentHashMap.newKeySet();

    public ClaimController(
            ClaimService service,
            InvoiceStore invoices,
            InvoiceReader reader,
            ModelAuditService models) {
        this.service = service;
        this.invoices = invoices;
        this.reader = reader;
        this.models = models;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    Map<String, String> error(IllegalArgumentException ex) {
        return Map.of("error", ex.getMessage());
    }

    // id=0 表示新单，其他编号只能读写申请人自己的草稿。附件与密码不进入缓存。
    private String owner(String token, int id) {
        var person = service.actor(token, false);
        if (!person.staff() || id < 0) throw new IllegalArgumentException("仅申请人可访问草稿");
        if (id != 0) service.accessible(token, id);
        return person.id();
    }

    @GetMapping("/drafts/{id}")
    Map<String, String> draft(@RequestHeader("X-Session") String token, @PathVariable int id) {
        return service.cache.draft(owner(token, id), id);
    }

    @PutMapping("/drafts/{id}")
    Map<String, String> saveDraft(
            @RequestHeader("X-Session") String token,
            @PathVariable int id,
            @RequestBody Map<String, String> data)
            throws java.io.IOException {
        String user = owner(token, id);
        String revision = Objects.toString(data.get("revision"), "");
        data.keySet().retainAll(Set.of("vendor", "purpose", "category", "invoice", "amount"));
        if (data.values().stream().anyMatch(v -> v == null || v.length() > 200))
            throw new IllegalArgumentException("草稿字段超长");
        synchronized (service) {
            return Map.of(
                    "revision",
                    service.cache.update(
                            user,
                            id,
                            revision,
                            new com.fasterxml.jackson.databind.ObjectMapper()
                                    .writeValueAsString(data)));
        }
    }

    @DeleteMapping("/drafts/{id}")
    Map<String, String> clear(
            @RequestHeader("X-Session") String token,
            @PathVariable int id,
            @RequestParam String revision) {
        synchronized (service) {
            service.cache.update(owner(token, id), id, revision, null);
        }
        return Map.of();
    }

    // 前端登录只提交账号、密码，返回短期令牌。保留旧表单接口兼容原测试。
    record Login(String user, String password) {}

    @PostMapping(value = "/sessions", consumes = "application/json")
    Object login(@RequestBody Login input) {
        return service.call(
                "login",
                "",
                Map.of(
                        "user",
                        Objects.toString(input.user(), ""),
                        "password",
                        Objects.toString(input.password(), "")));
    }

    // 只返回模型名称和是否已配置。修改仅在当前后端进程生效。
    @GetMapping("/models")
    Object options(@RequestHeader("X-Session") String token) {
        if (!service.actor(token,false).admin()) throw new IllegalArgumentException("仅管理员可配置模型");
        return models.options();
    }

    @PutMapping("/models/{provider}")
    Object configure(@RequestHeader("X-Session") String token, @PathVariable String provider,
                     @RequestBody Map<String,String> data) {
        synchronized (service) {
            if (!service.actor(token,false).admin()) throw new IllegalArgumentException("仅管理员可配置模型");
            if (service.isDemo()) throw new IllegalArgumentException("演示环境只读，请在 MySQL 模式配置");
            models.configure(provider, data.get("model"), data.get("key"), "yes".equals(data.get("clear")));
            return models.options();
        }
    }

    // 只允许管理员发起固定样例验证。前端不能指定 URL、提示词或真实单号。
    record ProbeInput(boolean consent) {}

    @PostMapping("/models/{provider}/test")
    Object testModel(@RequestHeader("X-Session") String token,
                     @PathVariable String provider, @RequestBody ProbeInput input) {
        if (!service.actor(token, false).admin()) throw new IllegalArgumentException("仅管理员可测试模型");
        if (service.isDemo() && !"local".equals(provider))
            throw new IllegalArgumentException("演示模式不执行云端连接测试");
        String key = "probe:" + provider;
        if (!running.add(key)) throw new IllegalArgumentException("该平台正在测试，请稍候");
        try {
            return models.probe(provider, input.consent());
        } finally {
            running.remove(key);
        }
    }

    record ReviewInput(String fileId, String provider, boolean consent) {}

    @PostMapping(value = "/claims/{id}/reviews", consumes = "application/json")
    Object review(
            @RequestHeader("X-Session") String token,
            @PathVariable int id,
            @RequestBody ReviewInput input) {
        if (input.fileId() == null || input.provider() == null)
            throw new IllegalArgumentException("请选择票据和模型");
        return ask(token, id, input.fileId(), input.provider(), input.consent());
    }

    @PostMapping("/{op}")
    Object handle(
            @PathVariable String op,
            @RequestHeader(value = "X-Session", defaultValue = "") String token,
            @RequestParam Map<String, String> params,
            @RequestParam(value = "attachment", required = false) MultipartFile file) {
        boolean submit = Set.of("submit", "resubmit").contains(op);
        if (!submit) {
            return service.call(op, token, params);
        }
        var applicant = service.actor(token, false);
        if (!applicant.staff()) {
            throw new IllegalArgumentException("仅员工可提交");
        }
        var parsed = reader.parse(file);
        // 原件、评分、申请和操作记录共用一个事务。耗时的识别在事务前完成。
        synchronized (service) {
            // 识别可能耗时，提交前再次核对草稿版本；只清除已提交的版本。
            String revision = params.get("draftVersion");
            int draftId = op.equals("resubmit") ? Integer.parseInt(params.get("id")) : 0;
            if (revision != null
                    && !revision.equals(service.cache.draft(applicant.id(), draftId).get("revision")))
                throw new IllegalArgumentException("草稿已变化，请重新读取");
            var saved =
                    invoices.atomic(() -> {
                        var result = (Map<?, ?>) service.call(op, token, params);
                        invoices.save(
                                (int) result.get("savedId"),
                                parsed.name(),
                                parsed.mime(),
                                parsed.text(),
                                parsed.bytes());
                        return result;
                    });
            if (revision != null) {
                try {
                    service.cache.update(applicant.id(), draftId, revision, null);
                } catch (IllegalArgumentException ex) {
                    var response = new HashMap<Object, Object>(saved);
                    response.put("draftWarning", "单据已保存，草稿未清理，请勿重复提交");
                    return response;
                }
            }
            return saved;
        }
    }

    @PostMapping("/invoice/info")
    Object info(@RequestHeader("X-Session") String token, @RequestParam int id) {
        synchronized (service) {
            service.accessible(token, id);
            boolean reviewer = !service.actor(token, false).staff();
            var files = invoices.versions(id);
            var reports = new HashMap<String, Object>();
            if (reviewer) {
                for (Ticket f : files) {
                    reports.put(f.fileId(), invoices.history(f.fileId()));
                }
            }
            return Map.of(
                    "files",
                    files,
                    "reports",
                    reports,
                    "providers",
                    !reviewer ? Map.of() : service.isDemo()
                            ? Map.of("local", models.options().get("local")) : models.options());
        }
    }

    @GetMapping("/invoice/download")
    ResponseEntity<byte[]> download(
            @RequestHeader("X-Session") String token,
            @RequestParam int id,
            @RequestParam String fileId) {
        synchronized (service) {
            service.accessible(token, id);
            Ticket file =
                    invoices.versions(id).stream()
                            .filter(f -> f.fileId().equals(fileId))
                            .findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("未找到发票"));
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .header("X-Content-Type-Options", "nosniff")
                    .header(
                            "Content-Disposition",
                            ContentDisposition.attachment()
                                    .filename(file.name(), StandardCharsets.UTF_8)
                                    .build()
                                    .toString())
                    .contentType(MediaType.parseMediaType(file.mime()))
                    .body(invoices.download(file));
        }
    }

    @PostMapping("/invoice/review")
    Object ask(
            @RequestHeader("X-Session") String token,
            @RequestParam int id,
            @RequestParam String fileId,
            @RequestParam String provider,
            @RequestParam(defaultValue = "false") boolean consent) {
        String actor = service.actor(token, true).id();
        // 公开演示账号不得借用主机上的云端密钥，即使客户端自行传入同意标记。
        if (service.isDemo() && !"local".equals(provider)) {
            throw new IllegalArgumentException("演示模式仅允许本地模型");
        }
        Claim claim;
        Ticket ticket;
        synchronized (service) {
            claim = service.accessible(token, id);
            if (actor.equals(claim.owner())) throw new IllegalArgumentException("不能审核自己的单据");
            ticket = current(id, fileId);
        }
        String key = fileId + ":" + provider;
        if (!running.add(key)) {
            throw new IllegalArgumentException("相同审核正在进行");
        }
        try {
            var result = models.review(provider, actor, consent, claim, ticket);
            synchronized (service) {
                service.actor(token, true);
                current(id, fileId);
                invoices.add(fileId, result);
            }
            return result;
        } finally {
            running.remove(key);
        }
    }

    // 附件版本变动时拒绝把旧审核意见写入新单。
    private Ticket current(int id, String fileId) {
        var files = invoices.versions(id);
        if (files.isEmpty() || !files.get(0).fileId().equals(fileId)) {
            throw new IllegalArgumentException("缺少当前版本发票，请刷新后重试");
        }
        return files.get(0);
    }
}
