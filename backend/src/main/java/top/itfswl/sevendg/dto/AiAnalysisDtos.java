package top.itfswl.sevendg.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class AiAnalysisDtos {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnalysisRequest {
        private String scope;
        private String examName;
        private String classCode;
        private String studentCode;
        private String studentName;
        private String questionSubject;
        private boolean includeQuestionScores = true;
        private Map<String, String> answerSheetNotes;
        private String teacherFocus;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VisionAnalysisRequest {
        private String subject;
        private String studentCode;
        private String studentName;
        private List<String> imageUrls;
        private String note;
    }

    @Data
    @Builder
    public static class AnalysisResponse {
        private boolean configured;
        private String message;
        private String providerName;
        private String modelName;
        private String scope;
        private String examName;
        private String classCode;
        private String className;
        private String studentCode;
        private String studentName;
        private String markdown;
        private Evidence evidence;
        private AiUsage usage;
    }

    @Data
    @Builder
    public static class VisionAnalysisResponse {
        private boolean configured;
        private String message;
        private String subject;
        private String aiVisionSummary;
        private String aiVisionStatus;
    }

    @Data
    @Builder
    public static class AnalysisOptions {
        private List<ClassOption> classes;
        private List<String> examNames;
        private List<StudentOption> students;
        private List<String> subjects;
    }

    @Data
    @Builder
    public static class ClassOption {
        private Long id;
        private String gradeName;
        private String classCode;
        private String className;
    }

    @Data
    @Builder
    public static class StudentOption {
        private String studentCode;
        private String studentName;
        private String classCode;
        private String className;
    }

    @Data
    @Builder
    public static class Evidence {
        private String scope;
        private String examName;
        private String classCode;
        private String className;
        private Integer studentCount;
        private BigDecimal classTotalAverage;
        private BigDecimal schoolTotalAverage;
        private List<SubjectStat> subjectStats;
        private List<SubjectEvaluation> subjectEvaluations;
        private List<String> classWeakSubjects;
        private List<ScoreEvidence> scoreRows;
        private ScoreEvidence selectedStudent;
        private List<String> selectedStudentWeakSubjects;
        private QuestionScoreEvidence questionScores;
        private List<AnswerSheetEvidence> answerSheets;
        private Map<String, String> answerSheetNotes;
        private String teacherFocus;
        private List<String> dataWarnings;
    }

    @Data
    @Builder
    public static class SubjectStat {
        private String key;
        private String label;
        private BigDecimal average;
        private BigDecimal schoolAverage;
        private BigDecimal min;
        private BigDecimal max;
        private Integer validCount;
    }

    @Data
    @Builder
    public static class SubjectEvaluation {
        private String key;
        private String label;
        private String tone;
        private String level;
        private String metricLabel;
        private String metricValue;
        private String compareText;
        private String rankText;
        private String evaluation;
        private String action;
        private boolean focus;
    }

    @Data
    @Builder
    public static class ScoreEvidence {
        private String studentCode;
        private String studentName;
        private String className;
        private BigDecimal total;
        private Integer classRank;
        private Integer schoolRank;
        private Map<String, BigDecimal> subjectScores;
        private Map<String, Integer> subjectClassRanks;
        private Map<String, Integer> subjectSchoolRanks;
    }

    @Data
    @Builder
    public static class QuestionScoreEvidence {
        private String message;
        private String examRuCode;
        private String examGuid;
        private String ruleGuid;
        private String subject;
        private Integer rowCount;
        private Integer total;
        private List<QuestionStudentEvidence> rows;
        private List<QuestionWeakness> weakQuestions;
        private SettingDtos.SmallQuestionRateAnalysis rateAnalysis;
    }

    @Data
    @Builder
    public static class QuestionStudentEvidence {
        private String studentCode;
        private String studentName;
        private String className;
        private String fullScore;
        private String objectiveScore;
        private String subjectiveScore;
        private List<QuestionDetail> questions;
        private List<String> paperImages;
    }

    @Data
    @Builder
    public static class AnswerSheetEvidence {
        private String subject;
        private String studentCode;
        private String studentName;
        private List<String> imageUrls;
        private String note;
        private String aiVisionSummary;
        private String aiVisionStatus;
    }

    @Data
    @Builder
    public static class QuestionDetail {
        private Integer no;
        private String type;
        private String score;
        private String fullScore;
        private String answer;
    }

    @Data
    @Builder
    public static class QuestionWeakness {
        private Integer no;
        private String type;
        private BigDecimal averageScore;
        private BigDecimal fullScore;
        private BigDecimal averageRate;
        private Integer validCount;
    }

    @Data
    @Builder
    public static class AiUsage {
        private Integer promptTokens;
        private Integer completionTokens;
        private Integer totalTokens;
    }
}
