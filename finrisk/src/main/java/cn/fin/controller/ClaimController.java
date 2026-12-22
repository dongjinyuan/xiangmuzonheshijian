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
        if (!service.actor(token, false).equals("staff")) {
            throw new IllegalArgumentException("仅员工可提交");
        }
        var parsed = reader.parse(file);
        // 原件、评分、申请和操作记录共用一个事务。耗时的识别在事务前完成。
        synchronized (service) {
            return invoices.atomic(() -> {
                var result = (Map<?, ?>) service.call(op, token, params);
                invoices.save(
                        (int) result.get("savedId"),
                        parsed.name(),
                        parsed.mime(),
                        parsed.text(),
                        parsed.bytes());
                return result;
            });
        }
    }

    @PostMapping("/invoice/info")
    Object info(@RequestHeader("X-Session") String token, @RequestParam int id) {
        synchronized (service) {
            service.accessible(token, id);
            boolean reviewer = !service.actor(token, false).equals("staff");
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
                    reviewer ? models.options() : Map.of());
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
        String actor = service.actor(token, true);
        Claim claim;
        Ticket ticket;
        synchronized (service) {
            claim = service.accessible(token, id);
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
