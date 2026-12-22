package cn.fin.repository;

import cn.fin.model.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/** jdbc 数据访问模板，tx 事务模板。r 为当前数据行，i 为行号。 */
public record MysqlStore(JdbcTemplate jdbc, TransactionTemplate tx) implements Store {
    @Override
    public List<Claim> claims() {
        return jdbc.query(
                "SELECT * FROM claims ORDER BY id DESC",
                (r, i) ->
                        new Claim(
                                r.getInt("id"),
                                r.getString("owner_id"),
                                r.getString("vendor"),
                                r.getString("category"),
                                r.getString("invoice"),
                                r.getBigDecimal("amount"),
                                r.getString("purpose"),
                                r.getString("created"),
                                r.getInt("score"),
                                r.getString("evidence"),
                                r.getString("state")));
    }

    @Override
    public List<Event> events() {
        return jdbc.query(
                "SELECT * FROM events ORDER BY seq DESC",
                (r, i) ->
                        new Event(
                                r.getInt("claim_id"),
                                r.getString("actor"),
                                r.getString("action_name"),
                                r.getString("opinion"),
                                r.getString("occurred")));
    }

    // c 报销单，e 审计日志，expected 变更前状态，status 事务状态。两次写入同时成功或回滚。
    @Override
    public void save(Claim c, Event e, String expected) {
        tx.executeWithoutResult(status -> {
            if (expected == null) {
                jdbc.update(
                        "INSERT INTO"
                            + " claims(id,owner_id,vendor,category,invoice,amount,purpose,created,score,evidence,state)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        c.id(),
                        c.owner(),
                        c.vendor(),
                        c.category(),
                        c.invoice(),
                        c.amount(),
                        c.purpose(),
                        c.created(),
                        c.score(),
                        c.evidence(),
                        c.state());
            } else if (jdbc.update(
                            "UPDATE claims SET"
                                + " vendor=?,category=?,invoice=?,amount=?,purpose=?,score=?,evidence=?,state=?"
                                + " WHERE id=? AND state=? AND owner_id=?",
                            c.vendor(),
                            c.category(),
                            c.invoice(),
                            c.amount(),
                            c.purpose(),
                            c.score(),
                            c.evidence(),
                            c.state(),
                            c.id(),
                            expected,
                            c.owner())
                    != 1) {
                throw new IllegalArgumentException("单据已处理");
            }
            jdbc.update(
                    "INSERT INTO events(claim_id,actor,action_name,opinion,occurred)"
                            + " VALUES(?,?,?,?,?)",
                    e.id(),
                    e.actor(),
                    e.action(),
                    e.opinion(),
                    e.time());
        });
    }
}
