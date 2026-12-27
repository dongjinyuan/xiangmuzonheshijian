package cn.fin.demo;

import cn.fin.model.*;
import cn.fin.repository.Store;
import cn.fin.risk.Risk;
import cn.fin.service.ClaimService;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class DemoData {
    // claims 报销列表，events 日志列表，c 新单据，e 新日志，a 旧单据，expected 变更前状态。
    static class Memory implements Store {
        public final List<Claim> claims = new ArrayList<>();
        public final List<Event> events = new ArrayList<>();

        @Override
        public List<Claim> claims() {
            return claims;
        }

        @Override
        public List<Event> events() {
            return events;
        }

        @Override
        public void save(Claim c, Event e, String expected) {
            claims.removeIf(a -> a.id() == c.id());
            claims.add(0, c);
            events.add(0, e);
        }
    }

    public static ClaimService seed() {
        // memory 内存仓库，service 演示业务服务。
        var memory = new Memory();
        var accounts = cn.fin.service.AccountService.demo();
        var service = new ClaimService(memory, true, accounts);
        // categories 分类，vendors 商户，notes 事由，counts 每天单据数。
        String[] categories = {"差旅交通", "办公采购", "技术服务", "业务招待"};
        String[] vendors = {"江扬商旅", "文汇办公用品", "云帆信息技术", "运河会议中心"};
        String[] notes = {"客户现场出差交通费", "季度办公耗材", "系统维护服务", "客户交流工作餐"};
        int[] counts = {3, 5, 4, 7, 5, 8, 6};
        // n 累计单据序号，day 天数下标，j 当天序号，k 分类下标，t 提交时间。
        int n = 0;
        for (int day = 0; day < 7; day++) {
            for (int j = 0; j < counts[day]; j++) {
                int k = n % 4;
                var t = LocalDate.now().minusDays(6 - day).atStartOfDay().plusMinutes(5 * j);
                // amount 模拟金额（元），reject 高风险样本是否驳回。末张刻意重复票号。
                int amount =
                        n % 7 == 0
                                ? Risk.LIMIT.get(categories[k]) + 500
                                : n % 5 == 0 ? Risk.LIMIT.get(categories[k]) : 320 + 27 * n;
                service.submit(
                        accounts.idOf(List.of("staff", "chen", "wu").get(n % 3)),
                        vendors[k],
                        categories[k],
                        "FP" + (202600 + n - (n == 37 ? 1 : 0)),
                        BigDecimal.valueOf(amount),
                        notes[k],
                        t);
                if (n < 27) {
                    boolean reject = memory.claims().get(0).score() >= 70;
                    service.review(accounts.idOf("audit"),
                            1001 + n,
                            reject ? "已驳回" : "已通过",
                            reject ? "请补充超标说明" : "已核对原始凭证",
                            t.plusMinutes(1));
                }
                n++;
            }
        }
        return service;
    }
}
