package top.itfswl.sevendg.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.GroupDtos;
import top.itfswl.sevendg.service.GroupAnalysisService;

@RestController
@RequestMapping("/api/group-analysis")
@RequiredArgsConstructor
public class GroupAnalysisController {

    private final GroupAnalysisService groupAnalysisService;

    @GetMapping
    public GroupDtos.GroupAnalysisResponse analyze(@RequestParam String classCode,
                                                   @RequestParam String examName) {
        return groupAnalysisService.analyze(classCode, examName);
    }

    @PostMapping("/members")
    public GroupDtos.GroupAnalysisResponse updateMembers(@RequestBody GroupDtos.UpdateGroupMembersRequest request,
                                                         @RequestParam String examName) {
        return groupAnalysisService.updateMembersAndAnalyze(request, examName);
    }

    @PostMapping("/groups")
    public GroupDtos.GroupAnalysisResponse saveGroup(@RequestBody GroupDtos.SaveGroupRequest request,
                                                     @RequestParam String examName) {
        return groupAnalysisService.saveGroupAndAnalyze(request, examName);
    }

    @DeleteMapping("/groups")
    public GroupDtos.GroupAnalysisResponse deleteGroup(@RequestParam String classCode,
                                                       @RequestParam String groupName,
                                                       @RequestParam String examName) {
        return groupAnalysisService.deleteGroupAndAnalyze(classCode, groupName, examName);
    }
}
