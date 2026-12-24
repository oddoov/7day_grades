package top.itfswl.sevendg.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class GradeDtos {

    @Data
    @Builder
    public static class ScoreItem {
        private Long examId;
        private String studentRecordCode;
        private String examName;
        private LocalDate examDate;
        private String gradeName;
        private String classCode;
        private String className;
        private String studentCode;
        private String studentName;
        private BigDecimal chinese;
        private BigDecimal math;
        private BigDecimal english;
        private BigDecimal physics;
        private BigDecimal chemistry;
        private BigDecimal biology;
        private BigDecimal history;
        private BigDecimal politics;
        private BigDecimal geography;
        private BigDecimal total;
        private Integer classRank;
        private Integer gradeRank;
    }

    @Data
    @Builder
    public static class StudentTrendResponse {
        private String studentCode;
        private String studentName;
        private List<ScoreItem> scores;
    }

    @Data
    public static class PublishGradeNotificationRequest {
        private Long examId;
        private String examName;
        private String classCode;
        private String subjectKey;
        private String recipientScope;
        private String note;
    }

    @Data
    @Builder
    public static class PublishGradeNotificationResponse {
        private String message;
        private String examName;
        private String classCode;
        private String subjectKey;
        private String subjectLabel;
        private String recipientScope;
        private int candidateScoreCount;
        private int notificationCount;
        private int skippedScoreCount;
        private boolean templateConfigured;
        private Long operationLogId;
        private List<GradeNotificationItem> notifications;
    }

    @Data
    @Builder
    public static class ExamPublicationItem {
        private Long examId;
        private String examName;
        private LocalDate examDate;
        private String gradeName;
        private boolean published;
        private LocalDateTime publishedAt;
        private Long publishedByUserId;
        private String publishedByName;
    }

    @Data
    @Builder
    public static class GradeNotificationItem {
        private Long id;
        private Long recipientUserId;
        private String recipientRole;
        private String examName;
        private String studentName;
        private String studentCode;
        private String className;
        private String subjectLabel;
        private String scoreText;
        private String rankText;
        private String title;
        private String message;
        private String miniProgramStatus;
        private String miniProgramError;
        private LocalDateTime createdAt;
    }
}
