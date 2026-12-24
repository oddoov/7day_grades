package top.itfswl.sevendg.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;
import top.itfswl.sevendg.enums.AiReviewTaskMode;
import top.itfswl.sevendg.enums.AiReviewTaskStatus;

import java.math.BigDecimal;
import java.util.List;

public class AiReviewDtos {

    @Data
    public static class ReviewInitRequest {
        private Long reviewAccountId;
        private String reviewUrl;
        private String yjType;
        private String teacherGuid;
        private String km;
        private String th;
        private Integer reviewMode;
        private String direction;
        private Integer viewIndex;
    }

    @Data
    public static class ReviewDiscoveryRequest {
        private Long reviewAccountId;
        private String reviewUrl;
        private String tenantCode;
        private String tenantName;
        private Integer globalRole;
        private String examGuid;
        private String examName;
        private String yjType;
        private String teacherGuid;
        private String km;
        private String th;
        private Integer reviewMode;
        private String direction;
        private Integer viewIndex;
    }

    @Data
    public static class ScoreSuggestionRequest {
        private Long reviewAccountId;
        private String reviewUrl;
        private String yjType;
        private String teacherGuid;
        private String km;
        private String th;
        private Integer reviewMode;
        private String direction;
        private Integer viewIndex;
        private ReviewScript script;
        private String rubricText;
    }

    @Data
    public static class SubmitScoreRequest {
        private Long reviewAccountId;
        private String reviewUrl;
        private String yjType;
        private String teacherGuid;
        private String km;
        private String th;
        private String direction;
        private String regionGuid;
        private BigDecimal score;
        private String remark;
        private String tag;
        private Integer duration;
    }

    @Data
    public static class CreateTaskRequest {
        private Long reviewAccountId;
        private String reviewUrl;
        private String examGuid;
        private String examName;
        private String yjType;
        private String teacherGuid;
        private String km;
        private String th;
        private Integer reviewMode;
        private String direction;
        private Integer viewIndex;
        private String rubricText;
        private Integer maxScripts;
        private AiReviewTaskMode mode;
    }

    @Data
    @Builder
    public static class ReviewInitResponse {
        private boolean configured;
        private String message;
        private ReviewContext context;
        private ReviewConfig config;
        private ReviewData data;
        private JsonNode rawConfig;
        private JsonNode rawData;
    }

    @Data
    @Builder
    public static class ReviewDiscoveryResponse {
        private boolean configured;
        private String message;
        private boolean cookieReady;
        private ReviewContext suggestedContext;
        private List<ReviewIdentityOption> identities;
        private List<ReviewTeacherOption> teachers;
        private List<ReviewExamOption> exams;
        private List<String> subjects;
        private List<String> questionGroups;
        private ReviewConfig config;
        private JsonNode rawLogin;
    }

    @Data
    @Builder
    public static class ScoreSuggestionResponse {
        private boolean configured;
        private String message;
        private String providerName;
        private String modelName;
        private BigDecimal suggestedScore;
        private String comment;
        private String rawText;
        private AiAnalysisDtos.AiUsage usage;
    }

    @Data
    @Builder
    public static class SubmitScoreResponse {
        private boolean success;
        private String message;
        private String rawText;
    }

    @Data
    @Builder
    public static class AutoTaskResponse {
        private Long id;
        private AiReviewTaskMode mode;
        private AiReviewTaskStatus status;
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
        private Integer totalScripts;
        private Integer processedScripts;
        private Integer failedScripts;
        private BigDecimal totalScore;
        private String lastMessage;
        private List<AutoTaskLogResponse> logs;
    }

    @Data
    @Builder
    public static class AutoTaskLogResponse {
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
    public static class ReviewContext {
        private Long reviewAccountId;
        private String accountName;
        private String baseUrl;
        private String reviewUrl;
        private String yjType;
        private String teacherGuid;
        private String km;
        private String th;
        private Integer reviewMode;
        private String direction;
        private Integer viewIndex;
    }

    @Data
    @Builder
    public static class ReviewIdentityOption {
        private String code;
        private String name;
        private Integer globalRole;
        private String roleName;
        private String source;
        private boolean selected;
    }

    @Data
    @Builder
    public static class ReviewTeacherOption {
        private String teacherGuid;
        private String teacherName;
        private String userCode;
        private String source;
        private boolean selected;
    }

    @Data
    @Builder
    public static class ReviewExamOption {
        private String examGuid;
        private String examName;
        private String examRuCode;
        private String examDate;
        private String ruleGuid;
        private boolean selected;
    }

    @Data
    @Builder
    public static class ReviewConfig {
        private String examName;
        private String userId;
        private Integer total;
        private Integer all;
        private BigDecimal fullScore;
        private BigDecimal minScore;
        private BigDecimal maxScore;
        private List<String> tags;
        private List<String> questionGroups;
        private JsonNode raw;
    }

    @Data
    @Builder
    public static class ReviewData {
        private Integer all;
        private Integer selfYj;
        private Integer nextViewIndex;
        private List<ReviewScript> scripts;
    }

    @Data
    @Builder
    public static class ReviewScript {
        private Integer id;
        private String guid;
        private String responseGuid;
        private String evGuid;
        private String imageUrl;
        private String imageUrl2;
        private Integer imageWidth;
        private Integer imageHeight;
        private String className;
        private String studentName;
        private boolean marked;
        private String markedTime;
        private JsonNode raw;
    }
}
