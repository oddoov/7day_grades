package top.itfswl.sevendg.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

public class GroupDtos {

    @Data
    @Builder
    public static class GroupPerformance {
        private String groupName;
        private Integer memberCount;
        private List<String> memberNames;
        private BigDecimal averageTotal;
        private BigDecimal averageChinese;
        private BigDecimal averageMath;
        private BigDecimal averageEnglish;
        private BigDecimal averagePhysics;
        private BigDecimal averageChemistry;
        private BigDecimal averageBiology;
        private BigDecimal averageHistory;
        private BigDecimal averagePolitics;
        private BigDecimal averageGeography;
        private List<String> strengthSubjects;
        private List<String> weakSubjects;
        private String analysisSummary;
        private Integer rank;
    }

    @Data
    @Builder
    public static class GroupAnalysisResponse {
        private String className;
        private String examName;
        private List<GroupPerformance> groups;
    }

    @Data
    public static class UpdateGroupMembersRequest {
        private String classCode;
        private String groupName;
        private List<String> memberNames;
        private List<Long> memberIds;
    }

    @Data
    public static class SaveGroupRequest {
        private String classCode;
        private String originalGroupName;
        private String groupName;
        private List<String> memberNames;
        private List<Long> memberIds;
    }
}
