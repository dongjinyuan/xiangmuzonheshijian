package cn.fin.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.function.Supplier;

/** MySQL 使用原数据库。Spring Demo 使用相同的附件与审核接口，重启即清空。 */
@Repository
public class InvoiceStore {
    // fileId 附件号，claimId 单号，revision 重提版本，mime 内容类型，size 原件字节数，text 本地提取文字。
    public record Ticket(
            String fileId,
            int claimId,
            int revision,
            String name,
            String mime,
            int size,
            String text) {}

    // actor 审核人，provider 模型平台，model 实际模型名，report 审核建议，time 调用时间。
    public record Advice(String actor, String provider, String model, String report, String time) {}

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final List<Ticket> files = new ArrayList<>();
    private final Map<String, byte[]> contents = new HashMap<>();
    private final Map<String, List<Advice>> reports = new HashMap<>();

    public InvoiceStore(Optional<JdbcTemplate> jdbc, Optional<TransactionTemplate> transaction) {
        db = jdbc.orElse(null);
        tx = transaction.orElse(null);
    }

    public <T> T atomic(Supplier<T> action) {
        return tx == null ? action.get() : tx.execute(status -> action.get());
    }

    // 只读指定报销单，按最新版本优先。旧单据没有附件也能正常读取。
    public List<Ticket> versions(int id) {
        if (db == null) return files.stream().filter(f -> f.claimId() == id).toList();
        return db.query(
                "SELECT file_id,claim_id,revision,filename,mime,bytes_count,extracted FROM"
                    + " invoice_file WHERE claim_id=? ORDER BY revision DESC",
                (r, i) ->
                        new Ticket(
                                r.getString(1),
                                id,
                                r.getInt(3),
                                r.getString(4),
                                r.getString(5),
                                r.getInt(6),
                                r.getString(7)),
                id);
    }

    public void save(int id, String name, String mime, String text, byte[] bytes) {
        String key = UUID.randomUUID().toString();
        int version = versions(id).stream().mapToInt(Ticket::revision).max().orElse(0) + 1;
        if (db == null) {
            files.add(0, new Ticket(key, id, version, name, mime, bytes.length, text));
            contents.put(key, bytes);
            return;
        }
        db.update(
                "INSERT INTO"
                    + " invoice_file(file_id,claim_id,revision,filename,mime,bytes_count,extracted,uploaded)"
                    + " VALUES(?,?,?,?,?,?,?,NOW())",
                key,
                id,
                version,
                name,
                mime,
                bytes.length,
                text);
        int chunk = 256 * 1024;
        for (int start = 0; start < bytes.length; start += chunk) {
            db.update(
                    "INSERT INTO invoice_part(file_id,part_no,payload) VALUES(?,?,?)",
                    key,
                    start / chunk,
                    Arrays.copyOfRange(bytes, start, Math.min(start + chunk, bytes.length)));
        }
    }

    public byte[] download(Ticket file) {
        if (db == null) return contents.get(file.fileId());
        var output = new ByteArrayOutputStream(file.size());
        db.query(
                "SELECT payload FROM invoice_part WHERE file_id=? ORDER BY part_no",
                (org.springframework.jdbc.core.RowCallbackHandler)
                        row -> output.writeBytes(row.getBytes(1)),
                file.fileId());
        if (output.size() != file.size()) throw new IllegalArgumentException("附件不完整");
        return output.toByteArray();
    }

    public void add(String key, Advice a) {
        if (db == null) reports.computeIfAbsent(key, k -> new ArrayList<>()).add(0, a);
        else
            db.update(
                    "INSERT INTO model_review(file_id,actor,provider,model_name,report,reviewed)"
                        + " VALUES(?,?,?,?,?,NOW())",
                    key,
                    a.actor(),
                    a.provider(),
                    a.model(),
                    a.report());
    }

    public List<Advice> history(String key) {
        if (db == null) return List.copyOf(reports.getOrDefault(key, List.of()));
        return db.query(
                "SELECT actor,provider,model_name,report,reviewed FROM model_review WHERE file_id=?"
                    + " ORDER BY seq DESC",
                (r, i) ->
                        new Advice(
                                r.getString(1),
                                r.getString(2),
                                r.getString(3),
                                r.getString(4),
                                r.getString(5)),
                key);
    }
}
