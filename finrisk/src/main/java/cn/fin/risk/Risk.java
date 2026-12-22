package cn.fin.risk;

import java.util.*;

public final class Risk {
    // LIMIT 各费用类别单笔限额（元）。
    public static final Map<String, Integer> LIMIT =
            Map.of("差旅交通", 3000, "办公采购", 5000, "业务招待", 1500, "技术服务", 10000);

    // score 综合风险分，evidence 给复核员的评分说明。
    public record Result(int score, String evidence) {}

    // kNN 异常检测。以同类报销限额为尺度，在一维样本上取第五近邻距离。
    // category 类别，amount 金额，duplicate 重票标志，history 同类已通过金额的归一化样本。
    public static Result assess(
            String category, double amount, boolean duplicate, List<Double> history) {
        // limit 当前限额，fallback 样本不足是否回退，samples 实际参考样本。
        int limit = LIMIT.get(category);
        boolean fallback = history.size() < 15;
        var samples =
                fallback
                        ? List.of(
                                .05, .09, .12, .16, .19, .22, .24, .29, .34, .39, .44, .48, .55,
                                .63, .78)
                        : history;
        // ratio 金额占限额比例，v 样本比例，distance 第五近邻距离，anomaly 异常分。
        double ratio = amount / limit;
        double distance =
                samples.stream()
                        .mapToDouble(v -> Math.abs(v - ratio))
                        .sorted()
                        .skip(4)
                        .findFirst()
                        .orElseThrow();
        int anomaly = (int) Math.round(Math.min(55, distance * 65));
        int score = Math.min(100, anomaly + (duplicate ? 80 : 0) + (ratio > 1 ? 35 : 0));
        String evidence =
                (duplicate ? "发票号重复 +80｜" : "")
                        + (ratio > 1 ? "超过限额 +35｜" : "")
                        + "近邻异常 +"
                        + anomaly
                        + "｜"
                        + (fallback ? "模拟基线" : "历史通过")
                        + " "
                        + samples.size()
                        + " 笔";
        return new Result(score, evidence);
    }
}
