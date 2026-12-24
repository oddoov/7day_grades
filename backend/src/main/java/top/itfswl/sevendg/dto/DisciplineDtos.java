package top.itfswl.sevendg.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Data;
import top.itfswl.sevendg.enums.DisciplineLevel;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class DisciplineDtos {

    @Data
    public static class CreateRecordRequest {
        @NotNull
        private Long studentId;
        @NotNull
        private DisciplineLevel level;
        @NotBlank
        private String content;
        @NotNull
        @DecimalMin(value = "0.0")
        private BigDecimal deductScore;
        private LocalDateTime occurredAt;
    }

    @Data
    public static class UpdateRecordRequest {
        @NotNull
        private Long studentId;
        @NotNull
        private DisciplineLevel level;
        @NotBlank
        private String content;
        @NotNull
        @DecimalMin(value = "0.0")
        private BigDecimal deductScore;
        private LocalDateTime occurredAt;
    }

    @Data
    @Builder
    public static class RecordResponse {
        private Long id;
        private Long studentId;
        private String studentCode;
        private String studentName;
        private String classCode;
        private String className;
        private DisciplineLevel level;
        private String levelText;
        private String content;
        private BigDecimal deductScore;
        private Long recordedByUserId;
        private String recordedByName;
        private LocalDateTime occurredAt;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    public static class RankingItem {
        private Long studentId;
        private String studentCode;
        private String studentName;
        private String classCode;
        private String className;
        private BigDecimal totalDeductScore;
        private long recordCount;
        private LocalDateTime latestOccurredAt;
    }

    @Data
    @Builder
    public static class OverviewResponse {
        private List<RecordResponse> records;
        private List<RankingItem> rankings;
        private List<NotificationResponse> notifications;
    }

    @Data
    @Builder
    public static class NotificationResponse {
        private Long id;
        private Long recordId;
        private Long studentId;
        private String studentName;
        private String className;
        private String title;
        private String message;
        private LocalDateTime readAt;
        private String miniProgramStatus;
        private String miniProgramError;
        private LocalDateTime createdAt;
    }
}
