package top.itfswl.sevendg.util;

import top.itfswl.sevendg.dto.GradeDtos;
import top.itfswl.sevendg.dto.GradeAnalysisDtos.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

public final class GradeAnalysis {
    public static final List<String> KEYS = List.of("total", "chinese", "math", "english", "physics", "chemistry", "biology", "history", "politics", "geography");
    public static final List<String> LABELS = List.of("总分", "语文", "数学", "英语", "物理", "化学", "生物", "历史", "政治", "地理");
    private GradeAnalysis() {}

    public static BigDecimal score(GradeDtos.ScoreItem row, String key) {
        return switch (key) {
            case "total" -> row.getTotal();
            case "chinese" -> row.getChinese();
            case "math" -> row.getMath();
            case "english" -> row.getEnglish();
            case "physics" -> row.getPhysics();
            case "chemistry" -> row.getChemistry();
            case "biology" -> row.getBiology();
            case "history" -> row.getHistory();
            case "politics" -> row.getPolitics();
            case "geography" -> row.getGeography();
            default -> throw new IllegalArgumentException("未知科目");
        };
    }

    public static Map<String, Metric> metrics(List<GradeDtos.ScoreItem> rows) {
        Map<String, Metric> result = new LinkedHashMap<>();
        for (String key : KEYS) {
            var values = rows.stream().map(row -> score(row, key)).filter(Objects::nonNull).sorted().toList();
            BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            result.put(key, values.isEmpty() ? new Metric(0, null, null, null) : new Metric(values.size(),
                    sum.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP),
                    values.get(values.size() - 1), values.get(0)));
        }
        return result;
    }

    public static Progress progress(GradeDtos.StudentTrendResponse trend, int count) {
        if (count < 2 || count > 20) throw new IllegalArgumentException("请选择最近 2 至 20 次考试");
        var sorted = trend.getScores().stream().sorted(Comparator
                .comparing(GradeDtos.ScoreItem::getExamDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(GradeDtos.ScoreItem::getExamName)).toList();
        var rows = sorted.subList(Math.max(0, sorted.size() - count), sorted.size());
        List<SubjectChange> changes = new ArrayList<>();
        boolean comparableTotals = rows.stream().map(row -> KEYS.stream().skip(1)
                .filter(key -> score(row, key) != null).toList()).distinct().count() <= 1;
        for (int i = 0; i < KEYS.size(); i++) {
            String key = KEYS.get(i);
            BigDecimal first = rows.isEmpty() ? null : score(rows.get(0), key);
            BigDecimal last = rows.isEmpty() ? null : score(rows.get(rows.size() - 1), key);
            BigDecimal previous = rows.size() < 2 ? null : score(rows.get(rows.size() - 2), key);
            boolean comparable = !key.equals("total") || comparableTotals;
            changes.add(new SubjectChange(key, LABELS.get(i), first, last,
                    rows.size() > 1 && comparable ? difference(last, first) : null,
                    comparable ? difference(last, previous) : null,
                    (int) rows.stream().filter(row -> score(row, key) != null).count()));
        }
        Integer classChange = null, gradeChange = null;
        List<String> observations = new ArrayList<>();
        if (rows.size() < 2) {
            observations.add("至少需要两次考试成绩，才能分析进退步。");
        } else {
            var first = rows.get(0);
            var last = rows.get(rows.size() - 1);
            boolean sameClass = rows.stream().map(GradeDtos.ScoreItem::getClassName).distinct().count() == 1;
            boolean sameGrade = rows.stream().map(GradeDtos.ScoreItem::getGradeName).distinct().count() == 1;
            if (sameClass) classChange = rankChange(first.getClassRank(), last.getClassRank());
            if (sameGrade) gradeChange = rankChange(first.getGradeRank(), last.getGradeRank());
            if (gradeChange != null) observations.add("近 " + rows.size() + " 次考试，年级位次" + rankText(gradeChange) + "。");
            if (classChange != null) observations.add("班级位次" + rankText(classChange) + "。");
            if (!sameClass || !sameGrade) observations.add("所选考试跨班级或年级，对应位次不直接比较。");
            if (!comparableTotals) observations.add("所选考试计入总分的科目不同，不计算总分增减。");
            var comparable = changes.stream().filter(s -> !s.key().equals("total") && s.change() != null).toList();
            comparable.stream().max(Comparator.comparing(SubjectChange::change)).filter(s -> s.change().signum() > 0)
                    .ifPresent(s -> observations.add("分数增加最多：" + s.label() + "，较首场增加 " + s.change().stripTrailingZeros().toPlainString() + " 分。"));
            comparable.stream().min(Comparator.comparing(SubjectChange::change)).filter(s -> s.change().signum() < 0)
                    .ifPresent(s -> observations.add("建议复盘：" + s.label() + "，较首场减少 " + s.change().abs().stripTrailingZeros().toPlainString() + " 分。"));
            if (classChange == null && gradeChange == null) observations.add("缺少可比较位次，暂不能判断排名进退步。");
        }
        observations.add("各次试卷难度、满分与参考人数可能不同；分差仅描述成绩变化，位次变化也需结合参考范围判断。");
        return new Progress(trend.getStudentCode(), trend.getStudentName(), rows, changes, classChange, gradeChange, comparableTotals, observations);
    }

    private static BigDecimal difference(BigDecimal a, BigDecimal b) { return a == null || b == null ? null : a.subtract(b); }
    private static Integer rankChange(Integer first, Integer last) { return first == null || last == null || first < 1 || last < 1 ? null : first - last; }
    private static String rankText(int value) { return value > 0 ? "上升 " + value + " 名" : value < 0 ? "下降 " + -value + " 名" : "保持不变"; }
}
