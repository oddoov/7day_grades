package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.GroupDtos;

public interface GroupAnalysisService {

    GroupDtos.GroupAnalysisResponse analyze(String classCode, String examName);

    GroupDtos.GroupAnalysisResponse updateMembersAndAnalyze(GroupDtos.UpdateGroupMembersRequest request, String examName);

    GroupDtos.GroupAnalysisResponse saveGroupAndAnalyze(GroupDtos.SaveGroupRequest request, String examName);

    GroupDtos.GroupAnalysisResponse deleteGroupAndAnalyze(String classCode, String groupName, String examName);
}
