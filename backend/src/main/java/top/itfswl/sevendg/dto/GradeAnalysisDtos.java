package top.itfswl.sevendg.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public class GradeAnalysisDtos {
    public record ExamOption(Long id, String examName, LocalDate examDate, String gradeName) {}
    public record Metric(int count, BigDecimal average, BigDecimal highest, BigDecimal lowest) {}
    public record ClassSummary(String classCode, String className, int studentCount, Map<String, Metric> subjects) {}
    public record Comparison(ExamOption exam, List<ClassSummary> classes, Map<String, Metric> overall) {}
    public record SubjectChange(String key, String label, BigDecimal first, BigDecimal latest,
                                BigDecimal change, BigDecimal previousChange, int validCount) {}
    public record Progress(String studentCode, String studentName, List<GradeDtos.ScoreItem> scores,
                           List<SubjectChange> subjects, Integer classRankChange, Integer gradeRankChange,
                           boolean comparableTotals, List<String> observations) {}
}
