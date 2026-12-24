package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.dto.GroupDtos;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.ExamScoreEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.StudyGroupEntity;
import top.itfswl.sevendg.entity.StudyGroupMemberEntity;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.ExamScoreRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.StudyGroupMemberRepository;
import top.itfswl.sevendg.repository.StudyGroupRepository;
import top.itfswl.sevendg.service.GroupAnalysisService;
import top.itfswl.sevendg.util.ScoreUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GroupAnalysisServiceImpl implements GroupAnalysisService {

    private final StudyGroupRepository studyGroupRepository;
    private final StudyGroupMemberRepository studyGroupMemberRepository;
    private final ExamScoreRepository examScoreRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;

    @Override
    public GroupDtos.GroupAnalysisResponse analyze(String classCode, String examName) {
        List<StudyGroupEntity> groups = studyGroupRepository.findByClassCode(classCode);
        if (groups.isEmpty()) {
            return GroupDtos.GroupAnalysisResponse.builder()
                    .className(classCode)
                    .examName(examName)
                    .groups(List.of())
                    .build();
        }

        List<Long> groupIds = groups.stream().map(StudyGroupEntity::getId).toList();
        List<StudyGroupMemberEntity> members = studyGroupMemberRepository.findByGroupIds(groupIds);
        Map<Long, List<StudyGroupMemberEntity>> membersByGroup = members.stream()
                .collect(Collectors.groupingBy(member -> member.getStudyGroup().getId()));

        List<ExamScoreEntity> examScores = examScoreRepository.findForList(classCode, examName);
        Map<Long, ExamScoreEntity> scoreByStudentId = new HashMap<>();
        for (ExamScoreEntity score : examScores) {
            scoreByStudentId.put(score.getStudent().getId(), score);
        }

        List<GroupDtos.GroupPerformance> rawGroups = new ArrayList<>();
        for (StudyGroupEntity group : groups) {
            List<StudyGroupMemberEntity> groupMembers = membersByGroup.getOrDefault(group.getId(), List.of()).stream()
                    .filter(member -> member.getStudent() != null
                            && member.getStudent().getClassRoom() != null
                            && classCode.equals(member.getStudent().getClassRoom().getClassCode()))
                    .toList();
            List<ExamScoreEntity> matchedScores = groupMembers.stream()
                    .map(member -> scoreByStudentId.get(member.getStudent().getId()))
                    .filter(score -> score != null)
                    .toList();

            rawGroups.add(GroupDtos.GroupPerformance.builder()
                    .groupName(group.getGroupName())
                    .memberCount(groupMembers.size())
                    .memberNames(groupMembers.stream().map(member -> member.getStudent().getStudentName()).toList())
                    .averageTotal(average(matchedScores.stream().map(ScoreUtils::calculateTotalScore).toList()))
                    .averageChinese(average(matchedScores.stream().map(ExamScoreEntity::getChineseScore).toList()))
                    .averageMath(average(matchedScores.stream().map(ExamScoreEntity::getMathScore).toList()))
                    .averageEnglish(average(matchedScores.stream().map(ExamScoreEntity::getEnglishScore).toList()))
                    .averagePhysics(average(matchedScores.stream().map(ExamScoreEntity::getPhysicsScore).toList()))
                    .averageChemistry(average(matchedScores.stream().map(ExamScoreEntity::getChemistryScore).toList()))
                    .averageBiology(average(matchedScores.stream().map(ExamScoreEntity::getBiologyScore).toList()))
                    .averageHistory(average(matchedScores.stream().map(ExamScoreEntity::getHistoryScore).toList()))
                    .averagePolitics(average(matchedScores.stream().map(ExamScoreEntity::getPoliticsScore).toList()))
                    .averageGeography(average(matchedScores.stream().map(ExamScoreEntity::getGeographyScore).toList()))
                    .strengthSubjects(strengthSubjects(matchedScores))
                    .weakSubjects(weakSubjects(matchedScores))
                    .analysisSummary(buildAnalysisSummary(group.getGroupName(), matchedScores))
                    .rank(0)
                    .build());
        }

        List<GroupDtos.GroupPerformance> ranked = rawGroups.stream()
                .sorted(Comparator.comparing(GroupDtos.GroupPerformance::getAverageTotal, Comparator.nullsLast(BigDecimal::compareTo)).reversed())
                .toList();

        List<GroupDtos.GroupPerformance> result = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            GroupDtos.GroupPerformance item = ranked.get(i);
            result.add(GroupDtos.GroupPerformance.builder()
                    .groupName(item.getGroupName())
                    .memberCount(item.getMemberCount())
                    .memberNames(item.getMemberNames())
                    .averageTotal(item.getAverageTotal())
                    .averageChinese(item.getAverageChinese())
                    .averageMath(item.getAverageMath())
                    .averageEnglish(item.getAverageEnglish())
                    .averagePhysics(item.getAveragePhysics())
                    .averageChemistry(item.getAverageChemistry())
                    .averageBiology(item.getAverageBiology())
                    .averageHistory(item.getAverageHistory())
                    .averagePolitics(item.getAveragePolitics())
                    .averageGeography(item.getAverageGeography())
                    .strengthSubjects(item.getStrengthSubjects())
                    .weakSubjects(item.getWeakSubjects())
                    .analysisSummary(item.getAnalysisSummary())
                    .rank(i + 1)
                    .build());
        }

        return GroupDtos.GroupAnalysisResponse.builder()
                .className(classCode)
                .examName(examName)
                .groups(result)
                .build();
    }

    @Override
    @Transactional
    public GroupDtos.GroupAnalysisResponse updateMembersAndAnalyze(GroupDtos.UpdateGroupMembersRequest request, String examName) {
        StudyGroupEntity group = studyGroupRepository.findOneByClassCodeAndGroupName(request.getClassCode(), request.getGroupName());
        if (group == null) {
            throw new IllegalArgumentException("未找到对应小组: " + request.getGroupName());
        }

        studyGroupMemberRepository.deleteByStudyGroupId(group.getId());

        List<StudentEntity> students = resolveStudents(request);
        if (!students.isEmpty()) {
            for (StudentEntity student : students) {
                StudyGroupMemberEntity member = new StudyGroupMemberEntity();
                member.setStudyGroup(group);
                member.setStudent(student);
                studyGroupMemberRepository.save(member);
            }
        }

        return analyze(request.getClassCode(), examName);
    }

    @Override
    @Transactional
    public GroupDtos.GroupAnalysisResponse saveGroupAndAnalyze(GroupDtos.SaveGroupRequest request, String examName) {
        ClassRoomEntity classRoom = classRoomRepository.findByClassCode(request.getClassCode())
                .orElseThrow(() -> new IllegalArgumentException("未找到班级: " + request.getClassCode()));

        String targetGroupName = request.getGroupName() == null ? "" : request.getGroupName().trim();
        if (targetGroupName.isBlank()) {
            throw new IllegalArgumentException("小组名称不能为空");
        }

        String originalGroupName = request.getOriginalGroupName() == null ? "" : request.getOriginalGroupName().trim();
        StudyGroupEntity group = originalGroupName.isBlank()
                ? null
                : studyGroupRepository.findOneByClassCodeAndGroupName(request.getClassCode(), originalGroupName);

        if (group == null) {
            if (studyGroupRepository.existsByClassRoomIdAndGroupName(classRoom.getId(), targetGroupName)) {
                throw new IllegalArgumentException("小组名称已存在");
            }
            group = new StudyGroupEntity();
            group.setClassRoom(classRoom);
            group.setColorToken("sky");
            group.setCreatedBy(1L);
        }

        group.setGroupName(targetGroupName);
        studyGroupRepository.save(group);

        GroupDtos.UpdateGroupMembersRequest updateRequest = new GroupDtos.UpdateGroupMembersRequest();
        updateRequest.setClassCode(request.getClassCode());
        updateRequest.setGroupName(targetGroupName);
        updateRequest.setMemberNames(request.getMemberNames());
        updateRequest.setMemberIds(request.getMemberIds());
        return updateMembersAndAnalyze(updateRequest, examName);
    }

    @Override
    @Transactional
    public GroupDtos.GroupAnalysisResponse deleteGroupAndAnalyze(String classCode, String groupName, String examName) {
        StudyGroupEntity group = studyGroupRepository.findOneByClassCodeAndGroupName(classCode, groupName);
        if (group == null) {
            throw new IllegalArgumentException("未找到对应小组: " + groupName);
        }
        studyGroupMemberRepository.deleteByStudyGroupId(group.getId());
        studyGroupRepository.deleteById(group.getId());
        return analyze(classCode, examName);
    }

    private BigDecimal average(List<BigDecimal> values) {
        List<BigDecimal> valid = values.stream().filter(v -> v != null).toList();
        if (valid.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = valid.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.divide(BigDecimal.valueOf(valid.size()), 2, RoundingMode.HALF_UP);
    }

    private List<StudentEntity> resolveStudents(GroupDtos.UpdateGroupMembersRequest request) {
        List<Long> memberIds = request.getMemberIds() == null
                ? List.of()
                : request.getMemberIds().stream().filter(id -> id != null).distinct().toList();
        if (!memberIds.isEmpty()) {
            return studentRepository.findWithClassRoomByIds(memberIds).stream()
                    .filter(student -> request.getClassCode().equals(student.getClassRoom().getClassCode()))
                    .toList();
        }

        List<String> names = request.getMemberNames() == null
                ? List.of()
                : request.getMemberNames().stream()
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .distinct()
                .toList();
        if (names.isEmpty()) {
            return List.of();
        }
        return studentRepository.findByClassCodeAndNames(request.getClassCode(), names);
    }

    private List<String> strengthSubjects(List<ExamScoreEntity> matchedScores) {
        return pickSubjectsByAverage(matchedScores, true);
    }

    private List<String> weakSubjects(List<ExamScoreEntity> matchedScores) {
        return pickSubjectsByAverage(matchedScores, false);
    }

    private List<String> pickSubjectsByAverage(List<ExamScoreEntity> matchedScores, boolean strongest) {
        Map<String, BigDecimal> subjectAverages = subjectAverages(matchedScores);
        List<Map.Entry<String, BigDecimal>> validEntries = subjectAverages.entrySet().stream()
                .filter(entry -> entry.getValue() != null)
                .toList();
        if (validEntries.isEmpty()) {
            return List.of();
        }

        BigDecimal target = validEntries.stream()
                .map(Map.Entry::getValue)
                .reduce((left, right) -> strongest
                        ? (left.compareTo(right) >= 0 ? left : right)
                        : (left.compareTo(right) <= 0 ? left : right))
                .orElse(BigDecimal.ZERO);

        return validEntries.stream()
                .filter(entry -> entry.getValue().compareTo(target) == 0)
                .map(Map.Entry::getKey)
                .toList();
    }

    private String buildAnalysisSummary(String groupName, List<ExamScoreEntity> matchedScores) {
        if (matchedScores.isEmpty()) {
            return groupName + "当前考试暂无成绩数据。";
        }
        String strength = String.join("、", strengthSubjects(matchedScores));
        String weak = String.join("、", weakSubjects(matchedScores));
        return "%s总均分%s，强势科目%s，弱势科目%s。".formatted(
                groupName,
                average(matchedScores.stream().map(ScoreUtils::calculateTotalScore).toList()),
                strength.isBlank() ? "待分析" : strength,
                weak.isBlank() ? "待分析" : weak
        );
    }

    private Map<String, BigDecimal> subjectAverages(List<ExamScoreEntity> matchedScores) {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        map.put("语文", average(matchedScores.stream().map(ExamScoreEntity::getChineseScore).toList()));
        map.put("数学", average(matchedScores.stream().map(ExamScoreEntity::getMathScore).toList()));
        map.put("英语", average(matchedScores.stream().map(ExamScoreEntity::getEnglishScore).toList()));
        map.put("物理", average(matchedScores.stream().map(ExamScoreEntity::getPhysicsScore).toList()));
        map.put("化学", average(matchedScores.stream().map(ExamScoreEntity::getChemistryScore).toList()));
        map.put("生物", average(matchedScores.stream().map(ExamScoreEntity::getBiologyScore).toList()));
        map.put("历史", average(matchedScores.stream().map(ExamScoreEntity::getHistoryScore).toList()));
        map.put("政治", average(matchedScores.stream().map(ExamScoreEntity::getPoliticsScore).toList()));
        map.put("地理", average(matchedScores.stream().map(ExamScoreEntity::getGeographyScore).toList()));
        return map;
    }
}
