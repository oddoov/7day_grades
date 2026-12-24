package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.config.SevenDayProperties;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.ExamEntity;
import top.itfswl.sevendg.entity.ExamScoreEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.ExamRepository;
import top.itfswl.sevendg.repository.ExamScoreRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.util.ScoreUtils;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import top.itfswl.sevendg.service.impl.SevenDayRoutes.Session;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class SevenDaySyncService {

    private static final Pattern DATE_PATTERN = Pattern.compile("(20\\d{2})(\\d{2})(\\d{2})");
    private static final Pattern CLASS_RANGE_PATTERN = Pattern.compile("^(MJ)?(\\d{4})\\s*(?:-|~|至|到)\\s*(?:MJ)?(\\d{4})$");
    private static final Pattern INTEGER_VALUE_PATTERN = Pattern.compile("-?\\d+");
    private static final Pattern DECIMAL_VALUE_PATTERN = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final List<String> SUBJECTS = List.of("总分", "语文", "数学", "英语", "物理", "化学", "生物", "历史", "政治", "地理");
    private static final String BROWSER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
            + " (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 Edg/128.0.0.0";
    private static final List<String> STANDARD_CLASS_CODES = buildClassCodeRange("", 2501, 2517);
    private static final List<String> EXTENDED_CLASS_CODES = buildClassCodeRange("MJ", 2501, 2505);
    private static final int VISION_IMAGE_MAX_EDGE = 1600;
    private static final float VISION_IMAGE_JPEG_QUALITY = 0.72f;
    private static final int SCORE_PAGE_SIZE = 10;

    private final SevenDayProperties sevenDayProperties;
    private final ExamRepository examRepository;
    private final ExamScoreRepository examScoreRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;
    private final ObjectMapper objectMapper;
    private final SevenDayHttpTransport httpTransport;
    private final SevenDayRoutes routes;
    private final SyncRouteHealth routeHealth;

    private static List<String> buildClassCodeRange(String prefix, int start, int end) {
        List<String> codes = new ArrayList<>();
        for (int code = start; code <= end; code++) {
            codes.add(prefix + code);
        }
        return codes;
    }

    public SettingDtos.SevenDayStatusResponse status() {
        return SettingDtos.SevenDayStatusResponse.builder()
                .configured(isConfigured())
                .baseUrl(sevenDayProperties.getBaseUrl())
                .userCodeMasked(mask(sevenDayProperties.getUserCode()))
                .schoolCode(sevenDayProperties.getSchoolCode())
                .grade(sevenDayProperties.getGrade())
                .questionScoreOrgCodes(List.copyOf(sevenDayProperties.getQuestionScoreOrgCodes()))
                .build();
    }

    public SettingDtos.SevenDaySyncResponse sync(SettingDtos.SevenDaySyncRequest request) {
        return sync(request, ignored -> {});
    }

    public SettingDtos.SevenDaySyncResponse sync(SettingDtos.SevenDaySyncRequest request, java.util.function.Consumer<String> progress) {
        SettingDtos.SevenDaySyncRequest safeRequest = request == null
                ? new SettingDtos.SevenDaySyncRequest()
                : request;
        List<String> rawLog = new ProgressLog(progress);
        String requestedClassCode = normalizeClassCode(safeRequest.getClassCode());
        int recentExamCount = normalizeExamCount(safeRequest.getRecentExamCount());
        boolean includeUnpublished = includeUnpublished(safeRequest);
        boolean includeQuestionScores = includeQuestionScores(safeRequest);
        List<String> questionScoreSubjects = includeQuestionScores
                ? selectedQuestionScoreSubjects(safeRequest)
                : List.of();
        addRawLog(rawLog, "开始同步七天成绩: classCode=" + displayValue(requestedClassCode)
                + ", recentExamCount=" + recentExamCount
                + ", includeUnpublished=" + includeUnpublished
                + ", includeQuestionScores=" + includeQuestionScores
                + ", questionScoreSubjects=" + String.join(",", questionScoreSubjects));

        if (!isConfigured()) {
            addRawLog(rawLog, "七天账号配置未完成，跳过同步。");
            return SettingDtos.SevenDaySyncResponse.builder()
                    .configured(false)
                    .message("七天账号配置未完成，请先在后端 .env / application.yml 中配置账号、密码和学校代码。")
                    .classCode(requestedClassCode)
                    .requestedExamCount(recentExamCount)
                    .syncedExamCount(0)
                    .upsertedScoreCount(0)
                    .examNames(List.of())
                    .includeUnpublished(includeUnpublished)
                    .includeQuestionScores(includeQuestionScores)
                    .questionScoreSubjects(questionScoreSubjects)
                    .discoveredExamCount(0)
                    .rawLog(joinRawLog(rawLog))
                    .build();
        }

        List<String> localClassCodes = normalizeClassCodes(requestedClassCode);
        List<String> remoteClassCodes = mapRemoteClassCodes(localClassCodes);
        if (remoteClassCodes.isEmpty()) {
            remoteClassCodes = allConfiguredRemoteClassCodes();
        }
        String singleLocalClassCode = localClassCodes.size() == 1 ? localClassCodes.get(0) : "";
        addRawLog(rawLog, "七天实际年级配置: " + displayValue(sevenDayProperties.getGrade()));
        addRawLog(rawLog, "本地班级映射: " + (localClassCodes.isEmpty() ? "全部班级" : String.join(", ", localClassCodes)));
        addRawLog(rawLog, "七天班级参数: " + (remoteClassCodes.isEmpty() ? "全部班级" : String.join(", ", remoteClassCodes)));

        List<JsonNode> exams = List.of();
        int upsertedScoreCount = 0;
        List<String> syncedExamNames = new ArrayList<>();
        String routeLabel = "";
        try {
            Session client = routeHealth.beforeLogin(line -> addRawLog(rawLog, line));
            routeLabel = "（线路：" + client.name() + "）";
            addRawLog(rawLog, "七天线路: " + client.name());

            String token;
            try {
                token = login(client);
            } catch (IOException failure) {
                String diagnosis = routeHealth.afterLoginFailure(client, failure, line -> addRawLog(rawLog, line));
                throw new IOException(failure.getMessage() + diagnosis, failure);
            }
            addRawLog(rawLog, "七天登录成功，token 已获取。");
            enterSchool(client, token);
            addRawLog(rawLog, "已进入学校: " + sevenDayProperties.getSchoolCode());
            List<String> syncGrades = syncGradeCodes(localClassCodes);
            addRawLog(rawLog, "本次同步年级参数: " + String.join(",", syncGrades));
            exams = fetchExams(client, token, recentExamCount, includeUnpublished, syncGrades, rawLog);
            addRawLog(rawLog, "考试列表拉取完成，候选考试 " + exams.size() + " 场。");

            for (JsonNode examNode : exams) {
                if (syncedExamNames.size() >= recentExamCount) break;
                String examGuid = text(examNode, "Guid");
                String examName = text(examNode, "Name");
                if (examGuid.isBlank() || examName.isBlank()) {
                    addRawLog(rawLog, "跳过考试: 缺少 Guid 或 Name。");
                    continue;
                }
                addRawLog(rawLog, "开始处理考试: " + examName + " (" + examGuid + ")");

                addRawLog(rawLog, "模板同步状态: " + safeTemplateSyncStatus(client, token, examGuid));

                String ruleGuid = fetchRuleGuid(client, token, examGuid);
                if (ruleGuid.isBlank()) {
                    addRawLog(rawLog, "跳过考试: " + examName + "，未找到成绩规则。");
                    continue;
                }
                addRawLog(rawLog, "成绩规则: " + ruleGuid);

                List<String> examClassCodes = fetchExamClassCodes(client, token, examGuid, ruleGuid, rawLog);
                List<String> effectiveClassCodes = examClassCodes.isEmpty()
                        ? remoteClassCodes
                        : restrictClassCodesToExam(examClassCodes, remoteClassCodes);
                if (effectiveClassCodes.isEmpty() && !remoteClassCodes.isEmpty()) {
                    effectiveClassCodes = remoteClassCodes;
                }
                addRawLog(rawLog, "本场考试班级参数: "
                        + (effectiveClassCodes.isEmpty() ? "全部班级" : String.join(", ", effectiveClassCodes)));

                Map<String, ScoreDraft> drafts = new LinkedHashMap<>();
                List<String> syncSubjects = includeQuestionScores
                        ? new ArrayList<>(List.of("总分"))
                        : List.of("总分");
                if (includeQuestionScores) {
                    syncSubjects.addAll(questionScoreSubjects);
                }
                if (!includeQuestionScores) {
                    addRawLog(rawLog, "已关闭小题分拉取，本场只同步总分和排名。");
                }
                for (String subject : syncSubjects) {
                    List<JsonNode> items = fetchScoreItemsBySubject(client, token, examGuid, ruleGuid, subject, effectiveClassCodes, rawLog);
                    if (items.isEmpty() && !examClassCodes.isEmpty()
                            && !sameValues(effectiveClassCodes, examClassCodes)) {
                        addRawLog(rawLog, "  " + subject + " 按选定班级无数据，使用本场考试全部班级ID重试。");
                        List<JsonNode> allExamClassItems = fetchScoreItemsBySubject(
                                client, token, examGuid, ruleGuid, subject, examClassCodes, rawLog);
                        items = filterScoreItemsByClass(allExamClassItems, effectiveClassCodes);
                        addRawLog(rawLog, "  " + subject + " 全部班级重试返回 " + allExamClassItems.size()
                                + " 行，按选定班级过滤后 " + items.size() + " 行。");
                    }
                    if (items.isEmpty() && !effectiveClassCodes.isEmpty()) {
                        addRawLog(rawLog, "  " + subject + " 按班级ID无数据，使用 Classes=[] 重试。");
                        items = fetchScoreItemsBySubject(client, token, examGuid, ruleGuid, subject, List.of(), rawLog);
                        if (!localClassCodes.isEmpty()) {
                            items = filterScoreItemsByClass(items, effectiveClassCodes);
                        }
                        addRawLog(rawLog, "  " + subject + " Classes=[] 重试后有效 " + items.size() + " 行。");
                    }
                    mergeItems(drafts, items, subject);
                    if (!items.isEmpty()) {
                        addRawLog(rawLog, "  " + subject + " 返回 " + items.size() + " 行。");
                    }
                }

                if (drafts.isEmpty()) {
                    addRawLog(rawLog, "跳过考试: " + examName + "，成绩接口未返回任何学生成绩行。");
                    continue;
                }

                ExamEntity exam = upsertExam(examNode, examGuid, examName);
                Map<Long, ExamScoreEntity> scoresByStudentId = new LinkedHashMap<>();
                for (ExamScoreEntity existingScore : examScoreRepository.findByExamId(exam.getId())) {
                    if (existingScore.getStudent() != null && existingScore.getStudent().getId() != null) {
                        scoresByStudentId.put(existingScore.getStudent().getId(), existingScore);
                    }
                }
                int examUpsertedScoreCount = 0;
                for (ScoreDraft draft : drafts.values()) {
                    applyFallbackTotalScore(draft);
                    ClassRoomEntity classRoom = ensureClassRoomForDraft(singleLocalClassCode, draft);
                    StudentEntity student = ensureStudent(classRoom, draft);
                    Optional<ExamScoreEntity> scoreByStudent = student.getId() == null
                            ? Optional.empty()
                            : Optional.ofNullable(scoresByStudentId.get(student.getId()))
                            .or(() -> findScoreByExamAndStudent(exam, student));
                    Optional<ExamScoreEntity> scoreByCode = blank(draft.studentCode)
                            ? Optional.empty()
                            : examScoreRepository.findByExamIdAndStudentCode(exam.getId(), draft.studentCode);
                    boolean codeScoreBelongsToStudent = scoreByCode
                            .map(score -> scoreBelongsToStudent(score, student))
                            .orElse(false);
                    if (scoreByStudent.isPresent()
                            && scoreByCode.isPresent()
                            && !scoreByStudent.get().getId().equals(scoreByCode.get().getId())) {
                        addRawLog(rawLog, "  发现重复成绩行: " + examName
                                + " / " + student.getStudentName()
                                + " / " + draft.studentCode
                                + "，优先更新已绑定学生的成绩记录，旧考号记录暂不改绑。");
                    } else if (scoreByStudent.isEmpty() && scoreByCode.isPresent() && !codeScoreBelongsToStudent) {
                        addRawLog(rawLog, "  发现旧考号成绩行: " + examName
                                + " / " + student.getStudentName()
                                + " / " + draft.studentCode
                                + "，该行属于其他学生，本次不改绑，改为按当前学生创建成绩记录。");
                    }
                    ExamScoreEntity score = scoreByStudent
                            .or(() -> codeScoreBelongsToStudent ? scoreByCode : Optional.empty())
                            .orElseGet(ExamScoreEntity::new);
                    if (score.getId() != null && !shouldReplaceScore(score, draft) && !fillsMissingScore(score, draft)) {
                        continue;
                    }
                    score.setExam(exam);
                    score.setStudent(student);
                    score.setStudentCodeSnapshot(draft.studentCode);
                    score.setStudentNameSnapshot(blank(draft.studentName) ? student.getStudentName() : draft.studentName);
                    score.setClassNameSnapshot(blank(draft.className) ? classRoom.getClassName() : draft.className);
                    score.setChineseScore(firstNonNull(draft.chineseScore, score.getChineseScore()));
                    score.setMathScore(firstNonNull(draft.mathScore, score.getMathScore()));
                    score.setEnglishScore(firstNonNull(draft.englishScore, score.getEnglishScore()));
                    score.setPhysicsScore(firstNonNull(draft.physicsScore, score.getPhysicsScore()));
                    score.setChemistryScore(firstNonNull(draft.chemistryScore, score.getChemistryScore()));
                    score.setBiologyScore(firstNonNull(draft.biologyScore, score.getBiologyScore()));
                    score.setHistoryScore(firstNonNull(draft.historyScore, score.getHistoryScore()));
                    score.setPoliticsScore(firstNonNull(draft.politicsScore, score.getPoliticsScore()));
                    score.setGeographyScore(firstNonNull(draft.geographyScore, score.getGeographyScore()));
                    score.setTotalScore(firstNonNull(draft.totalScore, score.getTotalScore()));
                    score.setClassRank(firstNonNull(draft.classRank, score.getClassRank()));
                    score.setGradeRank(firstNonNull(draft.gradeRank, score.getGradeRank()));
                    ExamScoreEntity savedScore = saveScoreRecoveringDuplicate(exam, student, score, rawLog);
                    if (savedScore.getStudent() != null && savedScore.getStudent().getId() != null) {
                        scoresByStudentId.put(savedScore.getStudent().getId(), savedScore);
                    }
                    upsertedScoreCount++;
                    examUpsertedScoreCount++;
                }

                syncedExamNames.add(examName);
                addRawLog(rawLog, "考试完成: " + examName + "，有效学生 " + drafts.size()
                        + " 人，写入/更新 " + examUpsertedScoreCount + " 条。");
            }
            addRawLog(rawLog, "同步完成: 成功同步 " + syncedExamNames.size()
                    + " 场，写入/更新 " + upsertedScoreCount + " 条成绩。");

            return SettingDtos.SevenDaySyncResponse.builder()
                    .configured(true)
                    .message(includeQuestionScores ? "同步完成" : "同步完成（未拉取小题分）")
                    .classCode(requestedClassCode)
                    .requestedExamCount(recentExamCount)
                    .syncedExamCount(syncedExamNames.size())
                    .upsertedScoreCount(upsertedScoreCount)
                    .examNames(syncedExamNames)
                    .includeUnpublished(includeUnpublished)
                    .includeQuestionScores(includeQuestionScores)
                    .questionScoreSubjects(questionScoreSubjects)
                    .discoveredExamCount(exams.size())
                    .rawLog(joinRawLog(rawLog))
                    .build();
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            addRawLog(rawLog, "同步失败: " + ex.getMessage());
            return SettingDtos.SevenDaySyncResponse.builder()
                    .configured(true)
                    .message("同步失败" + routeLabel + ": " + ex.getMessage())
                    .classCode(requestedClassCode)
                    .requestedExamCount(recentExamCount)
                    .syncedExamCount(syncedExamNames.size())
                    .upsertedScoreCount(upsertedScoreCount)
                    .examNames(syncedExamNames)
                    .includeUnpublished(includeUnpublished)
                    .includeQuestionScores(includeQuestionScores)
                    .questionScoreSubjects(questionScoreSubjects)
                    .discoveredExamCount(exams.size())
                    .rawLog(joinRawLog(rawLog))
                    .build();
        }
    }

    public SettingDtos.SevenDayQuestionScoreResponse queryQuestionScores(SettingDtos.SevenDayQuestionScoreRequest request) {
        SettingDtos.SevenDayQuestionScoreRequest safeRequest = request == null
                ? new SettingDtos.SevenDayQuestionScoreRequest()
                : request;
        if (!isConfigured()) {
            return SettingDtos.SevenDayQuestionScoreResponse.builder()
                    .configured(false)
                    .message("七天账号配置未完成，请先在后端 .env / application.yml 中配置账号、密码和学校代码。")
                    .rows(List.of())
                    .rowCount(0)
                    .build();
        }
        String requestedExamName = normalizeValue(safeRequest.getExamName());
        String requestedStudentName = normalizeValue(safeRequest.getStudentName());
        String requestedStudentNameOrCode = normalizeValue(safeRequest.getStudentNameOrCode());
        if (blank(requestedStudentNameOrCode)) {
            requestedStudentNameOrCode = requestedStudentName;
        }
        if (blank(requestedExamName) && blank(safeRequest.getExamGuid())) {
            return SettingDtos.SevenDayQuestionScoreResponse.builder()
                    .configured(true)
                    .message("请填写考试名称后再查询小题分。")
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .rows(List.of())
                    .rowCount(0)
                    .build();
        }

        String localClassCode = normalizeClassCode(safeRequest.getClassCode());
        List<String> orgCodes = normalizeOrgCodes(safeRequest.getOrgCodes(), localClassCode);
        int pageIndex = normalizePageIndex(safeRequest.getPageIndex());
        int pageSize = normalizePageSize(safeRequest.getPageSize());
        String km = blank(safeRequest.getKm()) ? "语文" : safeRequest.getKm().trim();

        try {
            Session client = routes.open();
            String token = login(client);
            enterSchool(client, token);
            fillQuestionScoreRequest(client, token, safeRequest, requestedExamName);
            if (blank(safeRequest.getExamGuid()) || blank(safeRequest.getRuleGuid())) {
                return SettingDtos.SevenDayQuestionScoreResponse.builder()
                        .configured(true)
                        .message("未能定位七天考试或规则，请确认考试名称是否完整。")
                        .examName(requestedExamName)
                        .studentName(requestedStudentName)
                        .classCode(localClassCode)
                        .orgCodes(orgCodes)
                        .km(km)
                        .pageIndex(pageIndex)
                        .pageSize(pageSize)
                        .rowCount(0)
                        .rows(List.of())
                        .build();
            }
            QuestionScoreQueryResult queryResult = fetchQuestionScoreRows(client, token, safeRequest, orgCodes, km, pageIndex, pageSize, requestedStudentNameOrCode);
            List<Map<String, Object>> rows = queryResult.rows();
            JsonNode response = queryResult.raw();
            Integer total = queryResult.total();
            SettingDtos.SmallQuestionRateAnalysis rateAnalysis = safeFetchSmallQuestionRateAnalysis(client, token, safeRequest, orgCodes, km, localClassCode);
            String resultMessage = rows.isEmpty()
                    ? "本场考试暂无" + km + "小题分数据"
                    : "查询完成";
            return SettingDtos.SevenDayQuestionScoreResponse.builder()
                    .configured(true)
                    .message(resultMessage)
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .examRuCode(safeRequest.getExamRuCode())
                    .examGuid(safeRequest.getExamGuid())
                    .ruleGuid(safeRequest.getRuleGuid())
                    .classCode(localClassCode)
                    .orgCodes(orgCodes)
                    .km(km)
                    .pageIndex(pageIndex)
                    .pageSize(pageSize)
                    .rowCount(rows.size())
                    .total(total)
                    .rows(rows)
                    .rateAnalysis(rows.isEmpty() ? null : rateAnalysis)
                    .raw(response)
                    .build();
        } catch (Exception ex) {
            return SettingDtos.SevenDayQuestionScoreResponse.builder()
                    .configured(true)
                    .message("小题分查询失败: " + ex.getMessage())
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .examRuCode(safeRequest.getExamRuCode())
                    .examGuid(safeRequest.getExamGuid())
                    .ruleGuid(safeRequest.getRuleGuid())
                    .classCode(localClassCode)
                    .orgCodes(orgCodes)
                    .km(km)
                    .pageIndex(pageIndex)
                    .pageSize(pageSize)
                    .rowCount(0)
                    .rows(List.of())
                    .build();
        }
    }

    public List<String> studentPaperImages(String examName,
                                           String examRuCode,
                                           String examGuid,
                                           String studentCode,
                                           String km) {
        if (!isConfigured() || blank(studentCode)) {
            return List.of();
        }
        SettingDtos.SevenDayQuestionScoreRequest request = new SettingDtos.SevenDayQuestionScoreRequest();
        request.setExamName(examName);
        request.setExamRuCode(examRuCode);
        request.setExamGuid(examGuid);
        try {
            Session client = routes.open();
            String token = login(client);
            enterSchool(client, token);
            fillQuestionScoreRequest(client, token, request, normalizeValue(examName));
            if (blank(request.getExamGuid())) {
                return List.of();
            }
            JsonNode response = fetchStudentPaperImages(
                    client,
                    token,
                    blank(request.getExamRuCode()) ? sevenDayProperties.getSchoolCode() : request.getExamRuCode(),
                    request.getExamGuid(),
                    studentCode,
                    blank(km) ? "语文" : km.trim(),
                    request.getGuid()
            );
            JsonNode papers = response.path("data").path("Papers");
            if (!papers.isArray()) {
                return List.of();
            }
            List<String> urls = new ArrayList<>();
            papers.forEach(item -> {
                if (item.isTextual() && !item.asText("").isBlank()) {
                    urls.add(item.asText());
                }
            });
            return urls;
        } catch (Exception ex) {
            return List.of();
        }
    }

    public SettingDtos.SevenDayPaperQueryResponse queryStudentPaperImages(SettingDtos.SevenDayPaperQueryRequest request) {
        SettingDtos.SevenDayPaperQueryRequest safeRequest = request == null
                ? new SettingDtos.SevenDayPaperQueryRequest()
                : request;
        String requestedExamName = normalizeValue(safeRequest.getExamName());
        String requestedStudentName = normalizeValue(safeRequest.getStudentName());
        String requestedStudentNameOrCode = normalizeValue(safeRequest.getStudentNameOrCode());
        String hintedStudentCode = normalizeValue(safeRequest.getStudentCode());
        String localClassCode = normalizeClassCode(safeRequest.getClassCode());
        String km = blank(safeRequest.getKm()) ? "语文" : safeRequest.getKm().trim();
        List<String> orgCodes = normalizeOrgCodes(safeRequest.getOrgCodes(), localClassCode);

        if (!isConfigured()) {
            return SettingDtos.SevenDayPaperQueryResponse.builder()
                    .configured(false)
                    .message("七天账号配置未完成，请先在后端 .env / application.yml 中配置账号、密码和学校代码。")
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .studentCode(hintedStudentCode)
                    .classCode(localClassCode)
                    .km(km)
                    .imageUrls(List.of())
                    .build();
        }
        if (blank(requestedExamName) && blank(safeRequest.getExamGuid())) {
            return SettingDtos.SevenDayPaperQueryResponse.builder()
                    .configured(true)
                    .message("请先选择考试后再查询答题卡。")
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .studentCode(hintedStudentCode)
                    .classCode(localClassCode)
                    .km(km)
                    .imageUrls(List.of())
                    .build();
        }
        if (blank(requestedStudentName) && blank(hintedStudentCode)) {
            return SettingDtos.SevenDayPaperQueryResponse.builder()
                    .configured(true)
                    .message("请先填写姓名，或从本场小题分名单点击答题卡。")
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .studentCode(hintedStudentCode)
                    .classCode(localClassCode)
                    .km(km)
                    .imageUrls(List.of())
                    .build();
        }

        SettingDtos.SevenDayQuestionScoreRequest scoreRequest = new SettingDtos.SevenDayQuestionScoreRequest();
        scoreRequest.setExamName(requestedExamName);
        scoreRequest.setStudentName(requestedStudentName);
        scoreRequest.setStudentNameOrCode(blank(requestedStudentNameOrCode)
                ? (blank(hintedStudentCode) ? requestedStudentName : hintedStudentCode)
                : requestedStudentNameOrCode);
        scoreRequest.setExamRuCode(safeRequest.getExamRuCode());
        scoreRequest.setExamGuid(safeRequest.getExamGuid());
        scoreRequest.setRuleGuid(safeRequest.getRuleGuid());
        scoreRequest.setClassCode(localClassCode);
        scoreRequest.setOrgCodes(orgCodes);
        scoreRequest.setKm(km);
        scoreRequest.setStartTime(safeRequest.getStartTime());
        scoreRequest.setEndTime(safeRequest.getEndTime());
        scoreRequest.setPageIndex(1);
        scoreRequest.setPageSize(100);

        try {
            Session client = routes.open();
            String token = login(client);
            enterSchool(client, token);
            fillQuestionScoreRequest(client, token, scoreRequest, requestedExamName);
            if (blank(scoreRequest.getExamGuid()) || blank(scoreRequest.getRuleGuid())) {
                return SettingDtos.SevenDayPaperQueryResponse.builder()
                        .configured(true)
                        .message("未能定位七天考试或规则，请确认考试名称是否完整。")
                        .examName(requestedExamName)
                        .studentName(requestedStudentName)
                        .studentCode(hintedStudentCode)
                        .classCode(localClassCode)
                        .km(km)
                        .examRuCode(normalizeValue(scoreRequest.getExamRuCode()))
                        .examGuid(normalizeValue(scoreRequest.getExamGuid()))
                        .ruleGuid(normalizeValue(scoreRequest.getRuleGuid()))
                        .imageUrls(List.of())
                        .build();
            }

            StudentPaperResolution resolution = resolvePaperStudentCode(
                    client,
                    token,
                    scoreRequest,
                    orgCodes,
                    km,
                    requestedStudentName,
                    hintedStudentCode,
                    localClassCode
            );
            if (blank(resolution.studentCode())) {
                return SettingDtos.SevenDayPaperQueryResponse.builder()
                        .configured(true)
                        .message("未在该场考试中匹配到学生，请确认姓名、班级和科目；不要使用其它考试的考号。")
                        .examName(normalizeValue(scoreRequest.getExamName()))
                        .studentName(requestedStudentName)
                        .studentCode(hintedStudentCode)
                        .classCode(localClassCode)
                        .km(km)
                        .examRuCode(normalizeValue(scoreRequest.getExamRuCode()))
                        .examGuid(normalizeValue(scoreRequest.getExamGuid()))
                        .ruleGuid(normalizeValue(scoreRequest.getRuleGuid()))
                        .imageUrls(List.of())
                        .build();
            }

            JsonNode response = fetchStudentPaperImages(
                    client,
                    token,
                    blank(scoreRequest.getExamRuCode()) ? sevenDayProperties.getSchoolCode() : scoreRequest.getExamRuCode(),
                    scoreRequest.getExamGuid(),
                    resolution.studentCode(),
                    km,
                    scoreRequest.getGuid()
            );
            List<String> imageUrls = extractPaperImageUrls(response);
            String resolvedStudentName = blank(resolution.studentName()) ? requestedStudentName : resolution.studentName();
            return SettingDtos.SevenDayPaperQueryResponse.builder()
                    .configured(true)
                    .message(imageUrls.isEmpty() ? "已定位本场考号，但七天未返回该学生该科答题卡图片" : "查询完成")
                    .examName(normalizeValue(scoreRequest.getExamName()))
                    .studentName(resolvedStudentName)
                    .studentCode(resolution.studentCode())
                    .resolvedStudentCode(resolution.studentCode())
                    .classCode(localClassCode)
                    .km(km)
                    .examRuCode(normalizeValue(scoreRequest.getExamRuCode()))
                    .examGuid(normalizeValue(scoreRequest.getExamGuid()))
                    .ruleGuid(normalizeValue(scoreRequest.getRuleGuid()))
                    .imageUrls(imageUrls)
                    .build();
        } catch (Exception ex) {
            return SettingDtos.SevenDayPaperQueryResponse.builder()
                    .configured(true)
                    .message("答题卡查询失败: " + ex.getMessage())
                    .examName(requestedExamName)
                    .studentName(requestedStudentName)
                    .studentCode(hintedStudentCode)
                    .classCode(localClassCode)
                    .km(km)
                    .examRuCode(normalizeValue(scoreRequest.getExamRuCode()))
                    .examGuid(normalizeValue(scoreRequest.getExamGuid()))
                    .ruleGuid(normalizeValue(scoreRequest.getRuleGuid()))
                    .imageUrls(List.of())
                    .build();
        }
    }

    public Optional<String> localClassCodeById(Long classRoomId) {
        if (classRoomId == null) {
            return Optional.empty();
        }
        return classRoomRepository.findById(classRoomId).map(ClassRoomEntity::getClassCode);
    }

    public Optional<String> paperImageDataUrl(String imageUrl) {
        if (!isConfigured() || blank(imageUrl)) {
            return Optional.empty();
        }
        try {
            Session client = routes.open();
            URI image = URI.create(imageUrl.trim());
            if (!"https".equalsIgnoreCase(image.getScheme()) || image.getUserInfo() != null) return Optional.empty();
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(image)
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    .header("Origin", client.baseUrl())
                    .header("Referer", client.baseUrl() + "/");
            // Signed storage URLs do not need the school's login credentials.
            if (URI.create(client.baseUrl()).getRawAuthority().equalsIgnoreCase(image.getRawAuthority())) {
                String token = login(client);
                enterSchool(client, token);
                builder.header("Authorization", "Bearer " + token);
                builder.header("token", token);
            }
            HttpResponse<byte[]> response = client.http().send(builder.GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300 || response.body() == null || response.body().length == 0) {
                return Optional.empty();
            }
            byte[] imageBytes = compressedVisionImageBytes(response.body());
            if (imageBytes.length > 2 * 1024 * 1024) {
                return Optional.empty();
            }
            return Optional.of("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(imageBytes));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private boolean isConfigured() {
        return !blank(sevenDayProperties.getUserCode())
                && !blank(sevenDayProperties.getPassword())
                && !blank(sevenDayProperties.getSchoolCode());
    }

    private void addRawLog(List<String> rawLog, String message) {
        rawLog.add(LocalDateTime.now() + " " + message);
    }

    private static class ProgressLog extends ArrayList<String> {
        private final java.util.function.Consumer<String> progress;
        ProgressLog(java.util.function.Consumer<String> progress) { this.progress = progress; }
        @Override public boolean add(String line) {
            boolean added = super.add(line);
            progress.accept(line);
            return added;
        }
    }

    private String joinRawLog(List<String> rawLog) {
        return String.join(System.lineSeparator(), rawLog);
    }

    private String displayValue(String value) {
        return blank(value) ? "全部" : value;
    }

    private String login(Session client) throws IOException, InterruptedException {
        JsonNode response = post(client, "/fx/User/Login", Map.of(
                "userCode", sevenDayProperties.getUserCode(),
                "password", sevenDayProperties.getPassword()
        ), null);
        String token = response.path("data").path("token").asText("");
        if (token.isBlank()) {
            throw new IllegalStateException("七天登录失败");
        }
        return token;
    }

    private void enterSchool(Session client, String token) throws IOException, InterruptedException {
        post(client, "/fx/User/EntryTenant", Map.of(
                "code", sevenDayProperties.getSchoolCode(),
                "globalRole", "2",
                "token", token
        ), token);
    }

    private List<JsonNode> fetchExams(Session client,
                                      String token,
                                      int recentExamCount,
                                      boolean includeUnpublished) throws IOException, InterruptedException {
        return fetchExams(client, token, recentExamCount, includeUnpublished, List.of(sevenDayProperties.getGrade()));
    }

    private List<JsonNode> fetchExams(Session client,
                                      String token,
                                      int recentExamCount,
                                      boolean includeUnpublished,
                                      List<String> grades) throws IOException, InterruptedException {
        return fetchExams(client, token, recentExamCount, includeUnpublished, grades, null);
    }

    private List<JsonNode> fetchExams(Session client, String token, int recentExamCount,
                                     boolean includeUnpublished, List<String> grades, List<String> rawLog)
            throws IOException, InterruptedException {
        Map<String, JsonNode> examsByKey = new LinkedHashMap<>();
        IOException lastFailure = null;
        List<String> effectiveGrades = grades == null || grades.isEmpty()
                ? List.of(sevenDayProperties.getGrade())
                : grades;
        for (String grade : effectiveGrades) {
            for (Map<String, Object> payload : examSearchPayloads(token, Math.max(20, recentExamCount * 3), includeUnpublished, grade)) {
                JsonNode response;
                try {
                    if (rawLog != null) addRawLog(rawLog, "查询考试列表: grade=" + grade + ", publicType=" + payload.getOrDefault("publicType", "未指定"));
                    response = post(client, "/fx/ExamInfo/List", payload, token);
                } catch (IOException ex) {
                    lastFailure = ex;
                    if (rawLog != null) addRawLog(rawLog, "考试列表查询失败，保留已获取的候选考试: " + ex.getMessage());
                    if (examsByKey.isEmpty()) throw ex;
                    break;
                }
                response.path("data").path("list").forEach(exam -> {
                    String guid = firstText(exam, List.of("Guid", "ExamGuid", "examGuid", "guid"));
                    String name = firstText(exam, List.of("Name", "ExamName", "examName", "name"));
                    String key = blank(guid) ? name : guid;
                    if (!blank(key)) {
                        examsByKey.putIfAbsent(key, exam);
                    }
                });
            }
        }
        if (examsByKey.isEmpty() && lastFailure != null) throw lastFailure;
        List<JsonNode> exams = new ArrayList<>(examsByKey.values());
        exams.sort(Comparator.comparing(this::extractExamDate).reversed());
        return exams.stream().limit(Math.max(recentExamCount * 2, recentExamCount)).toList();
    }

    private List<Map<String, Object>> examSearchPayloads(String token, int pageSize, boolean includeUnpublished) {
        return examSearchPayloads(token, pageSize, includeUnpublished, sevenDayProperties.getGrade());
    }

    private List<Map<String, Object>> examSearchPayloads(String token,
                                                         int pageSize,
                                                         boolean includeUnpublished,
                                                         String grade) {
        List<Map<String, Object>> payloads = new ArrayList<>();
        Map<String, Object> base = baseExamSearchPayload(token, pageSize, grade);
        payloads.add(new LinkedHashMap<>(base));
        if (includeUnpublished) {
            Map<String, Object> withoutPublicType = new LinkedHashMap<>(base);
            withoutPublicType.remove("publicType");
            payloads.add(withoutPublicType);
            for (String publicType : List.of("-1", "0", "1", "2")) {
                Map<String, Object> variant = new LinkedHashMap<>(base);
                variant.put("publicType", publicType);
                payloads.add(variant);
            }
        }
        return payloads;
    }

    private Map<String, Object> baseExamSearchPayload(String token, int pageSize) {
        return baseExamSearchPayload(token, pageSize, sevenDayProperties.getGrade());
    }

    private Map<String, Object> baseExamSearchPayload(String token, int pageSize, String grade) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("DataSource", "-1");
        payload.put("endTime", LocalDate.now().plusYears(1).toString());
        payload.put("examName", "");
        payload.put("examType", sevenDayProperties.getExamType());
        payload.put("grade", blank(grade) ? sevenDayProperties.getGrade() : grade);
        payload.put("pageIndex", 1);
        payload.put("pageSize", pageSize);
        payload.put("publicType", "");
        payload.put("startTime", LocalDate.now().minusYears(1).toString());
        payload.put("timedata", "");
        payload.put("token", token);
        payload.put("year", "");
        return payload;
    }

    private void fillQuestionScoreRequest(Session client,
                                          String token,
                                          SettingDtos.SevenDayQuestionScoreRequest request,
                                          String examName) throws IOException, InterruptedException {
        String normalizedExamName = normalizeSearchText(examName);
        JsonNode examNode = blank(normalizedExamName)
                ? null
                : findQuestionScoreExam(client, token, examName);
        // A cached GUID is unsafe when the UI has an exam name. Resolve the
        // selected exam every time so a previous exam can never leak in.
        if (examNode == null || examNode.isMissingNode() || examNode.isNull()) {
            if (!blank(normalizedExamName)) {
                request.setExamGuid("");
                request.setRuleGuid("");
                request.setExamRuCode("");
                request.setExamName(examName);
                return;
            }
            if (blank(request.getExamRuCode())) {
                request.setExamRuCode(sevenDayProperties.getSchoolCode());
            }
            return;
        }
        String examGuid = firstText(examNode, List.of("Guid", "ExamGuid", "examGuid", "guid"));
        if (blank(examGuid)) {
            request.setExamGuid("");
            request.setRuleGuid("");
            return;
        }
        request.setExamGuid(examGuid);
        request.setRuleGuid(fetchRuleGuid(client, token, examGuid));
        String ruCode = firstText(examNode, List.of("RuCode", "ExamRuCode", "examRuCode", "SchoolCode", "TenantCode"));
        request.setExamRuCode(blank(ruCode) ? sevenDayProperties.getSchoolCode() : ruCode);
        request.setExamName(firstText(examNode, List.of("Name", "ExamName", "examName")));
    }

    private JsonNode findQuestionScoreExam(Session client, String token, String examName) throws IOException, InterruptedException {
        List<JsonNode> exams = fetchExamSearch(client, token, examName, 50);
        if (exams.isEmpty() && !blank(examName)) {
            exams = fetchExamSearch(client, token, "", 50);
        }
        String normalizedKeyword = normalizeSearchText(examName);
        JsonNode containsMatch = null;
        for (JsonNode exam : exams) {
            String candidateName = firstText(exam, List.of("Name", "ExamName", "examName"));
            String normalizedCandidate = normalizeSearchText(candidateName);
            if (!normalizedKeyword.isBlank() && normalizedCandidate.equals(normalizedKeyword)) {
                return exam;
            }
            if (containsMatch == null && !normalizedKeyword.isBlank() && normalizedCandidate.contains(normalizedKeyword)) {
                containsMatch = exam;
            }
        }
        if (containsMatch != null) {
            return containsMatch;
        }
        // Never substitute the newest exam for a requested exam name.
        return null;
    }

    private List<JsonNode> fetchExamSearch(Session client,
                                           String token,
                                           String examName,
                                           int pageSize) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("DataSource", "-1");
        payload.put("endTime", currentSchoolYearEnd());
        payload.put("examName", blank(examName) ? "" : examName.trim());
        payload.put("examType", sevenDayProperties.getExamType());
        payload.put("grade", sevenDayProperties.getGrade());
        payload.put("pageIndex", 1);
        payload.put("pageSize", pageSize);
        payload.put("publicType", "");
        payload.put("startTime", currentSchoolYearStart());
        payload.put("timedata", "");
        payload.put("token", token);
        payload.put("year", "");

        JsonNode response = post(client, "/fx/ExamInfo/List", payload, token);
        List<JsonNode> exams = new ArrayList<>();
        response.path("data").path("list").forEach(exams::add);
        exams.sort(Comparator.comparing(this::extractExamDate).reversed());
        return exams;
    }

    private String fetchRuleGuid(Session client, String token, String examGuid) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("examGuid", examGuid);
        payload.put("token", token);
        JsonNode response = post(client, "/fx/ExamInfo/ExamInfoRuleList", payload, token);
        for (JsonNode rule : response.path("data").path("list")) {
            String name = text(rule, "Name");
            if (name.contains("原始分")) {
                return text(rule, "RuleGuid");
            }
        }
        JsonNode first = response.path("data").path("list").path(0);
        return text(first, "RuleGuid");
    }

    /**
     * ExamParam contains the internal class IDs used by ComprehensiveScoreListV2.
     * Those IDs are more reliable than a locally maintained display-name mapping.
     */
    private List<String> fetchExamClassCodes(Session client,
                                              String token,
                                              String examGuid,
                                              String ruleGuid,
                                              List<String> rawLog) {
        try {
            List<String> paths = List.of(
                    "/fx/ExamInfo/ExamParam?examGuid=" + urlEncode(examGuid)
                            + "&RuleGuid=" + urlEncode(ruleGuid)
                            + "&token=" + urlEncode(token)
                            + "&v=" + System.currentTimeMillis(),
                    "/fx/ExamInfo/ExamParam?RuleGuid=" + urlEncode(ruleGuid)
                            + "&examGuid=" + urlEncode(examGuid)
                            + "&token=" + urlEncode(token)
                            + "&v=" + System.currentTimeMillis(),
                    "/fx/ExamInfo/ExamParam?RuleGuid=" + urlEncode(ruleGuid)
                            + "&token=" + urlEncode(token)
                            + "&v=" + System.currentTimeMillis());
            JsonNode response = null;
            Set<String> classCodes = new java.util.LinkedHashSet<>();
            String lastStatus = "";
            String lastMessage = "";
            for (String path : paths) {
                response = get(client, path, token);
                lastStatus = firstText(response, List.of("status", "Status"));
                lastMessage = firstText(response, List.of("message", "Message"));
                extractExamClassCodes(response, classCodes);
                if (!classCodes.isEmpty()) {
                    break;
                }
            }
            if (rawLog != null) {
                addRawLog(rawLog, "ExamParam: examGuid=" + examGuid
                        + ", status=" + displayValue(lastStatus)
                        + ", message=" + displayValue(lastMessage)
                        + ", 班级ID=" + (classCodes.isEmpty() ? "未返回" : String.join(",", classCodes)));
            }
            return new ArrayList<>(classCodes);
        } catch (Exception ex) {
            if (rawLog != null) {
                addRawLog(rawLog, "ExamParam 读取失败，继续使用配置班级: " + ex.getMessage());
            }
            return List.of();
        }
    }

    private void extractExamClassCodes(JsonNode response, Set<String> classCodes) {
        if (response == null || classCodes == null) {
            return;
        }
        List<JsonNode> containers = new ArrayList<>();
        containers.add(response.path("data"));
        containers.add(response.path("Data"));
        containers.add(response);
        for (JsonNode container : containers) {
            for (String kmsField : List.of("Kms", "kms", "Subjects", "subjects")) {
                JsonNode kms = container.path(kmsField);
                if (!kms.isArray()) {
                    continue;
                }
                for (JsonNode km : kms) {
                    JsonNode units = km.path("Units");
                    if (!units.isArray()) {
                        units = km.path("units");
                    }
                    if (!units.isArray()) {
                        continue;
                    }
                    for (JsonNode unit : units) {
                        String id = firstText(unit, List.of(
                                "Id", "id", "Guid", "guid", "ClassId", "classId",
                                "ClassCode", "classCode", "OrgCode", "orgCode"));
                        if (!blank(id)) {
                            classCodes.add(normalizeValue(id));
                        }
                    }
                }
            }
        }
    }

    private List<String> restrictClassCodesToExam(List<String> examClassCodes,
                                                   List<String> requestedClassCodes) {
        if (examClassCodes == null || examClassCodes.isEmpty()) {
            return List.of();
        }
        if (requestedClassCodes == null || requestedClassCodes.isEmpty()) {
            return examClassCodes.stream().distinct().toList();
        }
        Set<String> available = examClassCodes.stream()
                .map(this::normalizeValue)
                .filter(code -> !blank(code))
                .collect(java.util.stream.Collectors.toSet());
        return requestedClassCodes.stream()
                .map(this::normalizeValue)
                .filter(available::contains)
                .distinct()
                .toList();
    }

    private boolean sameValues(List<String> left, List<String> right) {
        return new java.util.LinkedHashSet<>(left == null ? List.of() : left)
                .equals(new java.util.LinkedHashSet<>(right == null ? List.of() : right));
    }

    private List<JsonNode> filterScoreItemsByClass(List<JsonNode> items, List<String> remoteClassCodes) {
        if (items == null || items.isEmpty() || remoteClassCodes == null || remoteClassCodes.isEmpty()) {
            return items == null ? List.of() : items;
        }
        Set<String> candidates = new java.util.LinkedHashSet<>();
        for (String remoteClassCode : remoteClassCodes) {
            appendClassColumnCandidate(candidates, remoteClassCode);
            sevenDayProperties.getClassCodeMap().forEach((localCode, configuredRemoteCode) -> {
                if (normalizeColumnTitle(remoteClassCode).equals(normalizeColumnTitle(configuredRemoteCode))) {
                    appendClassColumnCandidate(candidates, localCode);
                    appendClassColumnCandidate(candidates, localCode.replaceFirst("(?i)^MJ", ""));
                }
            });
        }
        if (remoteClassCodes.containsAll(List.of("G221", "G222", "G223", "G224", "G225"))) {
            appendClassColumnCandidate(candidates, "扩展班组");
            appendClassColumnCandidate(candidates, "扩展班");
        }
        if (remoteClassCodes.containsAll(buildClassCodeRange("G", 201, 219))) {
            appendClassColumnCandidate(candidates, "标准班组");
        }
        return items.stream()
                .filter(item -> {
                    String classText = firstText(item, List.of(
                            "ClassName", "className", "ClassCode", "classCode",
                            "OrgName", "orgName", "OrgCode", "orgCode"));
                    if (blank(classText)) {
                        return false;
                    }
                    String normalizedClassText = normalizeColumnTitle(classText);
                    return candidates.stream().anyMatch(candidate ->
                            normalizedClassText.equals(candidate)
                                    || normalizedClassText.contains(candidate)
                                    || candidate.contains(normalizedClassText));
                })
                .toList();
    }

    private String safeTemplateSyncStatus(Session client, String token, String examGuid) {
        try {
            JsonNode response = get(client, "/fx/examInfo/TemplateSyncStatus"
                    + "?examGuid=" + urlEncode(examGuid)
                    + "&token=" + urlEncode(token)
                    + "&v=" + System.currentTimeMillis(), token);
            String status = firstText(response, List.of("status", "Status"));
            String message = firstText(response, List.of("message", "Message"));
            JsonNode data = response.path("data");
            String dataText = data.isMissingNode() || data.isNull() ? "" : truncate(data.toString(), 180);
            return "status=" + (blank(status) ? "-" : status)
                    + ", message=" + (blank(message) ? "-" : message)
                    + (blank(dataText) ? "" : ", data=" + dataText);
        } catch (Exception ex) {
            return "查询失败: " + ex.getMessage();
        }
    }

    private List<JsonNode> fetchScoreItems(Session client,
                                           String token,
                                           String examGuid,
                                           String ruleGuid,
                                           String subject,
                                           List<String> remoteClassCodes,
                                           List<String> rawLog) throws IOException, InterruptedException {
        List<JsonNode> items = new ArrayList<>();
        List<String> effectiveRemoteClassCodes = remoteClassCodes == null
                ? allConfiguredRemoteClassCodes()
                : remoteClassCodes;
        int pageIndex = 1;

        while (true) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("Km", subject);
            payload.put("Schooles", List.of());
            payload.put("Classes", effectiveRemoteClassCodes);
            payload.put("ClassType", 2);
            payload.put("StudentNameOrCode", "");
            payload.put("SelectCombination", -1);
            payload.put("PageIndex", pageIndex);
            payload.put("PageSize", SCORE_PAGE_SIZE);
            payload.put("ExamGuid", examGuid);
            payload.put("RuleGuid", ruleGuid);
            payload.put("OrderBy", "");
            payload.put("token", token);

            if (pageIndex == 1 && rawLog != null) {
                addRawLog(rawLog, "  " + subject + " 请求: Classes="
                        + (effectiveRemoteClassCodes.isEmpty() ? "[]" : String.join(",", effectiveRemoteClassCodes))
                        + ", ClassType=2, SelectCombination=-1, PageSize=" + SCORE_PAGE_SIZE + ", ExamGuid=" + examGuid
                        + ", RuleGuid=" + ruleGuid);
            }

            JsonNode response = post(client, "/fx/ComprehensiveScore/ComprehensiveScoreListV2", payload, token);

            List<JsonNode> pageItems = extractScoreItems(response);
            if (pageItems.isEmpty()) {
                if (pageIndex == 1 && rawLog != null) {
                    String classDesc = effectiveRemoteClassCodes.isEmpty() ? "全部班级" : String.join("/", effectiveRemoteClassCodes);
                    addRawLog(rawLog, "  [诊断] " + subject + " (" + classDesc + ") 无成绩行"
                            + "，code=" + displayValue(text(response, "code"))
                            + "，message=" + displayValue(text(response, "message"))
                            + "，Total=" + firstTextAtPaths(response, List.of(
                            "data.Table.Total", "data.Table.total", "data.Total", "data.total", "Total", "total"))
                            + "，rootKeys=" + nodeKeys(response)
                            + "，dataKeys=" + nodeKeys(response.path("data"))
                            + "，响应=" + truncate(response.toString(), 1000));
                }
                break;
            }
            items.addAll(pageItems);
            if (rawLog != null) addRawLog(rawLog, "  " + subject + " 第 " + pageIndex + " 页完成，累计 " + items.size() + " 行。");
            if (pageItems.size() < SCORE_PAGE_SIZE) {
                break;
            }
            pageIndex++;
        }

        return items;
    }

    private List<JsonNode> fetchScoreItemsBySubject(Session client,
                                                    String token,
                                                    String examGuid,
                                                    String ruleGuid,
                                                    String subject,
                                                    List<String> remoteClassCodes,
                                                    List<String> rawLog) throws IOException, InterruptedException {
        if (!"语文".equals(subject) || remoteClassCodes.size() <= 1) {
            return fetchScoreItems(client, token, examGuid, ruleGuid, subject, remoteClassCodes, rawLog);
        }

        Map<String, JsonNode> itemsByStudentCode = new LinkedHashMap<>();
        for (String remoteClassCode : remoteClassCodes) {
            List<JsonNode> classItems = fetchScoreItems(client, token, examGuid, ruleGuid, subject, List.of(remoteClassCode), rawLog);
            for (JsonNode item : classItems) {
                String studentCode = normalizeValue(text(item, "StudentCode"));
                if (!studentCode.isBlank()) {
                    itemsByStudentCode.put(studentCode, item);
                }
            }
        }
        return new ArrayList<>(itemsByStudentCode.values());
    }

    private void mergeItems(Map<String, ScoreDraft> drafts, List<JsonNode> items, String subject) {
        for (JsonNode item : items) {
            String studentCode = normalizeValue(text(item, "StudentCode"));
            if (studentCode.isBlank()) {
                continue;
            }
            ScoreDraft draft = drafts.computeIfAbsent(studentCode, key -> new ScoreDraft());
            draft.studentCode = studentCode;
            String studentName = normalizeValue(text(item, "StudentName"));
            String className = normalizeValue(text(item, "ClassName"));
            Integer classRank = intValue(item.path("ClassRank"));
            Integer gradeRank = intValue(item.path("SchoolRank"));
            if (gradeRank == null) {
                gradeRank = intValue(item.path("TotalKmItem").path("SchoolRank"));
            }
            if (classRank == null) {
                classRank = intValue(item.path("TotalKmItem").path("ClassRank"));
            }

            // 姓名、班级、排名以“总分”页为准，避免后续单科接口覆盖错人。
            if ("总分".equals(subject) || blank(draft.studentName)) {
                draft.studentName = studentName;
            }
            if ("总分".equals(subject) || blank(draft.className)) {
                draft.className = className;
            }
            if ("总分".equals(subject) || draft.classRank == null) {
                draft.classRank = classRank;
            }
            if ("总分".equals(subject) || draft.gradeRank == null) {
                draft.gradeRank = gradeRank;
            }

            mergeEmbeddedSubjectScores(draft, item);
            assignSubjectScore(draft, subject, scoreForSubject(item, subject));
        }
    }

    private BigDecimal scoreForSubject(JsonNode item, String subject) {
        if ("总分".equals(subject)) {
            BigDecimal totalScore = scoreFromScoreNode(item.path("TotalKmItem"));
            if (totalScore != null) {
                return totalScore;
            }
            return decimalValue(text(item, "TotalScore"));
        }

        JsonNode kmItems = item.path("JiFenKmItems");
        for (JsonNode kmItem : item.path("JiFenKmItems")) {
            if (sameSubject(subject, subjectName(kmItem))) {
                return scoreFromScoreNode(kmItem);
            }
        }
        if (kmItems.isArray() && kmItems.size() == 1) {
            BigDecimal score = scoreFromScoreNode(kmItems.get(0));
            if (score != null) {
                return score;
            }
        }
        JsonNode totalKmItem = item.path("TotalKmItem");
        if (sameSubject(subject, subjectName(totalKmItem))) {
            BigDecimal score = scoreFromScoreNode(totalKmItem);
            if (score != null) {
                return score;
            }
        }
        BigDecimal score = scoreFromScoreNode(item);
        if (score != null) {
            return score;
        }
        return null;
    }

    private void mergeEmbeddedSubjectScores(ScoreDraft draft, JsonNode item) {
        for (JsonNode kmItem : item.path("JiFenKmItems")) {
            assignSubjectScore(draft, subjectName(kmItem), scoreFromScoreNode(kmItem));
        }
    }

    private void assignSubjectScore(ScoreDraft draft, String subject, BigDecimal score) {
        if (score == null) {
            return;
        }
        if (sameSubject("总分", subject)) {
            draft.totalScore = score;
        } else if (sameSubject("语文", subject)) {
            draft.chineseScore = score;
        } else if (sameSubject("数学", subject)) {
            draft.mathScore = score;
        } else if (sameSubject("英语", subject)) {
            draft.englishScore = score;
        } else if (sameSubject("物理", subject)) {
            draft.physicsScore = score;
        } else if (sameSubject("化学", subject)) {
            draft.chemistryScore = score;
        } else if (sameSubject("生物", subject)) {
            draft.biologyScore = score;
        } else if (sameSubject("历史", subject)) {
            draft.historyScore = score;
        } else if (sameSubject("政治", subject)) {
            draft.politicsScore = score;
        } else if (sameSubject("地理", subject)) {
            draft.geographyScore = score;
        }
    }

    private String subjectName(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        List<String> fields = List.of("Km", "KmName", "Subject", "SubjectName", "Name");
        for (String field : fields) {
            String value = text(node, field);
            if (!blank(value)) {
                return value;
            }
        }
        return "";
    }

    private BigDecimal scoreFromScoreNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        List<String> fields = List.of(
                "OriginalScoreText",
                "ScoreText",
                "OriginalScore",
                "RawScore",
                "StudentScore",
                "Score"
        );
        for (String field : fields) {
            BigDecimal score = decimalValue(node.path(field));
            if (score != null) {
                return score;
            }
        }
        return null;
    }

    private boolean sameSubject(String expected, String actual) {
        String normalizedExpected = normalizeSubjectName(expected);
        String normalizedActual = normalizeSubjectName(actual);
        return !normalizedExpected.isBlank() && normalizedExpected.equals(normalizedActual);
    }

    private String normalizeSubjectName(String value) {
        return normalizeValue(value)
                .replace("原始分", "")
                .replace("科目", "")
                .replace("科", "")
                .replace("原分", "")
                .replace("成绩", "")
                .replaceAll("[^\\p{IsHan}A-Za-z0-9]", "");
    }

    private void applyFallbackTotalScore(ScoreDraft draft) {
        if (draft.totalScore != null && draft.totalScore.compareTo(BigDecimal.ZERO) > 0) {
            return;
        }

        draft.totalScore = ScoreUtils.sumSubjects(new BigDecimal[]{
                draft.chineseScore,
                draft.mathScore,
                draft.englishScore,
                draft.physicsScore,
                draft.chemistryScore,
                draft.biologyScore,
                draft.historyScore,
                draft.politicsScore,
                draft.geographyScore
        });
    }

    private BigDecimal firstNonNull(BigDecimal preferred, BigDecimal fallback) {
        return preferred == null ? fallback : preferred;
    }

    private Integer firstNonNull(Integer preferred, Integer fallback) {
        return preferred == null ? fallback : preferred;
    }

    private Optional<ExamScoreEntity> findScoreByExamAndStudent(ExamEntity exam, StudentEntity student) {
        if (exam == null || exam.getId() == null || student == null || student.getId() == null) {
            return Optional.empty();
        }
        Optional<Long> scoreId = examScoreRepository.findIdByExamIdAndStudentId(exam.getId(), student.getId());
        if (scoreId.isPresent()) {
            return examScoreRepository.findWithStudentById(scoreId.get());
        }
        return examScoreRepository.findByExamIdAndStudentId(exam.getId(), student.getId());
    }

    private ExamScoreEntity saveScoreRecoveringDuplicate(ExamEntity exam,
                                                          StudentEntity student,
                                                          ExamScoreEntity score,
                                                          List<String> rawLog) {
        try {
            return examScoreRepository.save(score);
        } catch (DataIntegrityViolationException ex) {
            Optional<ExamScoreEntity> existing = findScoreByExamAndStudent(exam, student);
            if (existing.isEmpty()) {
                throw ex;
            }
            ExamScoreEntity recovered = existing.get();
            copyScoreValues(recovered, score);
            if (rawLog != null) {
                addRawLog(rawLog, "  成绩唯一键冲突已恢复: examId=" + exam.getId()
                        + ", studentId=" + student.getId()
                        + "，改为更新已有成绩记录。");
            }
            return examScoreRepository.save(recovered);
        }
    }

    private void copyScoreValues(ExamScoreEntity target, ExamScoreEntity source) {
        target.setExam(source.getExam());
        target.setStudent(source.getStudent());
        target.setStudentCodeSnapshot(source.getStudentCodeSnapshot());
        target.setStudentNameSnapshot(source.getStudentNameSnapshot());
        target.setClassNameSnapshot(source.getClassNameSnapshot());
        target.setChineseScore(source.getChineseScore());
        target.setMathScore(source.getMathScore());
        target.setEnglishScore(source.getEnglishScore());
        target.setPhysicsScore(source.getPhysicsScore());
        target.setChemistryScore(source.getChemistryScore());
        target.setBiologyScore(source.getBiologyScore());
        target.setHistoryScore(source.getHistoryScore());
        target.setPoliticsScore(source.getPoliticsScore());
        target.setGeographyScore(source.getGeographyScore());
        target.setTotalScore(source.getTotalScore());
        target.setClassRank(source.getClassRank());
        target.setGradeRank(source.getGradeRank());
    }

    private boolean scoreBelongsToStudent(ExamScoreEntity score, StudentEntity student) {
        if (score == null || score.getStudent() == null || student == null || student.getId() == null) {
            return false;
        }
        Long scoreStudentId = score.getStudent().getId();
        return scoreStudentId != null && scoreStudentId.equals(student.getId());
    }

    private ExamEntity upsertExam(JsonNode examNode, String examGuid, String examName) {
        ExamEntity exam = examRepository.findByExternalGuid(examGuid)
                .or(() -> examRepository.findByExamName(examName))
                .orElseGet(ExamEntity::new);
        exam.setExamName(examName);
        exam.setExternalGuid(examGuid);
        exam.setExamType("WEEKLY");
        exam.setGradeName(blank(text(examNode, "GradeName")) ? configuredGradeName() : text(examNode, "GradeName"));
        exam.setExamDate(extractExamDate(examNode));
        return examRepository.save(exam);
    }

    private ClassRoomEntity ensureClassRoom(String classCode, String className) {
        ClassRoomEntity classRoom = classRoomRepository.findByClassCode(classCode)
                .orElseGet(() -> {
                    ClassRoomEntity created = new ClassRoomEntity();
                    created.setClassCode(classCode);
                    created.setClassName(className);
                    created.setGradeName(configuredGradeName());
                    created.setGradeCode(configuredGradeCode());
                    return created;
                });
        if (blank(classRoom.getGradeCode())) {
            classRoom.setGradeCode(configuredGradeCode());
            classRoom = classRoomRepository.save(classRoom);
        }
        return classRoom.getId() == null ? classRoomRepository.save(classRoom) : classRoom;
    }

    /**
     * 接口没返回年级名时的兜底，按 app.seven-day.grade 推导，避免升年级后仍写成旧年级。
     */
    private String configuredGradeName() {
        String grade = sevenDayProperties.getGrade();
        if (grade == null || grade.isBlank()) {
            return "高二";
        }
        return switch (grade.trim()) {
            case "G1" -> "高一";
            case "G2" -> "高二";
            case "G3" -> "高三";
            default -> "高二";
        };
    }

    private String configuredGradeCode() {
        String grade = sevenDayProperties.getGrade();
        return grade == null || grade.isBlank() ? "G2" : grade.trim().toUpperCase(Locale.ROOT);
    }

    private ClassRoomEntity ensureClassRoomForDraft(String requestedClassCode, ScoreDraft draft) {
        String className = blank(draft.className) ? requestedClassCode : draft.className;
        String classCode = blank(requestedClassCode) ? className : requestedClassCode;
        if (blank(classCode)) {
            classCode = "未命名班级";
        }
        if (blank(className)) {
            className = classCode;
        }
        return ensureClassRoom(classCode, className);
    }

    private StudentEntity ensureStudent(ClassRoomEntity classRoom, ScoreDraft draft) {
        String examStudentCode = normalizeValue(draft.studentCode);
        String studentName = normalizeValue(draft.studentName);

        if (blank(examStudentCode) && blank(studentName)) {
            throw new IllegalStateException("同步失败：发现空学生信息，无法绑定学生");
        }

        StudentEntity student = resolveStableStudent(classRoom, studentName, examStudentCode);
        if (student.getId() == null) {
            student.setStudentCode(blank(examStudentCode) ? stableStudentCode(classRoom, studentName) : examStudentCode);
        }
        student.setStudentName(blank(studentName) ? examStudentCode : studentName);
        student.setClassRoom(classRoom);
        return studentRepository.save(student);
    }

    private StudentEntity resolveStableStudent(ClassRoomEntity classRoom, String studentName, String examStudentCode) {
        if (!blank(studentName)) {
            List<StudentEntity> sameNameStudents = studentRepository.findByClassCodeAndStudentName(classRoom.getClassCode(), studentName);
            if (!sameNameStudents.isEmpty()) {
                return sameNameStudents.stream()
                        .filter(student -> normalizeValue(student.getStudentCode()).equals(examStudentCode))
                        .findFirst()
                        .orElse(sameNameStudents.get(0));
            }
        }
        if (!blank(examStudentCode)) {
            return studentRepository.findByStudentCode(examStudentCode)
                    .orElseGet(StudentEntity::new);
        }
        return new StudentEntity();
    }

    private String stableStudentCode(ClassRoomEntity classRoom, String studentName) {
        String classCode = normalizeValue(classRoom.getClassCode());
        String name = normalizeSearchText(studentName);
        if (name.isBlank()) {
            name = Long.toString(System.nanoTime(), 36);
        }
        String stableCode = "AUTO-" + classCode + "-" + Integer.toUnsignedString(name.hashCode(), 36);
        return stableCode.length() <= 64 ? stableCode : stableCode.substring(0, 64);
    }

    private boolean shouldReplaceScore(ExamScoreEntity existing, ScoreDraft incoming) {
        return compareDraftQuality(incoming, existing) < 0;
    }

    private boolean fillsMissingScore(ExamScoreEntity existing, ScoreDraft incoming) {
        return (existing.getChineseScore() == null && incoming.chineseScore != null)
                || (existing.getMathScore() == null && incoming.mathScore != null)
                || (existing.getEnglishScore() == null && incoming.englishScore != null)
                || (existing.getPhysicsScore() == null && incoming.physicsScore != null)
                || (existing.getChemistryScore() == null && incoming.chemistryScore != null)
                || (existing.getBiologyScore() == null && incoming.biologyScore != null)
                || (existing.getHistoryScore() == null && incoming.historyScore != null)
                || (existing.getPoliticsScore() == null && incoming.politicsScore != null)
                || (existing.getGeographyScore() == null && incoming.geographyScore != null)
                || (existing.getTotalScore() == null && incoming.totalScore != null)
                || (existing.getClassRank() == null && incoming.classRank != null)
                || (existing.getGradeRank() == null && incoming.gradeRank != null);
    }

    private int compareDraftQuality(ScoreDraft left, ExamScoreEntity right) {
        Comparator<ScoreDraft> comparator = Comparator
                .comparingInt(this::filledFieldCount).reversed()
                .thenComparing(draft -> draft.classRank, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(draft -> draft.totalScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(draft -> draft.studentCode, Comparator.nullsLast(String::compareTo));

        ScoreDraft normalizedExisting = new ScoreDraft();
        normalizedExisting.studentCode = blank(right.getStudentCodeSnapshot())
                ? (right.getStudent() == null ? null : right.getStudent().getStudentCode())
                : right.getStudentCodeSnapshot();
        normalizedExisting.classRank = right.getClassRank();
        normalizedExisting.totalScore = right.getTotalScore();
        normalizedExisting.chineseScore = right.getChineseScore();
        normalizedExisting.mathScore = right.getMathScore();
        normalizedExisting.englishScore = right.getEnglishScore();
        normalizedExisting.physicsScore = right.getPhysicsScore();
        normalizedExisting.chemistryScore = right.getChemistryScore();
        normalizedExisting.biologyScore = right.getBiologyScore();
        normalizedExisting.historyScore = right.getHistoryScore();
        normalizedExisting.politicsScore = right.getPoliticsScore();
        normalizedExisting.geographyScore = right.getGeographyScore();
        normalizedExisting.gradeRank = right.getGradeRank();

        return comparator.compare(left, normalizedExisting);
    }

    private int filledFieldCount(ScoreDraft draft) {
        int count = 0;
        if (draft.chineseScore != null) {
            count++;
        }
        if (draft.mathScore != null) {
            count++;
        }
        if (draft.englishScore != null) {
            count++;
        }
        if (draft.physicsScore != null) {
            count++;
        }
        if (draft.chemistryScore != null) {
            count++;
        }
        if (draft.biologyScore != null) {
            count++;
        }
        if (draft.historyScore != null) {
            count++;
        }
        if (draft.politicsScore != null) {
            count++;
        }
        if (draft.geographyScore != null) {
            count++;
        }
        if (draft.totalScore != null) {
            count++;
        }
        if (draft.classRank != null) {
            count++;
        }
        if (draft.gradeRank != null) {
            count++;
        }
        return count;
    }

    private JsonNode post(Session client, String path, Object payload, String token) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(client.baseUrl() + path))
                .timeout(httpTransport.timeout())
                .header("Accept", "application/json, text/plain, */*")
                .header("Content-Type", "application/json;charset=UTF-8")
                .header("Origin", client.baseUrl())
                .header("Referer", client.baseUrl() + "/")
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("guid", requestGuid());
        if (!blank(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("token", token);
        }
        HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload))).build();
        HttpResponse<String> response = httpTransport.send(client.http(), request);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private JsonNode get(Session client, String pathAndQuery, String token) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(client.baseUrl() + pathAndQuery))
                .timeout(httpTransport.timeout())
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", client.baseUrl())
                .header("Referer", client.baseUrl() + "/")
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("guid", requestGuid());
        if (!blank(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("token", token);
        }
        HttpRequest request = builder.GET().build();
        HttpResponse<String> response = httpTransport.send(client.http(), request);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private JsonNode fetchQuestionScoreAnalysis(Session client,
                                                String token,
                                                SettingDtos.SevenDayQuestionScoreRequest request,
                                                List<String> orgCodes,
                                                String km,
                                                int pageIndex,
                                                int pageSize) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("examRuCode", request.getExamRuCode().trim());
        payload.put("examGuid", request.getExamGuid().trim());
        payload.put("ruleGuid", request.getRuleGuid().trim());
        payload.put("ClassType", request.getClassType() == null ? 2 : request.getClassType());
        payload.put("startTime", blank(request.getStartTime()) ? currentSchoolYearStart() : request.getStartTime().trim());
        payload.put("endTime", blank(request.getEndTime()) ? currentSchoolYearEnd() : request.getEndTime().trim());
        payload.put("OrgCodes", orgCodes);
        payload.put("ElectiveKM", blank(request.getElectiveKM()) ? "" : request.getElectiveKM().trim());
        payload.put("StudentNameOrCode", blank(request.getStudentName()) ? "" : request.getStudentName().trim());
        payload.put("pageIndex", pageIndex);
        payload.put("pageSize", pageSize);
        payload.put("OrderBy", blank(request.getOrderBy()) ? "" : request.getOrderBy().trim());
        payload.put("Km", km);
        payload.put("km", km);
        payload.put("token", token);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(client.baseUrl() + "/fx/WebPaperAnalysis/ScoreQuestionAnalysis"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json;charset=UTF-8")
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", client.baseUrl())
                .header("Referer", client.baseUrl() + "/")
                .header("guid", blank(request.getGuid()) ? requestGuid() : request.getGuid().trim());
        if (!blank(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("token", token);
        }
        HttpRequest httpRequest = builder.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload))).build();
        HttpResponse<String> response = client.http().send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天小题分接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private SettingDtos.SmallQuestionRateAnalysis safeFetchSmallQuestionRateAnalysis(Session client,
                                                                                     String token,
                                                                                     SettingDtos.SevenDayQuestionScoreRequest request,
                                                                                     List<String> orgCodes,
                                                                                     String km,
                                                                                     String localClassCode) {
        try {
            JsonNode response = fetchSmallQuestionAnalysis(client, token, request, orgCodes, km);
            return extractSmallQuestionRateAnalysis(response, km, localClassCode, orgCodes);
        } catch (Exception ex) {
            return SettingDtos.SmallQuestionRateAnalysis.builder()
                    .message("得分率分析拉取失败: " + ex.getMessage())
                    .subject(km)
                    .classMatched(false)
                    .questionCount(0)
                    .availableColumns(List.of())
                    .questions(List.of())
                    .weakQuestions(List.of())
                    .build();
        }
    }

    private JsonNode fetchSmallQuestionAnalysis(Session client,
                                                String token,
                                                SettingDtos.SevenDayQuestionScoreRequest request,
                                                List<String> orgCodes,
                                                String km) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("examRuCode", request.getExamRuCode().trim());
        payload.put("examGuid", request.getExamGuid().trim());
        payload.put("ruleGuid", request.getRuleGuid().trim());
        payload.put("ClassType", request.getClassType() == null ? 2 : request.getClassType());
        payload.put("startTime", blank(request.getStartTime()) ? currentSchoolYearStart() : request.getStartTime().trim());
        payload.put("endTime", blank(request.getEndTime()) ? currentSchoolYearEnd() : request.getEndTime().trim());
        payload.put("OrgCodes", orgCodes);
        payload.put("ElectiveKM", blank(request.getElectiveKM()) ? "" : request.getElectiveKM().trim());
        payload.put("OrderBy", blank(request.getOrderBy()) ? "" : request.getOrderBy().trim());
        payload.put("Km", km);
        payload.put("token", token);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(client.baseUrl() + "/fx/WebPaperAnalysis/SmallQuestionAnalysis"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json;charset=UTF-8")
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", client.baseUrl())
                .header("Referer", client.baseUrl() + "/")
                .header("guid", blank(request.getGuid()) ? requestGuid() : request.getGuid().trim());
        if (!blank(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("token", token);
        }
        HttpRequest httpRequest = builder.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload))).build();
        HttpResponse<String> response = client.http().send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天小题得分率接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private SettingDtos.SmallQuestionRateAnalysis extractSmallQuestionRateAnalysis(JsonNode response,
                                                                                   String km,
                                                                                   String localClassCode,
                                                                                   List<String> orgCodes) {
        JsonNode headersNode = firstArray(response, List.of(
                List.of("data", "Table", "Headers"),
                List.of("data", "Headers"),
                List.of("Table", "Headers")
        ));
        JsonNode itemsNode = firstArray(response, List.of(
                List.of("data", "Table", "Items"),
                List.of("data", "Items"),
                List.of("Table", "Items")
        ));
        if (itemsNode == null || !itemsNode.isArray()) {
            return SettingDtos.SmallQuestionRateAnalysis.builder()
                    .message("七天未返回小题得分率表格。")
                    .subject(km)
                    .classMatched(false)
                    .questionCount(0)
                    .availableColumns(List.of())
                    .questions(List.of())
                    .weakQuestions(List.of())
                    .build();
        }

        List<String> columns = smallQuestionColumns(headersNode);
        int schoolIndex = findSchoolColumnIndex(columns);
        int classIndex = findClassColumnIndex(columns, localClassCode, orgCodes);
        int targetIndex = classIndex >= 0 ? classIndex : Math.max(schoolIndex, 0);
        boolean classMatched = classIndex >= 0;
        String schoolTitle = titleAt(columns, schoolIndex);
        String classTitle = titleAt(columns, classIndex);
        String targetTitle = titleAt(columns, targetIndex);

        List<SettingDtos.SmallQuestionRateItem> questions = new ArrayList<>();
        for (JsonNode item : itemsNode) {
            SettingDtos.SmallQuestionRateItem rateItem = toSmallQuestionRateItem(item, schoolIndex, classIndex, targetIndex, classMatched);
            if (rateItem != null) {
                questions.add(rateItem);
            }
        }

        List<SettingDtos.SmallQuestionRateItem> weakQuestions = questions.stream()
                .filter(item -> item.getTargetRate() != null)
                .sorted(Comparator
                        .comparing(SettingDtos.SmallQuestionRateItem::getTargetRate, BigDecimal::compareTo)
                        .thenComparing(SettingDtos.SmallQuestionRateItem::getRateGap, Comparator.nullsLast(BigDecimal::compareTo))
                        .thenComparing(item -> item.getNo() == null ? Integer.MAX_VALUE : item.getNo()))
                .limit(8)
                .toList();

        String message = classMatched
                ? "已拉取小题得分率，并匹配到班级列 " + classTitle + "。"
                : "已拉取小题得分率，未匹配到班级列，当前使用全校列分析。";
        return SettingDtos.SmallQuestionRateAnalysis.builder()
                .message(message)
                .subject(km)
                .schoolColumnTitle(schoolTitle)
                .classColumnTitle(classTitle)
                .targetColumnTitle(targetTitle)
                .classMatched(classMatched)
                .questionCount(questions.size())
                .availableColumns(columns)
                .questions(questions)
                .weakQuestions(weakQuestions)
                .build();
    }

    private SettingDtos.SmallQuestionRateItem toSmallQuestionRateItem(JsonNode item,
                                                                      int schoolIndex,
                                                                      int classIndex,
                                                                      int targetIndex,
                                                                      boolean classMatched) {
        String th = firstText(item, List.of("Th", "th", "QuestionNo", "questionNo"));
        Integer no = intValue(item.path("Th"));
        if (no == null) {
            no = intValue(item.path("Id"));
        }
        BigDecimal fullScore = decimalField(item, "FullScore", "fullScore");
        BigDecimal difficulty = decimalField(item, "Difficulty", "difficulty");
        BigDecimal discriminative = decimalField(item, "Discriminative", "discriminative");
        JsonNode thItems = item.path("ThItems");
        JsonNode schoolItem = columnItem(thItems, schoolIndex);
        JsonNode classItem = columnItem(thItems, classIndex);
        JsonNode targetItem = columnItem(thItems, targetIndex);
        BigDecimal schoolAvg = rateAvg(schoolItem);
        BigDecimal schoolRate = ratePercent(schoolItem, fullScore);
        BigDecimal classAvg = rateAvg(classItem);
        BigDecimal classRate = ratePercent(classItem, fullScore);
        BigDecimal targetAvg = rateAvg(targetItem);
        BigDecimal targetRate = ratePercent(targetItem, fullScore);
        BigDecimal gap = classMatched && classRate != null && schoolRate != null
                ? round(classRate.subtract(schoolRate), 2)
                : null;
        String okAndRate = firstText(targetItem, List.of("OkAndRate", "okAndRate"));
        String errorAndRate = firstText(targetItem, List.of("ErrorAndRate", "errorAndRate"));
        if (blank(okAndRate)) {
            okAndRate = firstText(schoolItem, List.of("OkAndRate", "okAndRate"));
        }
        if (blank(errorAndRate)) {
            errorAndRate = firstText(schoolItem, List.of("ErrorAndRate", "errorAndRate"));
        }
        return SettingDtos.SmallQuestionRateItem.builder()
                .th(th)
                .no(no)
                .itemType(firstText(item, List.of("ItemType", "itemType", "QuestionType", "questionType")))
                .fullScore(fullScore)
                .difficulty(difficulty)
                .discriminative(discriminative)
                .schoolAvg(round(schoolAvg, 2))
                .schoolRate(round(schoolRate, 2))
                .classAvg(round(classAvg, 2))
                .classRate(round(classRate, 2))
                .targetAvg(round(targetAvg, 2))
                .targetRate(round(targetRate, 2))
                .rateGap(gap)
                .okAndRate(blank(okAndRate) ? "-" : okAndRate)
                .errorAndRate(blank(errorAndRate) ? "-" : errorAndRate)
                .level(rateLevel(targetRate, gap))
                .tone(rateTone(targetRate, gap))
                .analysis(rateAnalysisText(targetRate, gap, classMatched))
                .build();
    }

    private List<String> smallQuestionColumns(JsonNode headersNode) {
        if (headersNode == null || !headersNode.isArray()) {
            return List.of();
        }
        List<String> columns = new ArrayList<>();
        for (JsonNode header : headersNode) {
            String title = firstText(header, List.of("Title", "title", "Name", "name"));
            JsonNode children = header.path("Children");
            if (children.isArray() && !children.isEmpty() && !blank(title)) {
                columns.add(title.trim());
            }
        }
        return columns;
    }

    private int findSchoolColumnIndex(List<String> columns) {
        for (int index = 0; index < columns.size(); index++) {
            String normalized = normalizeColumnTitle(columns.get(index));
            if ("全校".equals(normalized) || "学校".equals(normalized) || "校均".equals(normalized)) {
                return index;
            }
        }
        return columns.isEmpty() ? -1 : 0;
    }

    private int findClassColumnIndex(List<String> columns, String localClassCode, List<String> orgCodes) {
        Set<String> candidates = classColumnCandidates(localClassCode, orgCodes);
        if (candidates.isEmpty()) {
            return -1;
        }
        for (int index = 0; index < columns.size(); index++) {
            String normalized = normalizeColumnTitle(columns.get(index));
            if (candidates.contains(normalized)) {
                return index;
            }
        }
        return -1;
    }

    private Set<String> classColumnCandidates(String localClassCode, List<String> orgCodes) {
        Set<String> candidates = new java.util.LinkedHashSet<>();
        appendClassColumnCandidate(candidates, localClassCode);
        if (!blank(localClassCode)) {
            appendClassColumnCandidate(candidates, localClassCode.replaceFirst("(?i)^MJ", ""));
            appendClassColumnCandidate(candidates, mapRemoteClassCode(localClassCode));
        }
        List<String> normalizedOrgCodes = Optional.ofNullable(orgCodes).orElse(List.of()).stream()
                .map(this::normalizeValue)
                .filter(code -> !blank(code))
                .distinct()
                .toList();
        if (blank(localClassCode) && normalizedOrgCodes.size() != 1) {
            return candidates;
        }
        Map<String, String> remoteToLocal = new LinkedHashMap<>();
        sevenDayProperties.getClassCodeMap().forEach((local, remote) -> {
            if (!blank(local) && !blank(remote)) {
                remoteToLocal.put(normalizeColumnTitle(remote), local);
            }
        });
        for (String orgCode : normalizedOrgCodes) {
            appendClassColumnCandidate(candidates, orgCode);
            String local = remoteToLocal.get(normalizeColumnTitle(orgCode));
            appendClassColumnCandidate(candidates, local);
            if (!blank(local)) {
                appendClassColumnCandidate(candidates, local.replaceFirst("(?i)^MJ", ""));
            }
        }
        return candidates;
    }

    private void appendClassColumnCandidate(Set<String> candidates, String value) {
        String normalized = normalizeColumnTitle(value);
        if (!normalized.isBlank()) {
            candidates.add(normalized);
        }
    }

    private String normalizeColumnTitle(String value) {
        return normalizeValue(value)
                .replace("班", "")
                .replaceAll("[^\\p{IsHan}A-Za-z0-9]", "")
                .toUpperCase(Locale.ROOT);
    }

    private String titleAt(List<String> columns, int index) {
        return index >= 0 && index < columns.size() ? columns.get(index) : "";
    }

    private JsonNode columnItem(JsonNode thItems, int index) {
        if (thItems == null || !thItems.isArray() || index < 0 || index >= thItems.size()) {
            return null;
        }
        return thItems.get(index);
    }

    private BigDecimal rateAvg(JsonNode item) {
        return decimalField(item, "Avg", "avg", "Average", "average");
    }

    private BigDecimal ratePercent(JsonNode item, BigDecimal fullScore) {
        BigDecimal rate = decimalField(item, "Rate", "rate", "ScoreRate", "scoreRate");
        if (rate != null) {
            return rate;
        }
        BigDecimal avg = rateAvg(item);
        if (avg == null || fullScore == null || fullScore.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return avg.multiply(BigDecimal.valueOf(100)).divide(fullScore, 2, java.math.RoundingMode.HALF_UP);
    }

    private BigDecimal decimalField(JsonNode node, String... fields) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        for (String field : fields) {
            BigDecimal value = decimalValue(node.path(field));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private BigDecimal round(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private String rateTone(BigDecimal targetRate, BigDecimal gap) {
        if (targetRate == null) {
            return "neutral";
        }
        if (targetRate.compareTo(BigDecimal.valueOf(40)) < 0) {
            return "danger";
        }
        if (targetRate.compareTo(BigDecimal.valueOf(60)) < 0) {
            return "warning";
        }
        if (gap != null && gap.compareTo(BigDecimal.valueOf(-8)) < 0) {
            return "warning";
        }
        return "good";
    }

    private String rateLevel(BigDecimal targetRate, BigDecimal gap) {
        if (targetRate == null) {
            return "待补充";
        }
        if (targetRate.compareTo(BigDecimal.valueOf(40)) < 0) {
            return "高风险";
        }
        if (targetRate.compareTo(BigDecimal.valueOf(60)) < 0) {
            return "需讲评";
        }
        if (gap != null && gap.compareTo(BigDecimal.valueOf(-8)) < 0) {
            return "低于全校";
        }
        return "相对稳定";
    }

    private String rateAnalysisText(BigDecimal targetRate, BigDecimal gap, boolean classMatched) {
        if (targetRate == null) {
            return "七天未返回该题得分率。";
        }
        String rateText = targetRate.stripTrailingZeros().toPlainString() + "%";
        if (!classMatched || gap == null) {
            return "全校得分率 " + rateText + "，可作为讲评优先级参考。";
        }
        String gapText = gap.abs().stripTrailingZeros().toPlainString() + " 个百分点";
        if (gap.compareTo(BigDecimal.ZERO) < 0) {
            return "本班得分率 " + rateText + "，低于全校 " + gapText + "。";
        }
        if (gap.compareTo(BigDecimal.ZERO) > 0) {
            return "本班得分率 " + rateText + "，高于全校 " + gapText + "。";
        }
        return "本班得分率 " + rateText + "，与全校基本持平。";
    }

    private JsonNode fetchStudentPaperImages(Session client,
                                             String token,
                                             String examRuCode,
                                             String examGuid,
                                             String studentCode,
                                             String km,
                                             String guid) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("examRuCode", examRuCode);
        payload.put("examGuid", examGuid);
        payload.put("StudentCode", studentCode);
        payload.put("studentCode", studentCode);
        payload.put("Km", km);
        payload.put("km", km);
        payload.put("token", token);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(client.baseUrl() + "/fx/ComprehensiveScore/StudentPaperImages"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json;charset=UTF-8")
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", client.baseUrl())
                .header("Referer", client.baseUrl() + "/")
                .header("guid", blank(guid) ? requestGuid() : guid.trim());
        if (!blank(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("token", token);
        }
        HttpRequest httpRequest = builder.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload))).build();
        HttpResponse<String> response = client.http().send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天答题卡接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private List<String> extractPaperImageUrls(JsonNode response) {
        JsonNode papers = response.path("data").path("Papers");
        if (!papers.isArray()) {
            return List.of();
        }
        List<String> urls = new ArrayList<>();
        papers.forEach(item -> {
            if (item.isTextual() && !item.asText("").isBlank()) {
                urls.add(item.asText());
            }
        });
        return urls;
    }

    private StudentPaperResolution resolvePaperStudentCode(Session client,
                                                           String token,
                                                           SettingDtos.SevenDayQuestionScoreRequest request,
                                                           List<String> orgCodes,
                                                           String km,
                                                           String studentName,
                                                           String hintedStudentCode,
                                                           String localClassCode) throws IOException, InterruptedException {
        String normalizedName = normalizeSearchText(studentName);
        String normalizedHintCode = normalizeSearchText(hintedStudentCode);
        String lookupName = blank(studentName) ? "" : studentName;
        List<Map<String, Object>> rows = blank(lookupName)
                ? fetchQuestionScoreRowsByCodeHint(client, token, request, orgCodes, km, hintedStudentCode)
                : fetchQuestionScoreRows(client, token, request, orgCodes, km, 1, 100, lookupName).rows();

        List<Map<String, Object>> candidates = rows.stream()
                .filter(row -> normalizedName.isBlank() || questionScoreStudentName(row).equals(normalizedName))
                .toList();
        if (candidates.isEmpty() && !normalizedName.isBlank()) {
            candidates = rows.stream()
                    .filter(row -> questionScoreStudentName(row).contains(normalizedName))
                    .toList();
        }
        if (candidates.isEmpty() && !normalizedHintCode.isBlank()) {
            candidates = rows.stream()
                    .filter(row -> normalizeSearchText(questionScoreStudentCode(row)).equals(normalizedHintCode))
                    .toList();
        }
        if (candidates.isEmpty()) {
            return StudentPaperResolution.empty();
        }

        List<Map<String, Object>> classMatched = candidates.stream()
                .filter(row -> questionScoreClassMatches(row, localClassCode, orgCodes))
                .toList();
        if (!classMatched.isEmpty()) {
            candidates = classMatched;
        }

        if (!normalizedHintCode.isBlank()) {
            Optional<Map<String, Object>> codeMatched = candidates.stream()
                    .filter(row -> normalizeSearchText(questionScoreStudentCode(row)).equals(normalizedHintCode))
                    .findFirst();
            if (codeMatched.isPresent()) {
                return studentPaperResolution(codeMatched.get());
            }
        }
        return studentPaperResolution(candidates.get(0));
    }

    private QuestionScoreQueryResult fetchQuestionScoreRows(Session client,
                                                            String token,
                                                            SettingDtos.SevenDayQuestionScoreRequest request,
                                                            List<String> orgCodes,
                                                            String km,
                                                            int pageIndex,
                                                            int pageSize,
                                                            String studentName) throws IOException, InterruptedException {
        if (blank(studentName)) {
            JsonNode response = fetchQuestionScoreAnalysis(client, token, request, orgCodes, km, pageIndex, pageSize);
            List<Map<String, Object>> rows = extractQuestionScoreRows(response);
            return new QuestionScoreQueryResult(rows, response, questionScoreTotal(response));
        }

        int scanPageSize = Math.max(pageSize, 100);
        int scanPageIndex = 1;
        int maxPages = 20;
        List<Map<String, Object>> matchedRows = new ArrayList<>();
        JsonNode firstResponse = null;
        Integer total = null;
        while (scanPageIndex <= maxPages) {
            JsonNode response = fetchQuestionScoreAnalysis(client, token, request, orgCodes, km, scanPageIndex, scanPageSize);
            if (firstResponse == null) {
                firstResponse = response;
                total = questionScoreTotal(response);
                if (total != null) {
                    maxPages = Math.min(maxPages, Math.max(1, (int) Math.ceil(total / (double) scanPageSize)));
                }
            }
            List<Map<String, Object>> pageRows = extractQuestionScoreRows(response);
            matchedRows.addAll(filterQuestionScoreRows(pageRows, studentName));
            if (pageRows.size() < scanPageSize) {
                break;
            }
            scanPageIndex++;
        }
        return new QuestionScoreQueryResult(matchedRows, firstResponse, total);
    }

    private List<Map<String, Object>> fetchQuestionScoreRowsByCodeHint(Session client,
                                                                       String token,
                                                                       SettingDtos.SevenDayQuestionScoreRequest request,
                                                                       List<String> orgCodes,
                                                                       String km,
                                                                       String hintedStudentCode) throws IOException, InterruptedException {
        String normalizedHintCode = normalizeSearchText(hintedStudentCode);
        if (normalizedHintCode.isBlank()) {
            return List.of();
        }
        int scanPageSize = 100;
        int scanPageIndex = 1;
        int maxPages = 20;
        List<Map<String, Object>> matchedRows = new ArrayList<>();
        while (scanPageIndex <= maxPages) {
            JsonNode response = fetchQuestionScoreAnalysis(client, token, request, orgCodes, km, scanPageIndex, scanPageSize);
            if (scanPageIndex == 1) {
                Integer total = questionScoreTotal(response);
                if (total != null) {
                    maxPages = Math.min(maxPages, Math.max(1, (int) Math.ceil(total / (double) scanPageSize)));
                }
            }
            List<Map<String, Object>> pageRows = extractQuestionScoreRows(response);
            matchedRows.addAll(pageRows.stream()
                    .filter(row -> normalizeSearchText(questionScoreStudentCode(row)).equals(normalizedHintCode))
                    .toList());
            if (!matchedRows.isEmpty() || pageRows.size() < scanPageSize) {
                break;
            }
            scanPageIndex++;
        }
        return matchedRows;
    }

    private Integer questionScoreTotal(JsonNode response) {
        return firstInteger(response, List.of(
                List.of("data", "total"),
                List.of("data", "Total"),
                List.of("data", "Table", "TotalCount"),
                List.of("data", "Table", "Total"),
                List.of("total"),
                List.of("Total")
        ));
    }

    private List<Map<String, Object>> extractQuestionScoreRows(JsonNode response) {
        JsonNode rowsNode = firstArray(response, List.of(
                List.of("data", "list"),
                List.of("data", "List"),
                List.of("data", "items"),
                List.of("data", "Items"),
                List.of("data", "rows"),
                List.of("data", "Rows"),
                List.of("data", "Table", "Items"),
                List.of("data", "Table", "Rows"),
                List.of("list"),
                List.of("rows")
        ));
        if (rowsNode == null) {
            rowsNode = deepestUsefulArray(response);
        }
        if (rowsNode == null || !rowsNode.isArray()) {
            return List.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (JsonNode row : rowsNode) {
            if (row.isObject()) {
                rows.add(objectMapper.convertValue(row, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {}));
            }
        }
        return rows;
    }

    private List<Map<String, Object>> filterQuestionScoreRows(List<Map<String, Object>> rows, String studentNameOrCode) {
        String keyword = normalizeValue(studentNameOrCode);
        if (keyword.isBlank()) {
            return rows;
        }
        String normalizedKeyword = normalizeSearchText(keyword);
        return rows.stream()
                .filter(row -> questionScoreStudentName(row).contains(normalizedKeyword)
                        || normalizeSearchText(questionScoreStudentCode(row)).contains(normalizedKeyword))
                .toList();
    }

    private String questionScoreStudentName(Map<String, Object> row) {
        List<String> fields = List.of("StudentName", "studentName", "Name", "name", "Xm", "xm", "Student");
        for (String field : fields) {
            Object value = row.get(field);
            if (value != null && !String.valueOf(value).isBlank()) {
                return normalizeSearchText(String.valueOf(value));
            }
        }
        return "";
    }

    private String questionScoreStudentCode(Map<String, Object> row) {
        return rowText(row, "StudentCode", "studentCode", "Code", "code", "Ksh", "ksh", "ExamNo", "examNo");
    }

    private StudentPaperResolution studentPaperResolution(Map<String, Object> row) {
        return new StudentPaperResolution(
                questionScoreStudentCode(row),
                rowText(row, "StudentName", "studentName", "Name", "name", "Xm", "xm", "Student"),
                rowText(row, "ClassName", "className", "OrgName", "orgName", "ClassCode", "classCode", "OrgCode", "orgCode")
        );
    }

    private boolean questionScoreClassMatches(Map<String, Object> row, String localClassCode, List<String> orgCodes) {
        Set<String> candidates = classColumnCandidates(localClassCode, orgCodes);
        if (candidates.isEmpty()) {
            return true;
        }
        String classText = rowText(row, "ClassName", "className", "OrgName", "orgName", "ClassCode", "classCode", "OrgCode", "orgCode");
        if (blank(classText)) {
            return true;
        }
        String normalizedClassText = normalizeColumnTitle(classText);
        if (candidates.contains(normalizedClassText)) {
            return true;
        }
        return candidates.stream()
                .anyMatch(candidate -> normalizedClassText.contains(candidate) || candidate.contains(normalizedClassText));
    }

    private String rowText(Map<String, Object> row, String... fields) {
        if (row == null) {
            return "";
        }
        for (String field : fields) {
            Object value = row.get(field);
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value).trim();
            }
        }
        return "";
    }

    private String normalizeSearchText(String value) {
        return normalizeValue(value).replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    private record QuestionScoreQueryResult(List<Map<String, Object>> rows, JsonNode raw, Integer total) {
    }

    private record StudentPaperResolution(String studentCode, String studentName, String className) {
        private static StudentPaperResolution empty() {
            return new StudentPaperResolution("", "", "");
        }
    }

    private JsonNode firstArray(JsonNode root, List<List<String>> paths) {
        for (List<String> path : paths) {
            JsonNode node = path(root, path);
            if (node.isArray()) {
                return node;
            }
        }
        return null;
    }

    private List<JsonNode> extractScoreItems(JsonNode response) {
        List<List<String>> paths = List.of(
                List.of("data", "Table", "Items"),
                List.of("data", "Table", "items"),
                List.of("data", "Table", "List"),
                List.of("data", "Table", "list"),
                List.of("data", "Table", "Rows"),
                List.of("data", "Table", "rows"),
                List.of("data", "Items"),
                List.of("data", "items"),
                List.of("data", "List"),
                List.of("data", "list"),
                List.of("data", "Rows"),
                List.of("data", "rows"),
                List.of("Table", "Items"),
                List.of("Table", "items"),
                List.of("Table", "List"),
                List.of("Table", "list"),
                List.of("Items"),
                List.of("items"),
                List.of("List"),
                List.of("list"),
                List.of("Rows"),
                List.of("rows")
        );
        for (List<String> path : paths) {
            List<JsonNode> rows = scoreRows(path(response, path));
            if (!rows.isEmpty()) {
                return rows;
            }
        }
        return scoreRows(deepestScoreArray(response, 0, new java.util.HashSet<>()));
    }

    private List<JsonNode> scoreRows(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<JsonNode> rows = new ArrayList<>();
        for (JsonNode item : node) {
            if (isScoreRow(item)) {
                rows.add(item);
            }
        }
        return rows;
    }

    private boolean isScoreRow(JsonNode node) {
        if (node == null || !node.isObject()) {
            return false;
        }
        return hasAny(node, "StudentCode", "studentCode", "StudentName", "studentName")
                || node.has("JiFenKmItems")
                || node.has("TotalKmItem");
    }

    private boolean hasAny(JsonNode node, String... fields) {
        for (String field : fields) {
            if (node.has(field)) {
                return true;
            }
        }
        return false;
    }

    private JsonNode deepestScoreArray(JsonNode node, int depth, Set<JsonNode> visited) {
        if (node == null || node.isMissingNode() || node.isNull() || depth > 10 || visited.contains(node)) {
            return null;
        }
        visited.add(node);
        if (node.isArray()) {
            if (!scoreRows(node).isEmpty()) {
                return node;
            }
            for (JsonNode item : node) {
                JsonNode candidate = deepestScoreArray(item, depth + 1, visited);
                if (candidate != null) {
                    return candidate;
                }
            }
            return null;
        }
        if (node.isObject()) {
            for (JsonNode child : node) {
                JsonNode candidate = deepestScoreArray(child, depth + 1, visited);
                if (candidate != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private JsonNode deepestUsefulArray(JsonNode root) {
        return deepestUsefulArray(root, 0, new java.util.HashSet<>());
    }

    private JsonNode deepestUsefulArray(JsonNode node, int depth, Set<JsonNode> visited) {
        if (node == null || node.isMissingNode() || node.isNull() || depth > 8 || visited.contains(node)) {
            return null;
        }
        visited.add(node);
        if (node.isArray()) {
            if (!node.isEmpty() && node.get(0).isObject()) {
                return node;
            }
            for (JsonNode item : node) {
                JsonNode candidate = deepestUsefulArray(item, depth + 1, visited);
                if (candidate != null) {
                    return candidate;
                }
            }
            return null;
        }
        if (node.isObject()) {
            for (JsonNode child : node) {
                JsonNode candidate = deepestUsefulArray(child, depth + 1, visited);
                if (candidate != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private Integer firstInteger(JsonNode root, List<List<String>> paths) {
        for (List<String> path : paths) {
            Integer value = intValue(path(root, path));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private JsonNode path(JsonNode root, List<String> fields) {
        JsonNode current = root;
        for (String field : fields) {
            current = current.path(field);
        }
        return current;
    }

    private List<String> normalizeOrgCodes(List<String> rawOrgCodes, String localClassCode) {
        if (rawOrgCodes != null && !rawOrgCodes.isEmpty()) {
            return rawOrgCodes.stream()
                    .map(this::normalizeValue)
                    .filter(code -> !blank(code))
                    .distinct()
                    .toList();
        }
        List<String> localClassCodes = normalizeClassCodes(localClassCode);
        return mapRemoteClassCodes(localClassCodes);
    }

    private int normalizePageIndex(Integer pageIndex) {
        if (pageIndex == null || pageIndex < 1) {
            return 1;
        }
        return pageIndex;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            return 10;
        }
        return Math.min(pageSize, 100);
    }

    private String currentSchoolYearStart() {
        LocalDate now = LocalDate.now();
        int year = now.getMonthValue() >= 8 ? now.getYear() : now.getYear() - 1;
        return LocalDate.of(year, 8, 1).toString();
    }

    private String currentSchoolYearEnd() {
        LocalDate now = LocalDate.now();
        int year = now.getMonthValue() >= 8 ? now.getYear() + 1 : now.getYear();
        return LocalDate.of(year, 7, 31).toString();
    }

    private String requestGuid() {
        return "sdg" + Long.toString(System.currentTimeMillis(), 36);
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, Math.max(0, maxLength)) + "...";
    }

    private String mapRemoteClassCode(String classCode) {
        if (blank(classCode)) {
            return "";
        }
        String generatedCode = generatedRemoteClassCode(classCode, classGradeCode(classCode));
        if (!blank(generatedCode)) {
            return generatedCode;
        }
        return Optional.ofNullable(sevenDayProperties.getClassCodeMap().get(classCode)).orElse(classCode);
    }

    private List<String> mapRemoteClassCodes(List<String> classCodes) {
        return classCodes.stream()
                .map(this::mapRemoteClassCode)
                .filter(code -> !blank(code))
                .distinct()
                .toList();
    }

    private List<String> allConfiguredRemoteClassCodes() {
        if (sevenDayProperties.getClassCodeMap() == null || sevenDayProperties.getClassCodeMap().isEmpty()) {
            return List.of();
        }
        return sevenDayProperties.getClassCodeMap().entrySet().stream()
                .map(entry -> {
                    String generated = generatedRemoteClassCode(entry.getKey(), classGradeCode(entry.getKey()));
                    return blank(generated) ? entry.getValue() : generated;
                })
                .map(this::normalizeValue)
                .filter(code -> !blank(code))
                .distinct()
                .toList();
    }

    /**
     * Standard local class codes are stable across school years; only their
     * grade prefix changes. Ignore a stale G1/G2 value from an older deploy.
     */
    private String generatedRemoteClassCode(String localClassCode) {
        return generatedRemoteClassCode(localClassCode, sevenDayProperties.getGrade());
    }

    private String generatedRemoteClassCode(String localClassCode, String configuredGrade) {
        String normalized = normalizeValue(localClassCode).toUpperCase(Locale.ROOT);
        String grade = normalizeValue(configuredGrade).toUpperCase(Locale.ROOT);
        if (blank(grade)) {
            grade = "G2";
        }
        if (normalized.matches("MJ25\\d{2}")) {
            int classNumber = Integer.parseInt(normalized.substring(4));
            if (classNumber >= 1 && classNumber <= 5) {
                return grade + (20 + classNumber);
            }
        }
        if (normalized.matches("25\\d{2}")) {
            return grade + normalized.substring(2);
        }
        if ("2051".equals(normalized)) {
            return grade + "01";
        }
        return "";
    }

    private String classGradeCode(String classCode) {
        if (blank(classCode)) {
            return sevenDayProperties.getGrade();
        }
        return classRoomRepository.findByClassCode(classCode)
                .map(ClassRoomEntity::getGradeCode)
                .filter(code -> !blank(code))
                .orElse(sevenDayProperties.getGrade());
    }

    private List<String> syncGradeCodes(List<String> localClassCodes) {
        Set<String> grades = new java.util.LinkedHashSet<>();
        if (localClassCodes != null && !localClassCodes.isEmpty()) {
            localClassCodes.stream()
                    .map(this::classGradeCode)
                    .map(this::normalizeValue)
                    .filter(code -> !blank(code))
                    .forEach(grades::add);
        } else {
            classRoomRepository.findAllOrdered().stream()
                    .map(ClassRoomEntity::getGradeCode)
                    .map(this::normalizeValue)
                    .filter(code -> !blank(code))
                    .forEach(grades::add);
        }
        if (grades.isEmpty()) {
            grades.add(normalizeValue(sevenDayProperties.getGrade()));
        }
        return grades.stream().filter(code -> !blank(code)).toList();
    }

    private int normalizeExamCount(Integer recentExamCount) {
        if (recentExamCount == null || recentExamCount < 1) {
            return 5;
        }
        return Math.min(recentExamCount, 20);
    }

    private boolean includeUnpublished(SettingDtos.SevenDaySyncRequest request) {
        return request == null || request.getIncludeUnpublished() == null || Boolean.TRUE.equals(request.getIncludeUnpublished());
    }

    private boolean includeQuestionScores(SettingDtos.SevenDaySyncRequest request) {
        return request == null || request.getIncludeQuestionScores() == null || Boolean.TRUE.equals(request.getIncludeQuestionScores());
    }

    private List<String> selectedQuestionScoreSubjects(SettingDtos.SevenDaySyncRequest request) {
        if (request == null || request.getQuestionScoreSubjects() == null || request.getQuestionScoreSubjects().isEmpty()) {
            return SUBJECTS.stream().filter(subject -> !"总分".equals(subject)).toList();
        }
        Set<String> allowed = Set.copyOf(SUBJECTS);
        return request.getQuestionScoreSubjects().stream()
                .map(this::normalizeValue)
                .filter(subject -> allowed.contains(subject) && !"总分".equals(subject))
                .distinct()
                .toList();
    }

    private String normalizeClassCode(String classCode) {
        return blank(classCode) ? "" : classCode.trim();
    }

    private List<String> normalizeClassCodes(String classCode) {
        String normalized = normalizeClassCode(classCode);
        if (blank(normalized)) {
            return List.of();
        }

        List<String> classCodes = new ArrayList<>();
        for (String token : normalized.split("[,，\\s]+")) {
            appendExpandedClassCodes(classCodes, token.trim());
        }
        return classCodes.stream().distinct().toList();
    }

    private void appendExpandedClassCodes(List<String> classCodes, String token) {
        if (blank(token)) {
            return;
        }
        if ("标准班组".equals(token)) {
            classCodes.addAll(STANDARD_CLASS_CODES);
            return;
        }
        if ("扩展班组".equals(token) || "扩展班".equals(token)) {
            classCodes.addAll(EXTENDED_CLASS_CODES);
            return;
        }

        Matcher matcher = CLASS_RANGE_PATTERN.matcher(token);
        if (matcher.matches()) {
            String prefix = matcher.group(1) == null ? "" : matcher.group(1);
            int start = Integer.parseInt(matcher.group(2));
            int end = Integer.parseInt(matcher.group(3));
            if (end >= start && end - start <= 100) {
                classCodes.addAll(buildClassCodeRange(prefix, start, end));
                return;
            }
        }

        classCodes.add(token);
    }

    private String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        String value = node.path(field).asText("");
        if (!value.isBlank()) {
            return value;
        }
        var fields = node.fieldNames();
        while (fields.hasNext()) {
            String actualField = fields.next();
            if (actualField.equalsIgnoreCase(field)) {
                return node.path(actualField).asText("");
            }
        }
        return "";
    }

    private String firstText(JsonNode node, List<String> fields) {
        for (String field : fields) {
            String value = text(node, field);
            if (!blank(value)) {
                return value.trim();
            }
        }
        return "";
    }

    private String firstTextAtPaths(JsonNode node, List<String> paths) {
        for (String pathText : paths) {
            JsonNode current = node;
            for (String field : pathText.split("\\.")) {
                current = current.path(field);
            }
            String value = current.asText("");
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private String nodeKeys(JsonNode node) {
        if (node == null || !node.isObject()) {
            return node == null || node.isMissingNode() ? "缺失" : node.getNodeType().name();
        }
        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        return keys.isEmpty() ? "[]" : String.join(",", keys);
    }

    private String normalizeValue(String value) {
        return value == null ? "" : value.trim();
    }

    private Integer intValue(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String text = node.asText("");
        if (text.isBlank()) {
            return null;
        }
        Matcher matcher = INTEGER_VALUE_PATTERN.matcher(text.replace(",", ""));
        if (!matcher.find()) {
            return null;
        }
        return Integer.parseInt(matcher.group());
    }

    private BigDecimal decimalValue(String value) {
        if (blank(value)) {
            return null;
        }
        Matcher matcher = DECIMAL_VALUE_PATTERN.matcher(value.replace(",", ""));
        if (!matcher.find()) {
            return null;
        }
        return new BigDecimal(matcher.group());
    }

    private BigDecimal decimalValue(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return decimalValue(node.asText(""));
    }

    private LocalDate extractExamDate(JsonNode examNode) {
        List<String> candidates = List.of(
                text(examNode, "ExamDate"),
                text(examNode, "Name"),
                text(examNode, "StartTime")
        );
        for (String candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            Matcher matcher = DATE_PATTERN.matcher(candidate);
            if (matcher.find()) {
                return LocalDate.parse(matcher.group(), DATE_FORMATTER);
            }
        }
        return LocalDate.now();
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private byte[] compressedVisionImageBytes(byte[] originalBytes) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(originalBytes));
        if (source == null) {
            throw new IOException("图片格式无法解析");
        }
        int width = source.getWidth();
        int height = source.getHeight();
        double scale = Math.min(1.0, (double) VISION_IMAGE_MAX_EDGE / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.drawImage(source, 0, 0, targetWidth, targetHeight, java.awt.Color.WHITE, null);
        graphics.dispose();

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ImageOutputStream imageOutput = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(imageOutput);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(VISION_IMAGE_JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(target, null, null), param);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }

    private String inferImageMimeType(String url) {
        String lower = url == null ? "" : url.toLowerCase();
        if (lower.contains(".png")) {
            return "image/png";
        }
        if (lower.contains(".webp")) {
            return "image/webp";
        }
        if (lower.contains(".gif")) {
            return "image/gif";
        }
        return "image/jpeg";
    }

    private String mask(String value) {
        if (blank(value) || value.length() <= 4) {
            return value;
        }
        return value.substring(0, 3) + "****" + value.substring(value.length() - 2);
    }

    private static final class ScoreDraft {
        private String studentCode;
        private String studentName;
        private String className;
        private BigDecimal chineseScore;
        private BigDecimal mathScore;
        private BigDecimal englishScore;
        private BigDecimal physicsScore;
        private BigDecimal chemistryScore;
        private BigDecimal biologyScore;
        private BigDecimal historyScore;
        private BigDecimal politicsScore;
        private BigDecimal geographyScore;
        private BigDecimal totalScore;
        private Integer classRank;
        private Integer gradeRank;

        private String className() {
            return className;
        }
    }
}
