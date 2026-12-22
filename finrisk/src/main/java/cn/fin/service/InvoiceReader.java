package cn.fin.service;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** 由本地解析器实际解码原件，不信任前端声明的 MIME。文件不写入公开目录。 */
@Service
public class InvoiceReader {
    public record Parsed(String name, String mime, String text, byte[] bytes) {}

    private final ObjectMapper json;
    private final Semaphore slots = new Semaphore(2);

    public InvoiceReader(ObjectMapper json) {
        this.json = json;
    }

    public Parsed parse(MultipartFile upload) {
        ClaimService.check(upload != null && !upload.isEmpty(), "请上传发票图片或 PDF");
        ClaimService.check(upload.getSize() <= 8 * 1024 * 1024, "单个附件不能超过 8 MB");
        String name = Objects.toString(upload.getOriginalFilename(), "");
        ClaimService.check(
                name.length() <= 150
                        && !name.contains("/")
                        && !name.contains("\\")
                        && name.chars().noneMatch(Character::isISOControl),
                "请使用简短、有效的文件名");
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        Map<String, String> allowed =
                Map.of(
                        "png",
                        "image/png",
                        "jpg",
                        "image/jpeg",
                        "jpeg",
                        "image/jpeg",
                        "pdf",
                        "application/pdf");
        ClaimService.check(allowed.containsKey(ext), "仅支持 JPG、PNG 或 PDF");
        ClaimService.check(slots.tryAcquire(), "识别服务繁忙，请稍后重试");
        Process worker = null;
        try (var script = getClass().getResourceAsStream("/invoice_reader.py")) {
            byte[] bytes = upload.getBytes();
            String python =
                    System.getenv()
                            .getOrDefault(
                                    "INVOICE_PYTHON",
                                    Files.exists(Path.of("C:/ProgramData/Miniconda3/python.exe"))
                                            ? "C:/ProgramData/Miniconda3/python.exe"
                                            : "python");
            var builder =
                    new ProcessBuilder(
                            python,
                            "-I",
                            "-X",
                            "utf8",
                            "-c",
                            "import base64;exec(base64.b64decode('"
                                    + Base64.getEncoder().encodeToString(script.readAllBytes())
                                    + "'))");
            builder.environment()
                    .keySet()
                    .removeIf(k -> k.endsWith("_KEY") || k.endsWith("_PASSWORD"));
            worker = builder.redirectError(ProcessBuilder.Redirect.DISCARD).start();
            Process active = worker;
            var output =
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            return active.getInputStream().readNBytes(100000);
                        } catch (java.io.IOException e) {
                            return new byte[0];
                        }
                    });
            try (var input = worker.getOutputStream()) {
                input.write(bytes);
            }
            ClaimService.check(worker.waitFor(60, TimeUnit.SECONDS), "识别超时，请减少页数或压缩图片");
            ClaimService.check(worker.exitValue() == 0, "本地解析器未能启动或异常退出，状态 " + worker.exitValue());
            var result = json.readTree(output.get(3, TimeUnit.SECONDS));
            ClaimService.check(
                    result != null
                            && result.has("mime")
                            && allowed.get(ext).equals(result.path("mime").asText()),
                    "无法解析文件，请核对扩展名、内容、图片像素及 PDF 页数");
            return new Parsed(name, allowed.get(ext), result.path("text").asText(), bytes);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("本地文件解析失败，请检查 INVOICE_PYTHON 和依赖");
        } finally {
            if (worker != null && worker.isAlive()) worker.destroyForcibly();
            slots.release();
        }
    }
}
