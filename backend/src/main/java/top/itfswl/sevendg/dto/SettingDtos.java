package top.itfswl.sevendg.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import top.itfswl.sevendg.enums.AiReviewTaskMode;
import top.itfswl.sevendg.enums.AiReviewTaskStatus;
import top.itfswl.sevendg.enums.SmtpProviderType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonAlias;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.List;

public class SettingDtos {

    @Data
    @Builder
    public static class SmtpProviderConfigResponse {
        private Long id;
        private SmtpProviderType providerType;
        private String providerName;
        private String host;
        private Integer port;
        private String username;
        private String password;
        private String senderName;
        private String senderEmail;
        private boolean enabled;
    }

    @Data
    public static class UpdateSmtpProviderRequest {
        private Long id;
        private String providerName;
        private String host;
        private Integer port;
        private String username;
        private String password;
        private String senderName;
        private String senderEmail;
        private boolean enabled;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SevenDaySyncRequest {
        private String classCode;
        private Integer recentExamCount;
        private Boolean includeUnpublished;
        private Boolean includeQuestionScores;
        private List<String> questionScoreSubjects;
    }

    @Data
    @Builder
    public static class SevenDayStatusResponse {
        private boolean configured;
        private String baseUrl;
        private String userCodeMasked;
        private String schoolCode;
        private String grade;
        private List<String> questionScoreOrgCodes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SevenDaySyncResponse {
        private boolean configured;
        private String message;
        private String classCode;
        private Integer requestedExamCount;
        private Integer syncedExamCount;
        private Integer upsertedScoreCount;
        private List<String> examNames;
        private Boolean includeUnpublished;
        private Boolean includeQuestionScores;
        private List<String> questionScoreSubjects;
        private Integer discoveredExamCount;
        private String rawLog;
    }

    @Data
    @Builder
    public static class SevenDaySyncTaskResponse {
        private Long id;
        private String status;
        private String message;
        private LocalDateTime updatedAt;
        private SevenDaySyncResponse result;
    }

    @Data
    @Builder
    public static class OperationLogResponse {
        private Long id;
        private Long operatorUserId;
        private String operatorUsername;
        private String operatorDisplayName;
        private String feature;
        private String action;
        private String status;
        private String requestSummary;
        private String resultSummary;
        private String errorMessage;
        private Long durationMs;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    public static class OperationLogDetailResponse {
        private Long id;
        private Long operatorUserId;
        private String operatorUsername;
        private String operatorDisplayName;
        private String feature;
        private String action;
        private String status;
        private String requestSummary;
        private String resultSummary;
        private String rawLog;
        private String errorMessage;
        private Long durationMs;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SevenDayQuestionScoreRequest {
        private String examName;
        private String studentName;
        private String studentNameOrCode;
        private String examRuCode;
        private String examGuid;
        private String ruleGuid;
        @JsonAlias("ClassType")
        private Integer classType;
        private String classCode;
        @JsonAlias("OrgCodes")
        private List<String> orgCodes;
        @JsonAlias("Km")
        private String km;
        private String startTime;
        private String endTime;
        @JsonAlias("ElectiveKM")
        private String electiveKM;
        private Integer pageIndex;
        private Integer pageSize;
        @JsonAlias("OrderBy")
        private String orderBy;
        private String guid;
    }

    @Data
    @Builder
    public static class SevenDayQuestionScoreResponse {
        private boolean configured;
        private String message;
        private String examName;
        private String studentName;
        private String examRuCode;
        private String examGuid;
        private String ruleGuid;
        private String classCode;
        private List<String> orgCodes;
        private String km;
        private Integer pageIndex;
        private Integer pageSize;
        private Integer rowCount;
        private Integer total;
        private List<Map<String, Object>> rows;
        private SmallQuestionRateAnalysis rateAnalysis;
        private JsonNode raw;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SevenDayPaperQueryRequest {
        private String examName;
        private String studentName;
        private String studentNameOrCode;
        private String studentCode;
        private String examRuCode;
        private String examGuid;
        private String ruleGuid;
        private String classCode;
        private List<String> orgCodes;
        private String km;
        private String startTime;
        private String endTime;
    }

    @Data
    @Builder
    public static class SevenDayPaperQueryResponse {
        private boolean configured;
        private String message;
        private String examName;
        private String studentName;
        private String studentCode;
        private String resolvedStudentCode;
        private String classCode;
        private String km;
        private String examRuCode;
        private String examGuid;
        private String ruleGuid;
        private List<String> imageUrls;
    }

    @Data
    @Builder
    public static class SmallQuestionRateAnalysis {
        private String message;
        private String subject;
        private String schoolColumnTitle;
        private String classColumnTitle;
        private String targetColumnTitle;
        private boolean classMatched;
        private Integer questionCount;
        private List<String> availableColumns;
        private List<SmallQuestionRateItem> questions;
        private List<SmallQuestionRateItem> weakQuestions;
    }

    @Data
    @Builder
    public static class SmallQuestionRateItem {
        private String th;
        private Integer no;
        private String itemType;
        private BigDecimal fullScore;
        private BigDecimal difficulty;
        private BigDecimal discriminative;
        private BigDecimal schoolAvg;
        private BigDecimal schoolRate;
        private BigDecimal classAvg;
        private BigDecimal classRate;
        private BigDecimal targetAvg;
        private BigDecimal targetRate;
        private BigDecimal rateGap;
        private String okAndRate;
        private String errorAndRate;
        private String level;
        private String tone;
        private String analysis;
    }

    @Data
    @Builder
    public static class ReviewAccountResponse {
        private Long id;
        private Long ownerUserId;
        private String ownerDisplayName;
        private String providerCode;
        private String accountName;
        private String loginName;
        private String baseUrl;
        private String tenantCode;
        private String tenantName;
        private boolean enabled;
        private boolean hasPassword;
        private boolean hasCookie;
        private String cookiePreview;
        private String notes;
    }

    @Data
    public static class SaveReviewAccountRequest {
        private Long id;
        private Long ownerUserId;
        private String providerCode;
        private String accountName;
        private String loginName;
        private String password;
        private String baseUrl;
        private String tenantCode;
        private String tenantName;
        private String cookieText;
        private boolean enabled;
        private String notes;
    }

    @Data
    @Builder
    public static class AiReviewConfigResponse {
        private Long id;
        private String providerCode;
        private String providerName;
        private String apiBaseUrl;
        private String modelName;
        private boolean enabled;
        private boolean hasApiKey;
    }

    @Data
    @Builder
    public static class AiProviderConfigsResponse {
        private AiReviewConfigResponse text;
        private AiReviewConfigResponse vision;
    }

    @Data
    public static class UpdateAiReviewConfigRequest {
        private String providerCode;
        private String providerName;
        private String apiBaseUrl;
        private String apiKey;
        private String modelName;
        private boolean enabled;
    }

    @Data
    @Builder
    public static class AiReviewTaskResponse {
        private Long id;
        private AiReviewTaskMode mode;
        private Long reviewAccountId;
        private String reviewAccountName;
        private String examGuid;
        private String examName;
        private String subjectName;
        private String taskCode;
        private String teacherGuid;
        private String reviewUrl;
        private String yjType;
        private Integer reviewMode;
        private String direction;
        private Integer currentViewIndex;
        private Integer maxScripts;
        private AiReviewTaskStatus status;
        private Integer totalScripts;
        private Integer processedScripts;
        private Integer failedScripts;
        private java.math.BigDecimal totalScore;
        private String lastMessage;
    }

    @Data
    public static class CreateAiReviewTaskRequest {
        private Long reviewAccountId;
        private String reviewUrl;
        private String examGuid;
        private String examName;
        private String subjectName;
        private String taskCode;
        private String teacherGuid;
        private String yjType;
        private Integer reviewMode;
        private String direction;
        private Integer viewIndex;
        private String rubricText;
        private Integer totalScripts;
        private Integer maxScripts;
        private AiReviewTaskMode mode;
    }

    @Data
    @Builder
    public static class AiReviewTaskDetailResponse {
        private AiReviewTaskResponse task;
        private List<AiReviewTaskLogResponse> logs;
    }

    @Data
    @Builder
    public static class AiReviewTaskLogResponse {
        private Long id;
        private String level;
        private String message;
        private Integer viewIndex;
        private String regionGuid;
        private BigDecimal score;
        private String createdAt;
    }

    @Data
    @Builder
    public static class SiteContentResponse {
        private String logoUrl;
        private String watermarkUrl;
        private String brandNameZh;
        private String brandNameEn;
        private String sidebarSubtitle;
        private String loginEyebrow;
        private String loginTitle;
        private String loginDescription;
        private String dashboardEyebrow;
        private String dashboardTitle;
        private String dashboardDescription;
        private String overviewTitle;
        private String overviewDescription;
        private String authTitle;
        private String authDescription;
        private String notifyTitle;
        private String notifyDescription;
        private String miniappTitle;
        private String miniappDescription;
    }

    @Data
    public static class UpdateSiteContentRequest {
        private String brandNameZh;
        private String brandNameEn;
        private String sidebarSubtitle;
        private String loginEyebrow;
        private String loginTitle;
        private String loginDescription;
        private String dashboardEyebrow;
        private String dashboardTitle;
        private String dashboardDescription;
        private String overviewTitle;
        private String overviewDescription;
        private String authTitle;
        private String authDescription;
        private String notifyTitle;
        private String notifyDescription;
        private String miniappTitle;
        private String miniappDescription;
    }
}
