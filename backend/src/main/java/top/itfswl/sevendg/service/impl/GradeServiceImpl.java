package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.itfswl.sevendg.dto.GradeDtos;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.ExamScoreEntity;
import top.itfswl.sevendg.entity.GradePublicationEntity;
import top.itfswl.sevendg.entity.GradeNotificationEntity;
import top.itfswl.sevendg.entity.OperationLogEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.FeaturePermission;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.event.GradeMiniProgramNoticeEvent;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.ExamScoreRepository;
import top.itfswl.sevendg.repository.GradeNotificationRepository;
import top.itfswl.sevendg.repository.GradePublicationRepository;
import top.itfswl.sevendg.repository.OperationLogRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.GradeService;
import top.itfswl.sevendg.service.WeChatMiniProgramService;
import top.itfswl.sevendg.util.ScoreUtils;

import java.math.BigDecimal;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class GradeServiceImpl implements GradeService {

    private static final Collator ZH_COLLATOR = Collator.getInstance(Locale.CHINA);

    private final ExamScoreRepository examScoreRepository;
    private final top.itfswl.sevendg.repository.ExamRepository examRepository;
    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;
    private final GradeNotificationRepository gradeNotificationRepository;
    private final GradePublicationRepository gradePublicationRepository;
    private final OperationLogRepository operationLogRepository;
    private final WeChatMiniProgramService weChatMiniProgramService;
    private final ApplicationEventPublisher eventPublisher;

    private void requireComparisonAccess(Long userId) {
        UserEntity user = loadUser(userId);
        if (!user.isEnabled() || !Set.of(RoleType.ADMIN, RoleType.DIRECTOR, RoleType.TEACHER).contains(user.getRoleType())) {
            throw new AccessDeniedException("仅老师、主任和管理员可以查看班级汇总对比");
        }
    }

    @Override
    public List<top.itfswl.sevendg.dto.GradeAnalysisDtos.ExamOption> comparisonExams(Long userId) {
        requireComparisonAccess(userId);
        return examRepository.findWithScores().stream().map(e -> new top.itfswl.sevendg.dto.GradeAnalysisDtos.ExamOption(
                e.getId(), e.getExamName(), e.getExamDate(), e.getGradeName())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public top.itfswl.sevendg.dto.GradeAnalysisDtos.Comparison compareClasses(Long userId, Long examId) {
        requireComparisonAccess(userId);
        var exam = examRepository.findById(examId).orElseThrow(() -> new IllegalArgumentException("考试不存在"));
        var rows = deduplicateScoresByCode(examScoreRepository.findByExamId(examId)).stream().map(this::toScoreItem).toList();
        var classes = classRoomRepository.findAll();
        Map<String, List<GradeDtos.ScoreItem>> grouped = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (var row : rows) {
            // Historical class snapshots take priority over a student's current class after transfers.
            String key = normalizeClassText(row.getClassName());
            String name = row.getClassName();
            var matches = classes.stream().filter(c -> normalizeClassText(c.getClassCode()).equals(key)
                    || normalizeClassText(c.getClassName()).equals(key)).toList();
            String code = matches.size() == 1 ? matches.get(0).getClassCode() : (key.isBlank() ? row.getClassCode() : key);
            if (matches.size() == 1) name = matches.get(0).getClassName();
            grouped.computeIfAbsent(code, k -> new ArrayList<>()).add(row);
            names.put(code, name);
        }
        var summaries = grouped.entrySet().stream().map(entry -> new top.itfswl.sevendg.dto.GradeAnalysisDtos.ClassSummary(
                entry.getKey(), names.get(entry.getKey()), entry.getValue().size(),
                top.itfswl.sevendg.util.GradeAnalysis.metrics(entry.getValue())))
                .sorted(Comparator.comparing(top.itfswl.sevendg.dto.GradeAnalysisDtos.ClassSummary::classCode)).toList();
        return new top.itfswl.sevendg.dto.GradeAnalysisDtos.Comparison(
                new top.itfswl.sevendg.dto.GradeAnalysisDtos.ExamOption(exam.getId(), exam.getExamName(), exam.getExamDate(), exam.getGradeName()),
                summaries, top.itfswl.sevendg.util.GradeAnalysis.metrics(rows));
    }

    @Override
    @Transactional(readOnly = true)
    public List<GradeDtos.ScoreItem> listScores(Long userId, String classCode, String examName) {
        return listScores(userId, classCode, examName, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GradeDtos.ScoreItem> listScores(Long userId, String classCode, String examName, Long examId) {
        UserEntity user = loadUser(userId);
        String normalizedClassCode = normalize(classCode);
        String normalizedExamName = normalize(examName);
        List<ExamScoreEntity> scores = switch (user.getRoleType()) {
            case ADMIN, DIRECTOR -> examScoreRepository.findForList(null, normalizedExamName);
            case TEACHER -> examScoreRepository.findForList(null, normalizedExamName);
            case STUDENT -> loadScoresForLogicalStudent(requiredStudent(user), normalizedExamName);
            case PARENT -> loadScoresForParent(user, normalizedExamName);
        };

        List<ExamScoreEntity> visibleScores = filterVisibleScores(
                user,
                filterScoresByDisplayedClass(scores, effectiveClassFilter(user, normalizedClassCode))
        );
        if (examId != null) visibleScores = visibleScores.stream().filter(score -> examId.equals(score.getExam().getId())).toList();
        return deduplicateScoresByCode(visibleScores).stream()
                .map(this::toScoreItem)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<GradeDtos.ExamPublicationItem> listPublicationStatus(Long userId) {
        UserEntity currentUser = loadUser(userId);
        ensureGradeStaffAccess(currentUser);
        Map<Long, GradePublicationEntity> publications = gradePublicationRepository.findAll().stream()
                .filter(item -> item.getExam() != null && item.getExam().getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        item -> item.getExam().getId(),
                        item -> item,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
        return examRepository.findWithScores().stream()
                .map(exam -> toPublicationItem(exam, publications.get(exam.getId())))
                .toList();
    }

    @Override
    @Transactional
    public List<GradeDtos.ExamPublicationItem> publishExam(Long userId, Long examId) {
        UserEntity currentUser = loadUser(userId);
        ensureGradePublishPermission(currentUser);
        var exam = examRepository.findForPublicationById(examId)
                .orElseThrow(() -> new IllegalArgumentException("考试不存在"));
        if (examScoreRepository.findByExamId(examId).isEmpty()) {
            throw new IllegalArgumentException("该考试暂无成绩，不能发布");
        }

        GradePublicationEntity publication = gradePublicationRepository.findByExam_Id(examId)
                .orElseGet(GradePublicationEntity::new);
        if (publication.getId() != null) return listPublicationStatus(userId);
        publication.setExam(exam);
        publication.setPublishedByUserId(currentUser.getId());
        publication.setPublishedByName(currentUser.getDisplayName());
        publication.setPublishedAt(java.time.LocalDateTime.now());
        gradePublicationRepository.save(publication);
        logPublication(currentUser, exam, true);
        return listPublicationStatus(userId);
    }

    @Override
    @Transactional
    public List<GradeDtos.ExamPublicationItem> unpublishExam(Long userId, Long examId) {
        UserEntity currentUser = loadUser(userId);
        ensureGradePublishPermission(currentUser);
        var exam = examRepository.findForPublicationById(examId)
                .orElseThrow(() -> new IllegalArgumentException("考试不存在"));
        gradePublicationRepository.findByExam_Id(examId).ifPresent(publication -> {
            gradePublicationRepository.delete(publication);
            logPublication(currentUser, exam, false);
        });
        return listPublicationStatus(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public GradeDtos.StudentTrendResponse studentTrend(Long userId, String studentCode) {
        UserEntity user = loadUser(userId);
        StudentEntity requestedStudent = studentRepository.findByStudentCode(studentCode)
                .orElseThrow(() -> new IllegalArgumentException("学生不存在"));
        StudentEntity primaryStudent = resolveTrendPrimaryStudent(user, requestedStudent);

        return buildStudentTrendResponse(primaryStudent.getStudentCode(), primaryStudent.getStudentName(),
                filterVisibleScores(user, loadScoresForLogicalStudent(primaryStudent, null)));
    }

    @Override
    @Transactional(readOnly = true)
    public GradeDtos.StudentTrendResponse studentTrendByClassAndName(Long userId,
                                                                     String classCode,
                                                                     String className,
                                                                     String studentName) {
        UserEntity user = loadUser(userId);
        String requestedName = normalizeStudentName(studentName);
        if (requestedName == null) {
            throw new IllegalArgumentException("请选择学生姓名");
        }

        if (user.getRoleType() == RoleType.STUDENT || user.getRoleType() == RoleType.PARENT) {
            StudentEntity primary = requiredStudent(user);
            if (user.getRoleType() == RoleType.PARENT) {
                primary = studentRepository.findByParentUserId(user.getId()).stream()
                        .filter(student -> sameStudentName(student.getStudentName(), requestedName))
                        .filter(student -> matchesRequestedClass(student.getClassRoom(), classCode, className))
                        .findFirst()
                        .orElseThrow(() -> new AccessDeniedException("家长只能查看自己绑定学生的成绩"));
            } else if (!sameStudentName(primary.getStudentName(), requestedName)
                    || !matchesRequestedClass(primary.getClassRoom(), classCode, className)) {
                throw new AccessDeniedException("学生只能查看自己的成绩");
            }
            return buildStudentTrendResponse(primary.getStudentCode(), primary.getStudentName(),
                    filterVisibleScores(user, loadScoresForLogicalStudent(primary, null)));
        }

        String effectiveClassCode = effectiveClassFilter(user, normalize(classCode));
        List<StudentEntity> candidates = effectiveClassCode == null
                ? List.of()
                : studentRepository.findByClassCodeAndStudentName(effectiveClassCode, requestedName);
        // Always include score snapshots: the platform may issue a new exam code for the same student.
        List<ExamScoreEntity> snapshotMatched = examScoreRepository.findForList(null, null).stream()
                .filter(score -> sameStudentName(displayStudentName(score), requestedName))
                .filter(score -> matchesRequestedClass(score, effectiveClassCode, className))
                .toList();
        List<ExamScoreEntity> matched = new ArrayList<>(snapshotMatched);
        if (!candidates.isEmpty()) {
            matched.addAll(loadScoresForLogicalStudent(candidates.get(0), null));
        }
        if (matched.isEmpty()) {
            throw new IllegalArgumentException("当前班级没有找到该学生的成绩记录");
        }
        matched = filterVisibleScores(user, matched);
        if (matched.isEmpty()) {
            return buildStudentTrendResponse("", requestedName, List.of());
        }
        String resolvedCode = matched.stream().map(this::displayStudentCode).filter(code -> !code.isBlank()).findFirst().orElse("");
        return buildStudentTrendResponse(resolvedCode, requestedName, matched);
    }

    private GradeDtos.StudentTrendResponse buildStudentTrendResponse(String studentCode,
                                                                     String studentName,
                                                                     List<ExamScoreEntity> sourceScores) {
        List<ExamScoreEntity> scores = mergeTrendScores(sourceScores).stream()
                .sorted(Comparator.comparing(score -> score.getExam().getExamDate(), Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (scores.isEmpty()) {
            return GradeDtos.StudentTrendResponse.builder()
                    .studentCode(studentCode)
                    .studentName(studentName == null ? "" : studentName)
                    .scores(List.of())
                    .build();
        }

        return GradeDtos.StudentTrendResponse.builder()
                .studentCode(studentCode)
                .studentName(studentName == null || studentName.isBlank() ? displayStudentName(scores.get(0)) : studentName)
                .scores(scores.stream().map(this::toScoreItem).toList())
                .build();
    }

    private List<ExamScoreEntity> mergeTrendScores(List<ExamScoreEntity> scores) {
        Map<String, ExamScoreEntity> merged = new LinkedHashMap<>();
        for (ExamScoreEntity score : scores) {
            if (score == null || score.getExam() == null) {
                continue;
            }
            putBestScore(merged, examKey(score), score);
        }
        return new ArrayList<>(merged.values());
    }

    private String normalizeStudentName(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private boolean sameStudentName(String left, String right) {
        return normalizeStudentName(left) != null && normalizeStudentName(left).equals(normalizeStudentName(right));
    }

    private boolean matchesRequestedClass(ClassRoomEntity classRoom, String classCode, String className) {
        if (classRoom == null) return false;
        return matchesClassValues(classRoom.getClassCode(), classRoom.getClassName(), classCode, className);
    }

    private boolean matchesRequestedClass(ExamScoreEntity score, String classCode, String className) {
        return matchesClassValues(displayClassCode(score), displayClassName(score), classCode, className)
                || matchesClassValues(score.getClassNameSnapshot(), score.getClassNameSnapshot(), classCode, className);
    }

    private boolean matchesClassValues(String actualCode, String actualName, String requestedCode, String requestedName) {
        String code = normalizeClassText(requestedCode);
        String name = normalizeClassText(requestedName);
        return (code.isBlank() && name.isBlank())
                || normalizeClassText(actualCode).equals(code)
                || normalizeClassText(actualName).equals(code)
                || normalizeClassText(actualCode).equals(name)
                || normalizeClassText(actualName).equals(name);
    }

    @Override
    @Transactional
    public GradeDtos.PublishGradeNotificationResponse publishNotification(Long userId,
                                                                          GradeDtos.PublishGradeNotificationRequest request) {
        UserEntity currentUser = loadUser(userId);
        ensureGradeNotifyPermission(currentUser);

        GradeDtos.PublishGradeNotificationRequest safeRequest = request == null
                ? new GradeDtos.PublishGradeNotificationRequest()
                : request;
        String examName = normalize(safeRequest.getExamName());
        if (examName == null) {
            throw new IllegalArgumentException("请选择要通知的考试");
        }
        String subjectKey = normalizeSubjectKey(safeRequest.getSubjectKey());
        String subjectLabel = subjectLabel(subjectKey);
        String effectiveClassCode = effectiveClassFilter(currentUser, normalize(safeRequest.getClassCode()));
        String recipientScope = normalizeRecipientScope(safeRequest.getRecipientScope());
        String note = normalize(safeRequest.getNote());

        var exam = (safeRequest.getExamId() == null ? examRepository.findByExamName(examName) : examRepository.findById(safeRequest.getExamId()))
                .orElseThrow(() -> new IllegalArgumentException("考试不存在"));
        examName = exam.getExamName();
        examRepository.findForPublicationById(exam.getId()).orElseThrow();
        if (!gradePublicationRepository.existsByExam_Id(exam.getId())) {
            throw new IllegalArgumentException("成绩尚未发布，请先由获得授权的账号发布成绩，再发送通知");
        }

        long startedAt = System.currentTimeMillis();
        OperationLogEntity log = startGradeNoticeOperationLog(
                currentUser,
                examName,
                effectiveClassCode,
                subjectLabel,
                recipientScope,
                note
        );

        List<ExamScoreEntity> allExamScores = examScoreRepository.findByExamId(exam.getId());
        List<ExamScoreEntity> deduplicatedAllExamScores = deduplicateScoresByCode(allExamScores);
        List<ExamScoreEntity> scopedScores = deduplicateScoresByCode(
                filterScoresByDisplayedClass(allExamScores, effectiveClassCode)
        );
        List<ExamScoreEntity> candidateScores = scopedScores.stream()
                .filter(score -> subjectScore(score, subjectKey) != null)
                .toList();

        Map<String, Integer> gradeRankLookup = buildSubjectRankLookup(deduplicatedAllExamScores, subjectKey);
        Map<String, Integer> classRankLookup = buildSubjectClassRankLookup(deduplicatedAllExamScores, subjectKey);
        Map<Long, UserEntity> enabledUsersById = enabledUsersById();
        Map<Long, List<UserEntity>> enabledStudentUsersByStudentId = enabledStudentUsersByStudentId(enabledUsersById);
        Set<String> recipientDedup = new HashSet<>();
        List<GradeNotificationEntity> notifications = new ArrayList<>();
        int skippedScoreCount = 0;

        for (ExamScoreEntity score : candidateScores) {
            List<UserEntity> recipients = recipientsForScore(
                    score,
                    recipientScope,
                    enabledUsersById,
                    enabledStudentUsersByStudentId
            );
            boolean createdForScore = false;
            for (UserEntity recipient : recipients) {
                String recipientKey = "%s|%s".formatted(score.getId(), recipient.getId());
                if (!recipientDedup.add(recipientKey)) {
                    continue;
                }
                if (gradeNotificationRepository.existsByExamIdAndStudentIdAndRecipientUserIdAndSubjectKey(
                        score.getExam().getId(),
                        score.getStudent().getId(),
                        recipient.getId(),
                        subjectKey
                )) {
                    continue;
                }
                GradeNotificationEntity notification = buildGradeNotification(
                        currentUser,
                        recipient,
                        score,
                        subjectKey,
                        subjectLabel,
                        note,
                        classRankLookup,
                        gradeRankLookup
                );
                GradeNotificationEntity saved = gradeNotificationRepository.save(notification);
                notifications.add(saved);
                eventPublisher.publishEvent(new GradeMiniProgramNoticeEvent(recipient.getId(), saved.getId()));
                createdForScore = true;
            }
            if (!createdForScore) {
                skippedScoreCount++;
            }
        }

        boolean templateConfigured = weChatMiniProgramService.isConfigured()
                && !weChatMiniProgramService.gradeTemplateId().isBlank();
        String message = "已生成 %d 条成绩通知，涉及 %d 名有成绩学生，跳过 %d 名无接收账号或重复通知学生。"
                .formatted(notifications.size(), candidateScores.size(), skippedScoreCount);
        log.setStatus(notifications.isEmpty() ? "SKIPPED" : "SUCCESS");
        log.setResultSummary(message);
        log.setRawLog(gradeNoticeRawLog(notifications, skippedScoreCount, templateConfigured));
        log.setDurationMs(System.currentTimeMillis() - startedAt);
        operationLogRepository.save(log);

        return GradeDtos.PublishGradeNotificationResponse.builder()
                .message(message)
                .examName(examName)
                .classCode(effectiveClassCode)
                .subjectKey(subjectKey)
                .subjectLabel(subjectLabel)
                .recipientScope(recipientScope)
                .candidateScoreCount(candidateScores.size())
                .notificationCount(notifications.size())
                .skippedScoreCount(skippedScoreCount)
                .templateConfigured(templateConfigured)
                .operationLogId(log.getId())
                .notifications(notifications.stream().map(this::toGradeNotificationItem).toList())
                .build();
    }

    private GradeDtos.ScoreItem toScoreItem(ExamScoreEntity score) {
        return GradeDtos.ScoreItem.builder()
                .examId(score.getExam().getId())
                .studentRecordCode(score.getStudent().getStudentCode())
                .examName(score.getExam().getExamName())
                .examDate(score.getExam().getExamDate())
                .gradeName(score.getExam().getGradeName())
                .classCode(displayClassCode(score))
                .className(displayClassName(score))
                .studentCode(displayStudentCode(score))
                .studentName(displayStudentName(score))
                .chinese(score.getChineseScore())
                .math(score.getMathScore())
                .english(score.getEnglishScore())
                .physics(score.getPhysicsScore())
                .chemistry(score.getChemistryScore())
                .biology(score.getBiologyScore())
                .history(score.getHistoryScore())
                .politics(score.getPoliticsScore())
                .geography(score.getGeographyScore())
                .total(totalScore(score))
                .classRank(score.getClassRank())
                .gradeRank(score.getGradeRank())
                .build();
    }

    private GradeDtos.ExamPublicationItem toPublicationItem(top.itfswl.sevendg.entity.ExamEntity exam,
                                                            GradePublicationEntity publication) {
        return GradeDtos.ExamPublicationItem.builder()
                .examId(exam.getId())
                .examName(exam.getExamName())
                .examDate(exam.getExamDate())
                .gradeName(exam.getGradeName())
                .published(publication != null)
                .publishedAt(publication == null ? null : publication.getPublishedAt())
                .publishedByUserId(publication == null ? null : publication.getPublishedByUserId())
                .publishedByName(publication == null ? null : publication.getPublishedByName())
                .build();
    }

    private void ensureGradeStaffAccess(UserEntity user) {
        if (!user.isEnabled() || !Set.of(RoleType.ADMIN, RoleType.DIRECTOR, RoleType.TEACHER).contains(user.getRoleType())) {
            throw new AccessDeniedException("仅老师、主任和管理员可以管理成绩发布状态");
        }
    }

    private void ensureGradePublishPermission(UserEntity user) {
        ensureGradeStaffAccess(user);
        if (!FeaturePermission.has(user.getRoleType(), user.getFeaturePermissions(), FeaturePermission.GRADE_PUBLISH)) {
            throw new AccessDeniedException("成绩发布权限需要管理员授权");
        }
    }

    private List<ExamScoreEntity> filterVisibleScores(UserEntity user, List<ExamScoreEntity> scores) {
        if (Set.of(RoleType.ADMIN, RoleType.DIRECTOR, RoleType.TEACHER).contains(user.getRoleType())) {
            return scores;
        }
        Set<Long> publishedExamIds = new HashSet<>(gradePublicationRepository.findPublishedExamIds());
        return scores.stream()
                .filter(score -> score.getExam() != null && publishedExamIds.contains(score.getExam().getId()))
                .toList();
    }

    private void logPublication(UserEntity user, top.itfswl.sevendg.entity.ExamEntity exam, boolean published) {
        OperationLogEntity log = new OperationLogEntity();
        log.setOperatorUserId(user.getId());
        log.setOperatorUsername(user.getUsername());
        log.setOperatorDisplayName(user.getDisplayName());
        log.setFeature("GRADE_PUBLISH");
        log.setAction(published ? "发布成绩" : "取消发布成绩");
        log.setStatus("SUCCESS");
        log.setRequestSummary("examId=" + exam.getId() + "；考试=" + exam.getExamName());
        log.setResultSummary(published ? "学生和家长可查看该考试成绩" : "学生和家长不可查看该考试成绩");
        log.setRawLog(log.getRequestSummary() + "\n" + log.getResultSummary());
        log.setDurationMs(0L);
        operationLogRepository.save(log);
    }

    private void ensureGradeNotifyPermission(UserEntity user) {
        if (user.getRoleType() != RoleType.ADMIN
                && user.getRoleType() != RoleType.DIRECTOR
                && user.getRoleType() != RoleType.TEACHER) {
            throw new AccessDeniedException("当前角色不能发布成绩通知");
        }
        if (!FeaturePermission.has(user.getRoleType(), user.getFeaturePermissions(), FeaturePermission.GRADE_NOTIFY)) {
            throw new AccessDeniedException("当前账号未开通成绩通知权限");
        }
    }

    private String normalizeSubjectKey(String subjectKey) {
        String normalized = normalize(subjectKey);
        if (normalized == null) {
            return "total";
        }
        normalized = normalized.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "total", "chinese", "math", "english", "physics", "chemistry", "biology", "history", "politics", "geography" -> normalized;
            default -> throw new IllegalArgumentException("不支持的通知科目");
        };
    }

    private String subjectLabel(String subjectKey) {
        return switch (subjectKey) {
            case "chinese" -> "语文";
            case "math" -> "数学";
            case "english" -> "英语";
            case "physics" -> "物理";
            case "chemistry" -> "化学";
            case "biology" -> "生物";
            case "history" -> "历史";
            case "politics" -> "政治";
            case "geography" -> "地理";
            default -> "总分";
        };
    }

    private String normalizeRecipientScope(String recipientScope) {
        String normalized = normalize(recipientScope);
        if (normalized == null) {
            return "PARENTS";
        }
        normalized = normalized.toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "PARENTS", "STUDENTS", "ALL" -> normalized;
            default -> throw new IllegalArgumentException("不支持的通知对象");
        };
    }

    private BigDecimal subjectScore(ExamScoreEntity score, String subjectKey) {
        return switch (subjectKey) {
            case "chinese" -> score.getChineseScore();
            case "math" -> score.getMathScore();
            case "english" -> score.getEnglishScore();
            case "physics" -> score.getPhysicsScore();
            case "chemistry" -> score.getChemistryScore();
            case "biology" -> score.getBiologyScore();
            case "history" -> score.getHistoryScore();
            case "politics" -> score.getPoliticsScore();
            case "geography" -> score.getGeographyScore();
            default -> totalScore(score);
        };
    }

    private Map<String, Integer> buildSubjectRankLookup(List<ExamScoreEntity> scores, String subjectKey) {
        Map<String, Integer> lookup = new LinkedHashMap<>();
        List<ExamScoreEntity> sortedScores = scores.stream()
                .filter(score -> subjectScore(score, subjectKey) != null)
                .sorted(Comparator
                        .comparing((ExamScoreEntity score) -> subjectScore(score, subjectKey), Comparator.reverseOrder())
                        .thenComparing(this::displayStudentName, ZH_COLLATOR)
                        .thenComparing(this::displayStudentCode))
                .toList();
        BigDecimal previousScore = null;
        int rank = 0;
        for (int index = 0; index < sortedScores.size(); index++) {
            ExamScoreEntity score = sortedScores.get(index);
            BigDecimal currentScore = subjectScore(score, subjectKey);
            if (previousScore == null || currentScore.compareTo(previousScore) != 0) {
                rank = index + 1;
                previousScore = currentScore;
            }
            lookup.put(logicalScoreKey(score), rank);
        }
        return lookup;
    }

    private Map<String, Integer> buildSubjectClassRankLookup(List<ExamScoreEntity> scores, String subjectKey) {
        Map<String, List<ExamScoreEntity>> grouped = new LinkedHashMap<>();
        for (ExamScoreEntity score : scores) {
            if (subjectScore(score, subjectKey) == null) {
                continue;
            }
            String classKey = classRankKey(score);
            grouped.computeIfAbsent(classKey, key -> new ArrayList<>()).add(score);
        }

        Map<String, Integer> lookup = new LinkedHashMap<>();
        grouped.values().forEach(classScores -> lookup.putAll(buildSubjectRankLookup(classScores, subjectKey)));
        return lookup;
    }

    private String classRankKey(ExamScoreEntity score) {
        String classCode = normalizeClassText(displayClassCode(score));
        if (!classCode.isBlank()) {
            return classCode;
        }
        String className = normalizeClassText(displayClassName(score));
        return className.isBlank() ? "UNKNOWN" : className;
    }

    private Map<Long, UserEntity> enabledUsersById() {
        Map<Long, UserEntity> users = new LinkedHashMap<>();
        for (UserEntity user : userRepository.findAll()) {
            if (user.isEnabled()) {
                users.put(user.getId(), user);
            }
        }
        return users;
    }

    private Map<Long, List<UserEntity>> enabledStudentUsersByStudentId(Map<Long, UserEntity> enabledUsersById) {
        Map<Long, List<UserEntity>> usersByStudentId = new LinkedHashMap<>();
        for (UserEntity user : enabledUsersById.values()) {
            if (user.getRoleType() != RoleType.STUDENT || user.getStudentId() == null) {
                continue;
            }
            usersByStudentId.computeIfAbsent(user.getStudentId(), key -> new ArrayList<>()).add(user);
        }
        return usersByStudentId;
    }

    private List<UserEntity> recipientsForScore(ExamScoreEntity score,
                                                String recipientScope,
                                                Map<Long, UserEntity> enabledUsersById,
                                                Map<Long, List<UserEntity>> enabledStudentUsersByStudentId) {
        List<UserEntity> recipients = new ArrayList<>();
        StudentEntity student = score.getStudent();
        if (student == null) {
            return recipients;
        }
        if (("PARENTS".equals(recipientScope) || "ALL".equals(recipientScope)) && student.getParentUserId() != null) {
            UserEntity parent = enabledUsersById.get(student.getParentUserId());
            if (parent != null) {
                recipients.add(parent);
            }
        }
        if ("STUDENTS".equals(recipientScope) || "ALL".equals(recipientScope)) {
            recipients.addAll(enabledStudentUsersByStudentId.getOrDefault(student.getId(), List.of()));
        }
        return recipients.stream()
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.collectingAndThen(
                        java.util.stream.Collectors.toMap(UserEntity::getId, user -> user, (left, right) -> left, LinkedHashMap::new),
                        map -> new ArrayList<>(map.values())
                ));
    }

    private GradeNotificationEntity buildGradeNotification(UserEntity currentUser,
                                                           UserEntity recipient,
                                                           ExamScoreEntity score,
                                                           String subjectKey,
                                                           String subjectLabel,
                                                           String note,
                                                           Map<String, Integer> classRankLookup,
                                                           Map<String, Integer> gradeRankLookup) {
        String logicalKey = logicalScoreKey(score);
        Integer classRank = "total".equals(subjectKey) && score.getClassRank() != null
                ? score.getClassRank()
                : classRankLookup.get(logicalKey);
        Integer gradeRank = "total".equals(subjectKey) && score.getGradeRank() != null
                ? score.getGradeRank()
                : gradeRankLookup.get(logicalKey);
        BigDecimal scoreValue = subjectScore(score, subjectKey);
        String scoreText = "%s %s 分".formatted(subjectLabel, formatScore(scoreValue));
        String rankText = "班级%s / 年级%s".formatted(formatRank(classRank), formatRank(gradeRank));
        String studentName = displayStudentName(score);
        String title = trimForDatabase("%s%s成绩".formatted(studentName, subjectLabel), 128);
        String message = trimForDatabase(
                "%s：%s，%s。%s%s".formatted(
                        normalize(score.getExam().getExamName()),
                        scoreText,
                        rankText,
                        currentUser.getDisplayName() == null ? "" : "发布人：" + currentUser.getDisplayName() + "。",
                        note == null ? "" : "备注：" + note
                ),
                1000
        );

        GradeNotificationEntity notification = new GradeNotificationEntity();
        notification.setExamId(score.getExam().getId());
        notification.setExamScoreId(score.getId());
        notification.setStudentId(score.getStudent().getId());
        notification.setRecipientUserId(recipient.getId());
        notification.setRecipientRole(recipient.getRoleType().name());
        notification.setExamName(score.getExam().getExamName());
        notification.setClassName(displayClassName(score));
        notification.setStudentName(studentName);
        notification.setStudentCode(displayStudentCode(score));
        notification.setSubjectKey(subjectKey);
        notification.setSubjectLabel(subjectLabel);
        notification.setScoreText(scoreText);
        notification.setRankText(rankText);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setMiniProgramStatus("PENDING");
        notification.setCreatedByUserId(currentUser.getId());
        notification.setCreatedByName(currentUser.getDisplayName());
        return notification;
    }

    private GradeDtos.GradeNotificationItem toGradeNotificationItem(GradeNotificationEntity notification) {
        return GradeDtos.GradeNotificationItem.builder()
                .id(notification.getId())
                .recipientUserId(notification.getRecipientUserId())
                .recipientRole(notification.getRecipientRole())
                .examName(notification.getExamName())
                .studentName(notification.getStudentName())
                .studentCode(notification.getStudentCode())
                .className(notification.getClassName())
                .subjectLabel(notification.getSubjectLabel())
                .scoreText(notification.getScoreText())
                .rankText(notification.getRankText())
                .title(notification.getTitle())
                .message(notification.getMessage())
                .miniProgramStatus(notification.getMiniProgramStatus())
                .miniProgramError(notification.getMiniProgramError())
                .createdAt(notification.getCreatedAt())
                .build();
    }

    private OperationLogEntity startGradeNoticeOperationLog(UserEntity currentUser,
                                                            String examName,
                                                            String classCode,
                                                            String subjectLabel,
                                                            String recipientScope,
                                                            String note) {
        OperationLogEntity log = new OperationLogEntity();
        log.setOperatorUserId(currentUser.getId());
        log.setOperatorUsername(currentUser.getUsername());
        log.setOperatorDisplayName(currentUser.getDisplayName());
        log.setFeature("GRADE_NOTIFY");
        log.setAction("发布成绩通知");
        log.setStatus("RUNNING");
        log.setRequestSummary(
                "考试=%s；班级=%s；科目=%s；对象=%s%s".formatted(
                        examName,
                        classCode == null ? "全部班级" : classCode,
                        subjectLabel,
                        recipientScopeLabel(recipientScope),
                        note == null ? "" : "；备注=" + note
                )
        );
        return operationLogRepository.save(log);
    }

    private String gradeNoticeRawLog(List<GradeNotificationEntity> notifications,
                                     int skippedScoreCount,
                                     boolean templateConfigured) {
        StringBuilder builder = new StringBuilder();
        builder.append("微信成绩模板配置：").append(templateConfigured ? "已配置" : "未完整配置").append('\n');
        builder.append("生成通知：").append(notifications.size())
                .append(" 条；无接收账号或重复通知跳过：")
                .append(skippedScoreCount)
                .append(" 名\n");
        for (GradeNotificationEntity notification : notifications) {
            builder.append("#").append(notification.getId())
                    .append(' ')
                    .append(notification.getStudentName())
                    .append(" -> user:")
                    .append(notification.getRecipientUserId())
                    .append(" ")
                    .append(notification.getScoreText())
                    .append(" ")
                    .append(notification.getRankText())
                    .append('\n');
        }
        return builder.toString();
    }

    private String recipientScopeLabel(String recipientScope) {
        return switch (recipientScope) {
            case "STUDENTS" -> "学生";
            case "ALL" -> "家长和学生";
            default -> "家长";
        };
    }

    private String formatScore(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }

    private String formatRank(Integer value) {
        return value == null ? "-" : "第 " + value + " 名";
    }

    private String trimForDatabase(String value, int maxLength) {
        String normalized = value == null ? "" : value.trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private List<ExamScoreEntity> deduplicateScoresByCode(List<ExamScoreEntity> scores) {
        Map<String, ExamScoreEntity> grouped = new LinkedHashMap<>();
        for (ExamScoreEntity score : scores) {
            String key = logicalScoreKey(score);
            ExamScoreEntity current = grouped.get(key);
            if (current == null || compareScoreQuality(score, current) < 0) {
                grouped.put(key, score);
            }
        }
        return grouped.values().stream()
                .sorted(Comparator
                        .comparing((ExamScoreEntity score) -> score.getClassRank(), Comparator.nullsLast(Integer::compareTo))
                        .thenComparing(score -> score.getGradeRank(), Comparator.nullsLast(Integer::compareTo))
                        .thenComparing((ExamScoreEntity score) -> score.getExam().getExamDate(), Comparator.reverseOrder())
                        .thenComparing(this::displayStudentName, ZH_COLLATOR)
                        .thenComparing(this::displayStudentCode))
                .toList();
    }

    private List<ExamScoreEntity> filterScoresByDisplayedClass(List<ExamScoreEntity> scores, String classCode) {
        if (classCode == null || classCode.isBlank()) {
            return scores;
        }
        Set<String> expectedValues = classFilterCandidates(classCode);
        return scores.stream()
                .filter(score -> {
                    String snapshotClass = normalizeClassText(score.getClassNameSnapshot());
                    if (!snapshotClass.isBlank()) {
                        return expectedValues.contains(snapshotClass);
                    }
                    String displayCode = normalizeClassText(displayClassCode(score));
                    String displayName = normalizeClassText(displayClassName(score));
                    return expectedValues.contains(displayCode) || expectedValues.contains(displayName);
                })
                .toList();
    }

    private Set<String> classFilterCandidates(String classCode) {
        String normalized = normalizeClassText(classCode);
        if (normalized.isBlank()) {
            return Set.of();
        }
        Set<String> candidates = new HashSet<>();
        candidates.add(normalized);
        return candidates;
    }

    private String effectiveClassFilter(UserEntity user, String requestedClassCode) {
        if (user.getRoleType() == RoleType.ADMIN || user.getRoleType() == RoleType.DIRECTOR) {
            return requestedClassCode;
        }
        if (user.getRoleType() == RoleType.TEACHER) {
            return classRoomRepository.findById(requiredManagedClassRoomId(user))
                    .map(ClassRoomEntity::getClassCode)
                    .map(this::normalize)
                    .orElseThrow(() -> new AccessDeniedException("当前老师账号未绑定班级"));
        }
        return null;
    }

    private int compareScoreQuality(ExamScoreEntity left, ExamScoreEntity right) {
        Comparator<ExamScoreEntity> comparator = Comparator
                .comparingInt(this::filledFieldCount).reversed()
                .thenComparing(score -> score.getClassRank(), Comparator.nullsLast(Integer::compareTo))
                .thenComparing(this::totalScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(score -> score.getUpdatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(this::displayStudentCode, Comparator.nullsLast(String::compareTo));
        return comparator.compare(left, right);
    }

    private int filledFieldCount(ExamScoreEntity score) {
        int count = 0;
        if (score.getChineseScore() != null) {
            count++;
        }
        if (score.getMathScore() != null) {
            count++;
        }
        if (score.getEnglishScore() != null) {
            count++;
        }
        if (score.getPhysicsScore() != null) {
            count++;
        }
        if (score.getChemistryScore() != null) {
            count++;
        }
        if (score.getBiologyScore() != null) {
            count++;
        }
        if (score.getHistoryScore() != null) {
            count++;
        }
        if (score.getPoliticsScore() != null) {
            count++;
        }
        if (score.getGeographyScore() != null) {
            count++;
        }
        if (totalScore(score) != null) {
            count++;
        }
        if (score.getClassRank() != null) {
            count++;
        }
        if (score.getGradeRank() != null) {
            count++;
        }
        return count;
    }

    private List<ExamScoreEntity> loadScoresForParent(UserEntity user, String examName) {
        List<StudentEntity> boundStudents = new ArrayList<>(studentRepository.findByParentUserId(user.getId()));
        if (boundStudents.isEmpty() && user.getStudentId() != null) {
            boundStudents.add(requiredStudent(user));
        }

        Map<String, ExamScoreEntity> merged = new LinkedHashMap<>();
        Set<Long> seenStudentIds = new HashSet<>();
        for (StudentEntity student : boundStudents) {
            if (student == null || !seenStudentIds.add(student.getId())) {
                continue;
            }
            for (ExamScoreEntity score : loadScoresForLogicalStudent(student, examName)) {
                putBestScore(merged, logicalScoreKey(score), score);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private List<ExamScoreEntity> loadScoresForLogicalStudent(StudentEntity primaryStudent, String examName) {
        Map<String, ExamScoreEntity> merged = new LinkedHashMap<>();
        for (StudentEntity candidate : resolveLogicalStudentCandidates(primaryStudent)) {
            for (ExamScoreEntity score : examScoreRepository.findForStudentId(candidate.getId(), examName)) {
                String key = examKey(score);
                ExamScoreEntity current = merged.get(key);
                if (current == null || compareScoreQuality(score, current) < 0) {
                    merged.put(key, score);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    private List<StudentEntity> resolveLogicalStudentCandidates(StudentEntity primaryStudent) {
        if (primaryStudent == null
                || primaryStudent.getClassRoom() == null
                || normalize(primaryStudent.getStudentName()) == null) {
            return List.of(primaryStudent);
        }

        List<StudentEntity> sameNameStudents = studentRepository.findByClassCodeAndStudentName(
                primaryStudent.getClassRoom().getClassCode(),
                primaryStudent.getStudentName().trim()
        );
        if (sameNameStudents.isEmpty()) {
            return List.of(primaryStudent);
        }

        Map<Long, List<ExamScoreEntity>> scoreMap = new LinkedHashMap<>();
        for (StudentEntity student : sameNameStudents) {
            scoreMap.put(student.getId(), examScoreRepository.findForStudentId(student.getId(), null));
        }

        Set<Long> linkedStudentIds = userRepository.findAll().stream()
                .map(UserEntity::getStudentId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());

        List<StudentEntity> resolved = new ArrayList<>();
        resolved.add(primaryStudent);
        sameNameStudents.stream()
                .filter(student -> !student.getId().equals(primaryStudent.getId()))
                .sorted(Comparator
                        .comparing((StudentEntity student) -> linkedStudentIds.contains(student.getId()))
                        .thenComparing(StudentEntity::getId))
                .filter(candidate -> isSafeAliasCandidate(primaryStudent, candidate, scoreMap, linkedStudentIds))
                .forEach(resolved::add);
        return resolved;
    }

    private boolean isSafeAliasCandidate(StudentEntity primaryStudent,
                                         StudentEntity candidate,
                                         Map<Long, List<ExamScoreEntity>> scoreMap,
                                         Set<Long> linkedStudentIds) {
        if (candidate == null || candidate.getId().equals(primaryStudent.getId())) {
            return false;
        }
        if (linkedStudentIds.contains(candidate.getId())) {
            return false;
        }

        Map<String, ExamScoreEntity> primaryScores = indexScoresByExamKey(scoreMap.get(primaryStudent.getId()));
        Map<String, ExamScoreEntity> candidateScores = indexScoresByExamKey(scoreMap.get(candidate.getId()));
        if (candidateScores.isEmpty()) {
            return false;
        }

        Set<String> overlappingExamKeys = new HashSet<>(primaryScores.keySet());
        overlappingExamKeys.retainAll(candidateScores.keySet());
        if (overlappingExamKeys.isEmpty()) {
            return true;
        }

        for (String examKey : overlappingExamKeys) {
            if (!sameExamResult(primaryScores.get(examKey), candidateScores.get(examKey))) {
                return false;
            }
        }
        return true;
    }

    private Map<String, ExamScoreEntity> indexScoresByExamKey(List<ExamScoreEntity> scores) {
        Map<String, ExamScoreEntity> indexed = new LinkedHashMap<>();
        if (scores == null) {
            return indexed;
        }
        for (ExamScoreEntity score : scores) {
            putBestScore(indexed, examKey(score), score);
        }
        return indexed;
    }

    private boolean sameExamResult(ExamScoreEntity left, ExamScoreEntity right) {
        if (left == null || right == null) {
            return false;
        }
        boolean sameTotal = sameDecimal(totalScore(left), totalScore(right));
        boolean sameClassRank = Objects.equals(left.getClassRank(), right.getClassRank());
        boolean sameGradeRank = Objects.equals(left.getGradeRank(), right.getGradeRank());
        return sameTotal || (sameClassRank && sameGradeRank && left.getClassRank() != null && left.getGradeRank() != null);
    }

    private boolean sameDecimal(java.math.BigDecimal left, java.math.BigDecimal right) {
        if (left == null || right == null) {
            return left == null && right == null;
        }
        return left.compareTo(right) == 0;
    }

    private <K> void putBestScore(Map<K, ExamScoreEntity> target, K key, ExamScoreEntity candidate) {
        ExamScoreEntity current = target.get(key);
        if (current == null || compareScoreQuality(candidate, current) < 0) {
            target.put(key, candidate);
        }
    }

    private String logicalScoreKey(ExamScoreEntity score) {
        String studentCode = displayStudentCode(score);
        String studentKey = studentCode.isBlank() && score != null && score.getStudent() != null
                ? "student-id-" + score.getStudent().getId()
                : studentCode;
        return "%s|%s".formatted(examKey(score), studentKey);
    }

    private String examKey(ExamScoreEntity score) {
        String examName = score == null || score.getExam() == null ? "" : normalize(score.getExam().getExamName());
        String examDate = score == null || score.getExam() == null || score.getExam().getExamDate() == null
                ? ""
                : score.getExam().getExamDate().toString();
        Long examId = score == null || score.getExam() == null ? null : score.getExam().getId();
        return "%s|%s|%s".formatted(examId, examDate, examName);
    }

    private String normalizeCode(String value) {
        return value == null ? "" : value.trim();
    }

    private String displayStudentCode(ExamScoreEntity score) {
        if (score == null) {
            return "";
        }
        if (score.getStudentCodeSnapshot() != null && !score.getStudentCodeSnapshot().isBlank()) {
            return score.getStudentCodeSnapshot().trim();
        }
        return score.getStudent() == null ? "" : normalizeCode(score.getStudent().getStudentCode());
    }

    private String displayStudentName(ExamScoreEntity score) {
        if (score == null) {
            return "";
        }
        if (score.getStudentNameSnapshot() != null && !score.getStudentNameSnapshot().isBlank()) {
            return score.getStudentNameSnapshot().trim();
        }
        return score.getStudent() == null || score.getStudent().getStudentName() == null
                ? ""
                : score.getStudent().getStudentName().trim();
    }

    private String displayClassName(ExamScoreEntity score) {
        if (score == null) {
            return "";
        }
        if (score.getClassNameSnapshot() != null && !score.getClassNameSnapshot().isBlank()) {
            return score.getClassNameSnapshot().trim();
        }
        return score.getStudent() == null
                || score.getStudent().getClassRoom() == null
                || score.getStudent().getClassRoom().getClassName() == null
                ? ""
                : score.getStudent().getClassRoom().getClassName().trim();
    }

    private String displayClassCode(ExamScoreEntity score) {
        if (score == null || score.getStudent() == null || score.getStudent().getClassRoom() == null) {
            return "";
        }
        String classCode = score.getStudent().getClassRoom().getClassCode();
        return classCode == null ? "" : classCode.trim();
    }

    private String normalizeClassText(String value) {
        return value == null
                ? ""
                : value.trim()
                .replace("班", "")
                .replaceAll("[^\\p{IsHan}A-Za-z0-9]", "")
                .toUpperCase(Locale.ROOT);
    }

    private java.math.BigDecimal totalScore(ExamScoreEntity score) {
        return ScoreUtils.calculateTotalScore(score);
    }

    private UserEntity loadUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
    }

    private Long requiredStudentId(UserEntity user) {
        if (user.getStudentId() == null) {
            throw new AccessDeniedException("当前学生账号未绑定学生档案");
        }
        return user.getStudentId();
    }

    private StudentEntity requiredStudent(UserEntity user) {
        return studentRepository.findWithClassRoomById(requiredStudentId(user))
                .orElseThrow(() -> new AccessDeniedException("当前学生账号未绑定学生档案"));
    }

    private Long requiredManagedClassRoomId(UserEntity user) {
        if (user.getManagedClassRoomId() == null) {
            throw new AccessDeniedException("当前老师账号未绑定班级");
        }
        return user.getManagedClassRoomId();
    }

    private StudentEntity resolveTrendPrimaryStudent(UserEntity user, StudentEntity requestedStudent) {
        return switch (user.getRoleType()) {
            case ADMIN, DIRECTOR -> requestedStudent;
            case TEACHER -> {
                validateStudentAccess(user, requestedStudent);
                yield requestedStudent;
            }
            case STUDENT -> {
                StudentEntity primaryStudent = requiredStudent(user);
                if (!isSameLogicalStudent(primaryStudent, requestedStudent)) {
                    throw new AccessDeniedException("学生只能查看自己的成绩");
                }
                yield primaryStudent;
            }
            case PARENT -> {
                List<StudentEntity> boundStudents = studentRepository.findByParentUserId(user.getId());
                StudentEntity primaryStudent = boundStudents.stream()
                        .filter(student -> isSameLogicalStudent(student, requestedStudent))
                        .findFirst()
                        .orElseThrow(() -> new AccessDeniedException("家长只能查看自己绑定学生的成绩"));
                yield primaryStudent;
            }
        };
    }

    private boolean isSameLogicalStudent(StudentEntity primaryStudent, StudentEntity requestedStudent) {
        if (primaryStudent == null || requestedStudent == null) {
            return false;
        }
        if (primaryStudent.getId().equals(requestedStudent.getId())) {
            return true;
        }
        return resolveLogicalStudentCandidates(primaryStudent).stream()
                .anyMatch(student -> student.getId().equals(requestedStudent.getId()));
    }

    private void validateStudentAccess(UserEntity user, StudentEntity targetStudent) {
        if (user.getRoleType() == RoleType.ADMIN || user.getRoleType() == RoleType.DIRECTOR) {
            return;
        }
        if (user.getRoleType() == RoleType.TEACHER) {
            if (!Objects.equals(requiredManagedClassRoomId(user), targetStudent.getClassRoom().getId())) {
                throw new AccessDeniedException("无权查看该学生成绩");
            }
            return;
        }
        if (user.getRoleType() == RoleType.STUDENT) {
            if (!targetStudent.getId().equals(requiredStudentId(user))) {
                throw new AccessDeniedException("学生只能查看自己的成绩");
            }
            return;
        }
        if (user.getRoleType() == RoleType.PARENT && !user.getId().equals(targetStudent.getParentUserId())) {
            throw new AccessDeniedException("家长只能查看自己绑定学生的成绩");
        }
    }
}
