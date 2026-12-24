package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.config.AiReviewProperties;
import top.itfswl.sevendg.dto.AiAnalysisDtos;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.entity.AiReviewConfigEntity;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.ExamScoreEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.AiReviewConfigRepository;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.ExamScoreRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.AiAnalysisService;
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
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AiAnalysisServiceImpl implements AiAnalysisService {

    private static final String DEFAULT_TEXT_API_BASE_URL = "https://api.deepseek.com";
    private static final String DEFAULT_VISION_API_BASE_URL = "https://api.openai.com/v1";
    private static final int VISION_IMAGE_MAX_EDGE = 1600;
    private static final float VISION_IMAGE_JPEG_QUALITY = 0.72f;

    private static final List<SubjectDef> SUBJECTS = List.of(
            new SubjectDef("chinese", "语文", ExamScoreEntity::getChineseScore),
            new SubjectDef("math", "数学", ExamScoreEntity::getMathScore),
            new SubjectDef("english", "英语", ExamScoreEntity::getEnglishScore),
            new SubjectDef("physics", "物理", ExamScoreEntity::getPhysicsScore),
            new SubjectDef("chemistry", "化学", ExamScoreEntity::getChemistryScore),
            new SubjectDef("biology", "生物", ExamScoreEntity::getBiologyScore),
            new SubjectDef("history", "历史", ExamScoreEntity::getHistoryScore),
            new SubjectDef("politics", "政治", ExamScoreEntity::getPoliticsScore),
            new SubjectDef("geography", "地理", ExamScoreEntity::getGeographyScore)
    );

    private final UserRepository userRepository;
    private final ClassRoomRepository classRoomRepository;
    private final StudentRepository studentRepository;
    private final ExamScoreRepository examScoreRepository;
    private final AiReviewConfigRepository aiReviewConfigRepository;
    private final CredentialCipherService credentialCipherService;
    private final SevenDaySyncService sevenDaySyncService;
    private final AiReviewProperties aiReviewProperties;
    private final ObjectMapper objectMapper;

    @Override
    public AiAnalysisDtos.AnalysisOptions options(Long currentUserId, String classCode) {
        UserEntity user = requiredUser(currentUserId);
        String effectiveClassCode = effectiveClassCode(user, normalize(classCode));
        List<ClassRoomEntity> classRooms = accessibleClasses(user);
        List<StudentEntity> students = effectiveClassCode.isBlank()
                ? List.of()
                : studentRepository.findByClassCode(effectiveClassCode);
        List<ExamScoreEntity> scores = loadAccessibleScores(user, effectiveClassCode, null);
        List<String> examNames = scores.stream()
                .map(score -> score.getExam().getExamName())
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();
        return AiAnalysisDtos.AnalysisOptions.builder()
                .classes(classRooms.stream().map(this::toClassOption).toList())
                .students(students.stream().map(this::toStudentOption).toList())
                .examNames(examNames)
                .subjects(SUBJECTS.stream().map(SubjectDef::label).toList())
                .build();
    }

    @Override
    public AiAnalysisDtos.AnalysisResponse analyze(Long currentUserId, AiAnalysisDtos.AnalysisRequest request) {
        UserEntity user = requiredUser(currentUserId);
        AiAnalysisDtos.AnalysisRequest safeRequest = request == null ? new AiAnalysisDtos.AnalysisRequest() : request;
        String examName = normalize(safeRequest.getExamName());
        if (examName.isBlank()) {
            throw new IllegalArgumentException("请选择考试后再生成 AI 分析");
        }
        String scope = normalize(safeRequest.getScope()).equalsIgnoreCase("STUDENT") ? "STUDENT" : "CLASS";
        String classCode = effectiveClassCode(user, normalize(safeRequest.getClassCode()));
        if ((user.getRoleType() == RoleType.ADMIN || user.getRoleType() == RoleType.DIRECTOR) && classCode.isBlank()) {
            throw new IllegalArgumentException("请先选择一个班级，再生成 AI 分析");
        }
        List<ExamScoreEntity> schoolScores = deduplicate(examScoreRepository.findForList(null, examName));
        List<ExamScoreEntity> classScores = deduplicate(loadAccessibleScores(user, classCode, examName));
        if (classScores.isEmpty()) {
            throw new IllegalArgumentException("当前班级和考试下没有可分析的成绩数据");
        }
        ClassRoomEntity classRoom = resolveClassRoom(user, classCode, classScores);
        ExamScoreEntity selectedScore = "STUDENT".equals(scope)
                ? resolveStudentScore(classScores, safeRequest)
                : null;

        AiAnalysisDtos.Evidence evidence = buildEvidence(scope, examName, classRoom, classScores, schoolScores, selectedScore, safeRequest);
        markAnswerSheetsVisionIndependent(evidence, loadVisionConfig());
        AiConfig config = loadAiConfig();
        if (!config.enabled() || config.apiKey().isBlank()) {
            return buildResponse(
                    false,
                    "DeepSeek API Key 未配置，请先在 .env 中配置 AI_REVIEW_API_KEY，或在设置页保存 AI 配置。",
                    config,
                    evidence,
                    fallbackMarkdown(evidence, "DeepSeek API Key 未配置"),
                    null
            );
        }

        try {
            AiProviderResult result = callTextAnalysis(config, evidence);
            return buildResponse(true, "AI 分析完成", config, evidence, result.markdown(), result.usage());
        } catch (Exception ex) {
            return buildResponse(
                    true,
                    "DeepSeek 调用失败，已返回本地诊断: " + ex.getMessage(),
                    config,
                    evidence,
                    fallbackMarkdown(evidence, ex.getMessage()),
                    null
            );
        }
    }

    @Override
    public AiAnalysisDtos.VisionAnalysisResponse analyzeVision(Long currentUserId, AiAnalysisDtos.VisionAnalysisRequest request) {
        UserEntity user = requiredUser(currentUserId);
        if (user.getRoleType() != RoleType.ADMIN && user.getRoleType() != RoleType.DIRECTOR && user.getRoleType() != RoleType.TEACHER) {
            throw new AccessDeniedException("当前账号无权使用 AI 图片识别");
        }
        AiAnalysisDtos.VisionAnalysisRequest safeRequest = request == null ? new AiAnalysisDtos.VisionAnalysisRequest() : request;
        String subject = normalize(safeRequest.getSubject());
        if (subject.isBlank()) {
            throw new IllegalArgumentException("缺少答题卡科目");
        }
        List<String> imageUrls = Optional.ofNullable(safeRequest.getImageUrls()).orElse(List.of()).stream()
                .map(this::normalize)
                .filter(url -> !url.isBlank())
                .toList();
        if (imageUrls.isEmpty()) {
            return AiAnalysisDtos.VisionAnalysisResponse.builder()
                    .configured(true)
                    .message("七天未返回该科答题卡图片")
                    .subject(subject)
                    .aiVisionSummary("")
                    .aiVisionStatus("七天未返回该科答题卡图片")
                    .build();
        }
        AiConfig config = loadVisionConfig();
        if (!config.enabled() || config.apiKey().isBlank()) {
            return AiAnalysisDtos.VisionAnalysisResponse.builder()
                    .configured(false)
                    .message("未配置 OpenAI 图片识别 Key")
                    .subject(subject)
                    .aiVisionSummary("")
                    .aiVisionStatus("未配置 OpenAI 图片识别 Key")
                    .build();
        }
        AiAnalysisDtos.AnswerSheetEvidence sheet = AiAnalysisDtos.AnswerSheetEvidence.builder()
                .subject(subject)
                .studentCode(normalize(safeRequest.getStudentCode()))
                .studentName(normalize(safeRequest.getStudentName()))
                .imageUrls(imageUrls)
                .note(normalize(safeRequest.getNote()))
                .build();
        try {
            AiProviderResult result = callVisionAnalysis(config, sheet, imageUrls);
            return AiAnalysisDtos.VisionAnalysisResponse.builder()
                    .configured(true)
                    .message("图片识别完成")
                    .subject(subject)
                    .aiVisionSummary(result.markdown())
                    .aiVisionStatus("图片识别完成")
                    .build();
        } catch (Exception ex) {
            String message = "图片识别失败: " + compactProviderError(ex.getMessage());
            return AiAnalysisDtos.VisionAnalysisResponse.builder()
                    .configured(true)
                    .message(message)
                    .subject(subject)
                    .aiVisionSummary("")
                    .aiVisionStatus(message)
                    .build();
        }
    }

    private AiAnalysisDtos.AnalysisResponse buildResponse(boolean configured,
                                                          String message,
                                                          AiConfig config,
                                                          AiAnalysisDtos.Evidence evidence,
                                                          String markdown,
                                                          AiAnalysisDtos.AiUsage usage) {
        AiAnalysisDtos.ScoreEvidence selectedStudent = evidence.getSelectedStudent();
        return AiAnalysisDtos.AnalysisResponse.builder()
                .configured(configured)
                .message(message)
                .providerName(config.providerName())
                .modelName(config.modelName())
                .scope(evidence.getScope())
                .examName(evidence.getExamName())
                .classCode(evidence.getClassCode())
                .className(evidence.getClassName())
                .studentCode(selectedStudent == null ? "" : selectedStudent.getStudentCode())
                .studentName(selectedStudent == null ? "" : selectedStudent.getStudentName())
                .markdown(markdown)
                .evidence(evidence)
                .usage(usage)
                .build();
    }

    private AiAnalysisDtos.Evidence buildEvidence(String scope,
                                                  String examName,
                                                  ClassRoomEntity classRoom,
                                                  List<ExamScoreEntity> classScores,
                                                  List<ExamScoreEntity> schoolScores,
                                                  ExamScoreEntity selectedScore,
                                                  AiAnalysisDtos.AnalysisRequest request) {
        Map<String, Map<String, Integer>> classSubjectRanks = subjectRanks(classScores);
        Map<String, Map<String, Integer>> schoolSubjectRanks = subjectRanks(schoolScores);
        List<AiAnalysisDtos.SubjectStat> subjectStats = subjectStats(classScores, schoolScores);
        List<String> classWeakSubjects = subjectStats.stream()
                .sorted(Comparator.comparing(stat -> gap(stat), Comparator.reverseOrder()))
                .limit(4)
                .map(AiAnalysisDtos.SubjectStat::getLabel)
                .toList();
        AiAnalysisDtos.ScoreEvidence selectedStudent = selectedScore == null
                ? null
                : toScoreEvidence(selectedScore, classSubjectRanks, schoolSubjectRanks);
        List<String> selectedWeakSubjects = selectedScore == null
                ? List.of()
                : studentWeakSubjects(selectedScore, subjectStats, classSubjectRanks);
        List<AiAnalysisDtos.SubjectEvaluation> subjectEvaluations = subjectEvaluations(
                subjectStats,
                selectedStudent,
                selectedWeakSubjects,
                classWeakSubjects
        );
        List<String> warnings = new ArrayList<>();
        AiAnalysisDtos.QuestionScoreEvidence questionEvidence = null;
        if (request.isIncludeQuestionScores()) {
            questionEvidence = queryQuestionEvidence(examName, classRoom.getClassCode(), selectedScore, request, warnings);
        }
        List<AiAnalysisDtos.AnswerSheetEvidence> answerSheets = selectedScore == null
                ? List.of()
                : queryAnswerSheets(examName, classRoom.getClassCode(), selectedScore, questionEvidence, request);
        return AiAnalysisDtos.Evidence.builder()
                .scope(scope)
                .examName(examName)
                .classCode(classRoom.getClassCode())
                .className(classRoom.getClassName())
                .studentCount(classScores.size())
                .classTotalAverage(average(classScores, score -> ScoreUtils.calculateTotalScore(score)))
                .schoolTotalAverage(average(schoolScores, score -> ScoreUtils.calculateTotalScore(score)))
                .subjectStats(subjectStats)
                .subjectEvaluations(subjectEvaluations)
                .classWeakSubjects(classWeakSubjects)
                .scoreRows(classScores.stream()
                        .map(score -> toScoreEvidence(score, classSubjectRanks, schoolSubjectRanks))
                        .toList())
                .selectedStudent(selectedStudent)
                .selectedStudentWeakSubjects(selectedWeakSubjects)
                .questionScores(questionEvidence)
                .answerSheets(answerSheets)
                .answerSheetNotes(safeNotes(request.getAnswerSheetNotes()))
                .teacherFocus(normalize(request.getTeacherFocus()))
                .dataWarnings(warnings)
                .build();
    }

    private AiAnalysisDtos.QuestionScoreEvidence queryQuestionEvidence(String examName,
                                                                       String classCode,
                                                                       ExamScoreEntity selectedScore,
                                                                       AiAnalysisDtos.AnalysisRequest request,
                                                                       List<String> warnings) {
        SettingDtos.SevenDayQuestionScoreRequest questionRequest = new SettingDtos.SevenDayQuestionScoreRequest();
        questionRequest.setExamName(examName);
        questionRequest.setClassCode(classCode);
        questionRequest.setKm(normalize(request.getQuestionSubject()).isBlank() ? "语文" : request.getQuestionSubject().trim());
        questionRequest.setStudentName(selectedScore == null ? "" : displayStudentName(selectedScore));
        questionRequest.setPageIndex(1);
        questionRequest.setPageSize(100);
        SettingDtos.SevenDayQuestionScoreResponse response = sevenDaySyncService.queryQuestionScores(questionRequest);
        if (!response.isConfigured() || response.getRowCount() == null || response.getRowCount() == 0) {
            warnings.add("七天小题分未返回可分析数据：" + response.getMessage());
        }
        List<AiAnalysisDtos.QuestionStudentEvidence> rows = Optional.ofNullable(response.getRows()).orElse(List.of()).stream()
                .map(this::toQuestionStudentEvidence)
                .toList();
        return AiAnalysisDtos.QuestionScoreEvidence.builder()
                .message(response.getMessage())
                .examRuCode(response.getExamRuCode())
                .examGuid(response.getExamGuid())
                .ruleGuid(response.getRuleGuid())
                .subject(response.getKm())
                .rowCount(response.getRowCount())
                .total(response.getTotal())
                .rows(rows)
                .weakQuestions(questionWeakness(rows, response.getRateAnalysis()))
                .rateAnalysis(response.getRateAnalysis())
                .build();
    }

    private List<AiAnalysisDtos.AnswerSheetEvidence> queryAnswerSheets(String examName,
                                                                       String classCode,
                                                                       ExamScoreEntity selectedScore,
                                                                       AiAnalysisDtos.QuestionScoreEvidence questionEvidence,
                                                                       AiAnalysisDtos.AnalysisRequest request) {
        String studentCode = displayStudentCode(selectedScore);
        String studentName = displayStudentName(selectedScore);
        Set<String> subjects = new LinkedHashSet<>();
        SUBJECTS.stream()
                .filter(subject -> subject.score(selectedScore) != null)
                .map(SubjectDef::label)
                .forEach(subjects::add);
        String questionSubject = questionEvidence == null ? normalize(request.getQuestionSubject()) : normalize(questionEvidence.getSubject());
        if (!questionSubject.isBlank()) {
            subjects.add(questionSubject);
        }
        Map<String, String> notes = safeNotes(request.getAnswerSheetNotes());
        subjects.addAll(notes.keySet());
        String examRuCode = questionEvidence == null ? "" : normalize(questionEvidence.getExamRuCode());
        String examGuid = questionEvidence == null ? "" : normalize(questionEvidence.getExamGuid());
        String ruleGuid = questionEvidence == null ? "" : normalize(questionEvidence.getRuleGuid());
        String questionClassCode = normalize(classCode).isBlank() ? normalize(request.getClassCode()) : normalize(classCode);
        return subjects.stream()
                .limit(9)
                .map(subject -> {
                    SettingDtos.SevenDayPaperQueryRequest paperRequest = new SettingDtos.SevenDayPaperQueryRequest();
                    paperRequest.setExamName(examName);
                    paperRequest.setStudentName(studentName);
                    paperRequest.setStudentCode(studentCode);
                    paperRequest.setExamRuCode(examRuCode);
                    paperRequest.setExamGuid(examGuid);
                    paperRequest.setRuleGuid(ruleGuid);
                    paperRequest.setClassCode(questionClassCode);
                    paperRequest.setKm(subject);
                    SettingDtos.SevenDayPaperQueryResponse paperResponse = sevenDaySyncService.queryStudentPaperImages(paperRequest);
                    return AiAnalysisDtos.AnswerSheetEvidence.builder()
                            .subject(subject)
                            .studentCode(normalize(paperResponse.getStudentCode()).isBlank() ? studentCode : paperResponse.getStudentCode())
                            .studentName(normalize(paperResponse.getStudentName()).isBlank() ? studentName : paperResponse.getStudentName())
                            .imageUrls(Optional.ofNullable(paperResponse.getImageUrls()).orElse(List.of()))
                            .note(notes.getOrDefault(subject, ""))
                            .aiVisionStatus(paperResponse.getMessage())
                            .build();
                })
                .toList();
    }

    private void markAnswerSheetsVisionIndependent(AiAnalysisDtos.Evidence evidence, AiConfig visionConfig) {
        List<AiAnalysisDtos.AnswerSheetEvidence> answerSheets = evidence.getAnswerSheets();
        if (answerSheets == null || answerSheets.isEmpty()) {
            return;
        }
        if (!visionConfig.enabled() || visionConfig.apiKey().isBlank()) {
            answerSheets.forEach(sheet -> {
                if (sheet.getImageUrls() != null && !sheet.getImageUrls().isEmpty()) {
                    sheet.setAiVisionStatus("未配置 OpenAI 图片识别 Key");
                }
            });
            return;
        }
        answerSheets.forEach(sheet -> {
            if (sheet.getImageUrls() != null && !sheet.getImageUrls().isEmpty()) {
                sheet.setAiVisionStatus("图片识别独立运行，未阻塞文字分析");
            }
        });
    }

    private AiProviderResult callTextAnalysis(AiConfig config, AiAnalysisDtos.Evidence evidence) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.modelName());
        body.put("stream", false);
        body.put("temperature", 0.2);
        body.put("max_tokens", 1400);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt()),
                Map.of("role", "user", "content", userPrompt(evidence))
        ));
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(trimTrailingSlash(config.apiBaseUrl(), DEFAULT_TEXT_API_BASE_URL) + "/chat/completions"))
                .timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + compactProviderError(response.body()));
        }
        JsonNode root = objectMapper.readTree(response.body());
        String markdown = root.path("choices").path(0).path("message").path("content").asText("");
        if (markdown.isBlank()) {
            throw new IllegalStateException("DeepSeek 返回内容为空");
        }
        JsonNode usage = root.path("usage");
        return new AiProviderResult(markdown, AiAnalysisDtos.AiUsage.builder()
                .promptTokens(usage.path("prompt_tokens").isNumber() ? usage.path("prompt_tokens").asInt() : null)
                .completionTokens(usage.path("completion_tokens").isNumber() ? usage.path("completion_tokens").asInt() : null)
                .totalTokens(usage.path("total_tokens").isNumber() ? usage.path("total_tokens").asInt() : null)
                .build());
    }

    private AiProviderResult callVisionAnalysis(AiConfig config,
                                                AiAnalysisDtos.AnswerSheetEvidence sheet,
                                                List<String> imageUrls) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        List<Map<String, Object>> content = new ArrayList<>();
        content.add(Map.of("type", "text", "text", visionPrompt(sheet)));
        for (String url : imageUrls) {
            content.add(Map.of(
                    "type", "image_url",
                    "image_url", Map.of("url", visionImageDataUrl(url))
            ));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.modelName());
        body.put("stream", false);
        body.put("temperature", 0.1);
        body.put("max_tokens", 600);
        body.put("messages", List.of(
                Map.of("role", "system", "content", visionSystemPrompt()),
                Map.of("role", "user", "content", content)
        ));
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(trimTrailingSlash(config.apiBaseUrl(), DEFAULT_VISION_API_BASE_URL) + "/chat/completions"))
                .timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + compactProviderError(response.body()));
        }
        JsonNode root = objectMapper.readTree(response.body());
        String markdown = root.path("choices").path(0).path("message").path("content").asText("");
        if (markdown.isBlank()) {
            throw new IllegalStateException("OpenAI 图片识别返回内容为空");
        }
        JsonNode usage = root.path("usage");
        return new AiProviderResult(markdown, AiAnalysisDtos.AiUsage.builder()
                .promptTokens(usage.path("prompt_tokens").isNumber() ? usage.path("prompt_tokens").asInt() : null)
                .completionTokens(usage.path("completion_tokens").isNumber() ? usage.path("completion_tokens").asInt() : null)
                .totalTokens(usage.path("total_tokens").isNumber() ? usage.path("total_tokens").asInt() : null)
                .build());
    }

    private String systemPrompt() {
        return """
                你是付尚未来成绩平台的教学分析助手。你的输出给一线老师快速看，不写长报告。
                必须只根据用户给出的证据分析，不要编造不存在的分数、排名、题号、学生案例或答题卡内容。
                输出中文 Markdown，只允许以下 4 个二级标题，且总字数控制在 500 字以内：
                ## 核心评价
                用 2-3 条短句评价整体水平、主要优势、最大风险。
                ## 关键数据
                只列 4-6 个最重要的数据点，格式为“指标：数值 / 结论”。
                ## 薄弱点
                只列薄弱科目和薄弱小题；没有小题分就明确写“暂无小题分证据”。
                ## 下一步
                给 3 条具体教学动作，每条不超过 25 个字。
                禁止输出家校沟通话术、长篇分层案例、学生名单展开、开场白、结束语。
                answerSheets 中的 aiVisionSummary 是 OpenAI 图片识别出的答题卡/作文观察，answerSheetNotes 是老师人工补充，两者都可以作为图像证据使用。
                如果图片识别失败且没有人工备注，只写“答题卡未形成可用图像证据”。
                """;
    }

    private String visionSystemPrompt() {
        return """
                你是严谨的阅卷图像观察助手。只描述图片中能直接看到的答题、作文、书写、涂改、步骤和空题情况。
                不要猜测学生水平，不要编造成绩，不要输出长报告。
                用中文输出 3-5 条短句，优先覆盖：作文字数和结构、关键题步骤完整度、空题漏答、书写/涂改、最值得老师复核的位置。
                如果图片无法读取或不是答题卡，明确说明无法识别。
                """;
    }

    private String visionPrompt(AiAnalysisDtos.AnswerSheetEvidence sheet) {
        return """
                请识别这名学生的%s答题卡图片，学生：%s（%s）。
                老师人工备注：%s
                输出可直接放入成绩分析的图片观察，不要给最终教学建议。
                """.formatted(
                sheet.getSubject(),
                sheet.getStudentName(),
                sheet.getStudentCode(),
                normalize(sheet.getNote()).isBlank() ? "无" : normalize(sheet.getNote())
        );
    }

    private String visionImageDataUrl(String rawUrl) {
        String url = normalize(rawUrl);
        if (url.startsWith("data:image/")) {
            return url;
        }
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            throw new IllegalStateException("图片地址无效，无法转 Base64");
        }
        Optional<String> sevenDayDataUrl = sevenDaySyncService.paperImageDataUrl(url);
        if (sevenDayDataUrl.isPresent()) {
            return sevenDayDataUrl.get();
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(25))
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300 || response.body() == null || response.body().length == 0) {
                return url;
            }
            byte[] imageBytes = compressedVisionImageBytes(response.body());
            if (imageBytes.length > 2 * 1024 * 1024) {
                throw new IllegalStateException("图片压缩后仍超过 2MB");
            }
            return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(imageBytes);
        } catch (Exception ex) {
            throw new IllegalStateException("图片转 Base64 失败: " + ex.getMessage());
        }
    }

    private String userPrompt(AiAnalysisDtos.Evidence evidence) throws IOException {
        Map<String, Object> promptEvidence = new LinkedHashMap<>();
        promptEvidence.put("scope", evidence.getScope());
        promptEvidence.put("examName", evidence.getExamName());
        promptEvidence.put("className", evidence.getClassName());
        promptEvidence.put("studentCount", evidence.getStudentCount());
        promptEvidence.put("classTotalAverage", evidence.getClassTotalAverage());
        promptEvidence.put("schoolTotalAverage", evidence.getSchoolTotalAverage());
        promptEvidence.put("subjectStats", evidence.getSubjectStats());
        promptEvidence.put("classWeakSubjects", evidence.getClassWeakSubjects());
        promptEvidence.put("selectedStudent", evidence.getSelectedStudent());
        promptEvidence.put("selectedStudentWeakSubjects", evidence.getSelectedStudentWeakSubjects());
        promptEvidence.put("questionWeakQuestions", evidence.getQuestionScores() == null ? List.of() : evidence.getQuestionScores().getWeakQuestions());
        promptEvidence.put("questionRateAnalysis", evidence.getQuestionScores() == null ? null : evidence.getQuestionScores().getRateAnalysis());
        promptEvidence.put("questionRows", evidence.getQuestionScores() == null ? List.of() : evidence.getQuestionScores().getRows().stream().limit(8).toList());
        promptEvidence.put("answerSheets", evidence.getAnswerSheets());
        promptEvidence.put("answerSheetNotes", evidence.getAnswerSheetNotes());
        promptEvidence.put("teacherFocus", evidence.getTeacherFocus());
        promptEvidence.put("dataWarnings", evidence.getDataWarnings());
        promptEvidence.put("sampleScoreRows", evidence.getScoreRows().stream().limit(20).toList());
        return "请根据以下 JSON 证据生成固定格式的简短教学分析。不要输出未要求的章节，不要展开学生个案：\n"
                + objectMapper.writeValueAsString(promptEvidence);
    }

    private String fallbackMarkdown(AiAnalysisDtos.Evidence evidence, String reason) {
        String weak = evidence.getClassWeakSubjects() == null || evidence.getClassWeakSubjects().isEmpty()
                ? "暂未识别"
                : String.join("、", evidence.getClassWeakSubjects());
        String questionWeak = evidence.getQuestionScores() == null || evidence.getQuestionScores().getWeakQuestions() == null
                ? "暂无小题分证据"
                : evidence.getQuestionScores().getWeakQuestions().stream()
                .limit(5)
                .map(item -> "第" + item.getNo() + "题")
                .collect(Collectors.joining("、"));
        SettingDtos.SmallQuestionRateAnalysis rateAnalysis = evidence.getQuestionScores() == null ? null : evidence.getQuestionScores().getRateAnalysis();
        String questionRateText = rateAnalysis == null || rateAnalysis.getWeakQuestions() == null || rateAnalysis.getWeakQuestions().isEmpty()
                ? "暂无七天得分率证据"
                : rateAnalysis.getWeakQuestions().stream()
                .limit(5)
                .map(item -> "第" + item.getNo() + "题（" + valueText(item.getTargetRate()) + "%）")
                .collect(Collectors.joining("、"));
        return """
                ## 核心评价
                - AI 暂未生成分析：%s
                - 当前班级均分高于/低于学校均分，请结合关键数据判断。

                ## 关键数据
                - 考试：%s
                - 班级：%s
                - 样本：%s 人
                - 班级均分：%s
                - 学校均分：%s

                ## 薄弱点
                - 薄弱科目：%s
                - 薄弱小题：%s
                - 得分率证据：%s

                ## 下一步
                - 先复盘薄弱科目
                - 再讲评薄弱小题
                - 学生分析补充答题卡备注
                """.formatted(
                reason == null ? "-" : reason,
                evidence.getExamName(),
                evidence.getClassName(),
                evidence.getStudentCount(),
                valueText(evidence.getClassTotalAverage()),
                valueText(evidence.getSchoolTotalAverage()),
                weak,
                questionWeak.isBlank() ? "暂无小题分证据" : questionWeak,
                questionRateText
        );
    }

    private List<AiAnalysisDtos.QuestionWeakness> questionWeakness(List<AiAnalysisDtos.QuestionStudentEvidence> rows,
                                                                   SettingDtos.SmallQuestionRateAnalysis rateAnalysis) {
        List<AiAnalysisDtos.QuestionWeakness> fromRate = Optional.ofNullable(rateAnalysis)
                .map(SettingDtos.SmallQuestionRateAnalysis::getWeakQuestions)
                .orElse(List.of())
                .stream()
                .map(this::toQuestionWeakness)
                .filter(Objects::nonNull)
                .toList();
        if (!fromRate.isEmpty()) {
            return fromRate;
        }
        Map<Integer, List<AiAnalysisDtos.QuestionDetail>> grouped = new LinkedHashMap<>();
        rows.forEach(row -> Optional.ofNullable(row.getQuestions()).orElse(List.of())
                .forEach(question -> grouped.computeIfAbsent(question.getNo(), ignored -> new ArrayList<>()).add(question)));
        return grouped.entrySet().stream()
                .map(entry -> toQuestionWeakness(entry.getKey(), entry.getValue()))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(
                        AiAnalysisDtos.QuestionWeakness::getAverageRate,
                        Comparator.nullsLast(BigDecimal::compareTo)
                ))
                .limit(8)
                .toList();
    }

    private AiAnalysisDtos.QuestionWeakness toQuestionWeakness(SettingDtos.SmallQuestionRateItem item) {
        if (item == null) {
            return null;
        }
        BigDecimal rate = item.getTargetRate() == null
                ? null
                : item.getTargetRate().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        return AiAnalysisDtos.QuestionWeakness.builder()
                .no(item.getNo())
                .type(item.getItemType())
                .averageScore(item.getTargetAvg())
                .fullScore(item.getFullScore())
                .averageRate(rate)
                .validCount(null)
                .build();
    }

    private AiAnalysisDtos.QuestionWeakness toQuestionWeakness(Integer no, List<AiAnalysisDtos.QuestionDetail> questions) {
        List<BigDecimal> scores = questions.stream().map(item -> decimal(item.getScore())).filter(Objects::nonNull).toList();
        List<BigDecimal> fullScores = questions.stream().map(item -> decimal(item.getFullScore())).filter(Objects::nonNull).toList();
        if (scores.isEmpty()) {
            return null;
        }
        BigDecimal averageScore = averageValues(scores);
        BigDecimal fullScore = fullScores.isEmpty() ? null : fullScores.get(0);
        BigDecimal rate = fullScore == null || fullScore.compareTo(BigDecimal.ZERO) == 0
                ? null
                : averageScore.divide(fullScore, 4, RoundingMode.HALF_UP);
        return AiAnalysisDtos.QuestionWeakness.builder()
                .no(no)
                .type(questions.get(0).getType())
                .averageScore(averageScore)
                .fullScore(fullScore)
                .averageRate(rate)
                .validCount(scores.size())
                .build();
    }

    private AiAnalysisDtos.QuestionStudentEvidence toQuestionStudentEvidence(Map<String, Object> row) {
        return AiAnalysisDtos.QuestionStudentEvidence.builder()
                .studentCode(first(row, "StudentCode", "studentCode", "Code", "code"))
                .studentName(first(row, "StudentName", "studentName", "Name", "name"))
                .className(first(row, "ClassName", "className", "OrgName", "orgName"))
                .fullScore(first(row, "FullScore", "fullScore", "TotalScore", "totalScore"))
                .objectiveScore(first(row, "ObjectiveScore", "objectiveScore"))
                .subjectiveScore(first(row, "SubjectiveScore", "subjectiveScore"))
                .questions(parseQuestionDetails(first(row, "ThInfos", "thInfos", "QuestionInfos", "questionInfos")))
                .paperImages(List.of())
                .build();
    }

    private List<AiAnalysisDtos.QuestionDetail> parseQuestionDetails(String rawText) {
        if (rawText == null || rawText.isBlank() || "-".equals(rawText)) {
            return List.of();
        }
        String[] parts = rawText.split("\\s*/\\s*");
        List<AiAnalysisDtos.QuestionDetail> details = new ArrayList<>();
        for (int index = 0; index < parts.length; index++) {
            String item = parts[index].trim();
            if (item.isBlank()) {
                continue;
            }
            try {
                JsonNode parsed = objectMapper.readTree(item);
                details.add(AiAnalysisDtos.QuestionDetail.builder()
                        .no(index + 1)
                        .type(firstText(parsed, "QuestionType", "questionType", "第 " + (index + 1) + " 题"))
                        .score(firstText(parsed, "ScoreText", "Score", "score", "-"))
                        .fullScore(firstText(parsed, "FullScore", "fullScore", "-"))
                        .answer(firstText(parsed, "Answer", "answer", "-"))
                        .build());
            } catch (Exception ex) {
                details.add(AiAnalysisDtos.QuestionDetail.builder()
                        .no(index + 1)
                        .type("第 " + (index + 1) + " 题")
                        .score(item)
                        .fullScore("-")
                        .answer("-")
                        .build());
            }
        }
        return details;
    }

    private AiAnalysisDtos.ScoreEvidence toScoreEvidence(ExamScoreEntity score,
                                                         Map<String, Map<String, Integer>> classSubjectRanks,
                                                         Map<String, Map<String, Integer>> schoolSubjectRanks) {
        String studentCode = displayStudentCode(score);
        Map<String, BigDecimal> subjectScores = new LinkedHashMap<>();
        Map<String, Integer> subjectClassRanks = new LinkedHashMap<>();
        Map<String, Integer> subjectSchoolRanks = new LinkedHashMap<>();
        SUBJECTS.forEach(subject -> {
            subjectScores.put(subject.label(), subject.score(score));
            subjectClassRanks.put(subject.label(), classSubjectRanks.getOrDefault(subject.key(), Map.of()).get(studentCode));
            subjectSchoolRanks.put(subject.label(), schoolSubjectRanks.getOrDefault(subject.key(), Map.of()).get(studentCode));
        });
        return AiAnalysisDtos.ScoreEvidence.builder()
                .studentCode(studentCode)
                .studentName(displayStudentName(score))
                .className(displayClassName(score))
                .total(ScoreUtils.calculateTotalScore(score))
                .classRank(score.getClassRank())
                .schoolRank(score.getGradeRank())
                .subjectScores(subjectScores)
                .subjectClassRanks(subjectClassRanks)
                .subjectSchoolRanks(subjectSchoolRanks)
                .build();
    }

    private List<String> studentWeakSubjects(ExamScoreEntity selectedScore,
                                             List<AiAnalysisDtos.SubjectStat> subjectStats,
                                             Map<String, Map<String, Integer>> classSubjectRanks) {
        Map<String, AiAnalysisDtos.SubjectStat> statsByLabel = subjectStats.stream()
                .collect(Collectors.toMap(AiAnalysisDtos.SubjectStat::getLabel, Function.identity(), (left, right) -> left));
        String studentCode = displayStudentCode(selectedScore);
        return SUBJECTS.stream()
                .filter(subject -> subject.score(selectedScore) != null)
                .sorted(Comparator.<SubjectDef, Integer>comparing(subject -> {
                    Integer rank = classSubjectRanks.getOrDefault(subject.key(), Map.of()).get(studentCode);
                    return rank == null ? Integer.MAX_VALUE : rank;
                }).reversed())
                .limit(4)
                .map(subject -> {
                    BigDecimal score = subject.score(selectedScore);
                    BigDecimal avg = Optional.ofNullable(statsByLabel.get(subject.label())).map(AiAnalysisDtos.SubjectStat::getAverage).orElse(null);
                    return avg == null ? subject.label() : subject.label() + "（" + valueText(score) + " / 班均 " + valueText(avg) + "）";
                })
                .toList();
    }

    private List<AiAnalysisDtos.SubjectEvaluation> subjectEvaluations(List<AiAnalysisDtos.SubjectStat> subjectStats,
                                                                      AiAnalysisDtos.ScoreEvidence selectedStudent,
                                                                      List<String> selectedWeakSubjects,
                                                                      List<String> classWeakSubjects) {
        Map<String, AiAnalysisDtos.SubjectStat> statsByLabel = subjectStats.stream()
                .collect(Collectors.toMap(AiAnalysisDtos.SubjectStat::getLabel, Function.identity(), (left, right) -> left));
        return SUBJECTS.stream()
                .map(subject -> subjectEvaluation(
                        subject,
                        statsByLabel.get(subject.label()),
                        selectedStudent,
                        selectedWeakSubjects,
                        classWeakSubjects
                ))
                .filter(Objects::nonNull)
                .toList();
    }

    private AiAnalysisDtos.SubjectEvaluation subjectEvaluation(SubjectDef subject,
                                                              AiAnalysisDtos.SubjectStat stat,
                                                              AiAnalysisDtos.ScoreEvidence selectedStudent,
                                                              List<String> selectedWeakSubjects,
                                                              List<String> classWeakSubjects) {
        BigDecimal selectedScore = selectedStudent == null || selectedStudent.getSubjectScores() == null
                ? null
                : selectedStudent.getSubjectScores().get(subject.label());
        if (selectedScore == null && (stat == null || stat.getValidCount() == null || stat.getValidCount() == 0)) {
            return null;
        }

        boolean studentScope = selectedStudent != null;
        boolean focus = studentScope
                ? selectedWeakSubjects.stream().anyMatch(item -> item.startsWith(subject.label()))
                : classWeakSubjects.contains(subject.label());
        BigDecimal classAverage = stat == null ? null : stat.getAverage();
        BigDecimal schoolAverage = stat == null ? null : stat.getSchoolAverage();
        BigDecimal gap = classAverage == null || schoolAverage == null ? null : classAverage.subtract(schoolAverage);
        String tone = tone(studentScope ? selectedScore : gap, focus, studentScope);
        String level = level(studentScope, selectedScore, classAverage, gap, focus);
        String metricLabel = studentScope ? "本次得分" : "班级均分";
        String metricValue = studentScope ? valueText(selectedScore) : valueText(classAverage);
        String compareText = studentScope
                ? "班均 " + valueText(classAverage) + " / 校均 " + valueText(schoolAverage)
                : "校均 " + valueText(schoolAverage) + " / 差值 " + signedValueText(gap);
        String rankText = "";
        if (studentScope) {
            Integer classRank = selectedStudent.getSubjectClassRanks() == null ? null : selectedStudent.getSubjectClassRanks().get(subject.label());
            Integer schoolRank = selectedStudent.getSubjectSchoolRanks() == null ? null : selectedStudent.getSubjectSchoolRanks().get(subject.label());
            rankText = "班排 " + nullText(classRank) + " / 校排 " + nullText(schoolRank);
        } else if (stat != null) {
            rankText = "最高 " + valueText(stat.getMax()) + " / 最低 " + valueText(stat.getMin()) + " / 有效 " + nullText(stat.getValidCount()) + " 人";
        }
        return AiAnalysisDtos.SubjectEvaluation.builder()
                .key(subject.key())
                .label(subject.label())
                .tone(tone)
                .level(level)
                .metricLabel(metricLabel)
                .metricValue(metricValue)
                .compareText(compareText)
                .rankText(rankText)
                .evaluation(evaluationText(subject.label(), studentScope, focus, selectedScore, classAverage, gap))
                .action(actionText(subject.label(), studentScope, focus, selectedScore, classAverage, gap))
                .focus(focus)
                .build();
    }

    private String tone(BigDecimal value, boolean focus, boolean studentScope) {
        if (focus) {
            return "danger";
        }
        if (value == null) {
            return "neutral";
        }
        int compared = value.compareTo(BigDecimal.ZERO);
        if (!studentScope && compared > 0) {
            return "good";
        }
        if (!studentScope && compared < 0) {
            return "warning";
        }
        return "neutral";
    }

    private String level(boolean studentScope, BigDecimal selectedScore, BigDecimal classAverage, BigDecimal gap, boolean focus) {
        if (focus) {
            return "需重点关注";
        }
        if (studentScope) {
            if (selectedScore == null || classAverage == null) {
                return "待补充";
            }
            return selectedScore.compareTo(classAverage) >= 0 ? "表现稳定" : "低于班均";
        }
        if (gap == null) {
            return "待补充";
        }
        return gap.compareTo(BigDecimal.ZERO) >= 0 ? "高于校均" : "低于校均";
    }

    private String evaluationText(String label,
                                  boolean studentScope,
                                  boolean focus,
                                  BigDecimal selectedScore,
                                  BigDecimal classAverage,
                                  BigDecimal gap) {
        if (studentScope) {
            if (selectedScore == null) {
                return label + "暂无本次得分。";
            }
            if (focus) {
                return label + "是当前提分重点。";
            }
            if (classAverage != null && selectedScore.compareTo(classAverage) >= 0) {
                return label + "高于或接近班级平均。";
            }
            return label + "低于班级平均。";
        }
        if (focus) {
            return label + "是班级当前薄弱学科。";
        }
        if (gap != null && gap.compareTo(BigDecimal.ZERO) >= 0) {
            return label + "班级表现高于学校平均。";
        }
        return label + "需要结合错题继续观察。";
    }

    private String actionText(String label,
                              boolean studentScope,
                              boolean focus,
                              BigDecimal selectedScore,
                              BigDecimal classAverage,
                              BigDecimal gap) {
        if (focus) {
            return "安排" + label + "错题复盘和基础过关。";
        }
        if (studentScope && selectedScore != null && classAverage != null && selectedScore.compareTo(classAverage) >= 0) {
            return "保持训练节奏，补易错题。";
        }
        if (!studentScope && gap != null && gap.compareTo(BigDecimal.ZERO) >= 0) {
            return "保住优势，讲评高频失分点。";
        }
        return "先看小题分，再定专项训练。";
    }

    private Map<String, Map<String, Integer>> subjectRanks(List<ExamScoreEntity> scores) {
        Map<String, Map<String, Integer>> ranks = new LinkedHashMap<>();
        for (SubjectDef subject : SUBJECTS) {
            List<ExamScoreEntity> sorted = scores.stream()
                    .filter(score -> subject.score(score) != null)
                    .sorted(Comparator.comparing((ExamScoreEntity score) -> subject.score(score)).reversed())
                    .toList();
            Map<String, Integer> subjectRanks = new LinkedHashMap<>();
            BigDecimal previous = null;
            int rank = 0;
            for (int index = 0; index < sorted.size(); index++) {
                BigDecimal current = subject.score(sorted.get(index));
                if (previous == null || current.compareTo(previous) != 0) {
                    rank = index + 1;
                    previous = current;
                }
                subjectRanks.put(displayStudentCode(sorted.get(index)), rank);
            }
            ranks.put(subject.key(), subjectRanks);
        }
        return ranks;
    }

    private List<AiAnalysisDtos.SubjectStat> subjectStats(List<ExamScoreEntity> classScores, List<ExamScoreEntity> schoolScores) {
        return SUBJECTS.stream()
                .map(subject -> {
                    List<BigDecimal> classValues = classScores.stream().map(subject::score).filter(Objects::nonNull).toList();
                    List<BigDecimal> schoolValues = schoolScores.stream().map(subject::score).filter(Objects::nonNull).toList();
                    return AiAnalysisDtos.SubjectStat.builder()
                            .key(subject.key())
                            .label(subject.label())
                            .average(averageValues(classValues))
                            .schoolAverage(averageValues(schoolValues))
                            .min(classValues.stream().min(BigDecimal::compareTo).orElse(null))
                            .max(classValues.stream().max(BigDecimal::compareTo).orElse(null))
                            .validCount(classValues.size())
                            .build();
                })
                .toList();
    }

    private ExamScoreEntity resolveStudentScore(List<ExamScoreEntity> classScores, AiAnalysisDtos.AnalysisRequest request) {
        String studentCode = normalize(request.getStudentCode());
        String studentName = normalize(request.getStudentName());
        if (!studentCode.isBlank() && !studentName.isBlank()) {
            Optional<ExamScoreEntity> matched = classScores.stream()
                    .filter(score -> displayStudentCode(score).equals(studentCode))
                    .filter(score -> namesMatch(displayStudentName(score), studentName))
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        if (!studentName.isBlank()) {
            Optional<ExamScoreEntity> matched = classScores.stream()
                    .filter(score -> namesMatch(displayStudentName(score), studentName))
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        if (!studentCode.isBlank()) {
            return classScores.stream()
                    .filter(score -> displayStudentCode(score).equals(studentCode))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("没有找到该学生在当前考试下的成绩"));
        }
        throw new IllegalArgumentException("请选择学生或输入姓名后再生成分析");
    }

    private List<ExamScoreEntity> loadAccessibleScores(UserEntity user, String classCode, String examName) {
        String normalizedClassCode = normalize(classCode);
        String normalizedExamName = normalize(examName);
        return switch (user.getRoleType()) {
            case ADMIN, DIRECTOR -> examScoreRepository.findForList(blankToNull(normalizedClassCode), blankToNull(normalizedExamName));
            case TEACHER -> examScoreRepository.findForTeacher(requiredManagedClassRoomId(user), blankToNull(normalizedClassCode), blankToNull(normalizedExamName));
            default -> throw new AccessDeniedException("当前角色没有 AI 分析权限");
        };
    }

    private List<ExamScoreEntity> deduplicate(List<ExamScoreEntity> scores) {
        Map<String, ExamScoreEntity> grouped = new LinkedHashMap<>();
        for (ExamScoreEntity score : scores) {
            String key = displayStudentCode(score);
            if (key.isBlank()) {
                key = displayStudentName(score);
            }
            ExamScoreEntity current = grouped.get(key);
            if (current == null || scoreQuality(score) > scoreQuality(current)) {
                grouped.put(key, score);
            }
        }
        return grouped.values().stream()
                .sorted(Comparator
                        .comparing((ExamScoreEntity score) -> score.getClassRank(), Comparator.nullsLast(Integer::compareTo))
                        .thenComparing((ExamScoreEntity score) -> score.getGradeRank(), Comparator.nullsLast(Integer::compareTo))
                        .thenComparing(this::displayStudentCode))
                .toList();
    }

    private int scoreQuality(ExamScoreEntity score) {
        int count = 0;
        for (SubjectDef subject : SUBJECTS) {
            if (subject.score(score) != null) {
                count++;
            }
        }
        if (ScoreUtils.calculateTotalScore(score) != null) {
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

    private List<ClassRoomEntity> accessibleClasses(UserEntity user) {
        if (user.getRoleType() == RoleType.TEACHER) {
            return user.getManagedClassRoomId() == null
                    ? List.of()
                    : classRoomRepository.findById(user.getManagedClassRoomId()).stream().toList();
        }
        if (user.getRoleType() == RoleType.ADMIN || user.getRoleType() == RoleType.DIRECTOR) {
            return classRoomRepository.findAllOrdered();
        }
        throw new AccessDeniedException("当前角色没有 AI 分析权限");
    }

    private String effectiveClassCode(UserEntity user, String requestedClassCode) {
        if (user.getRoleType() == RoleType.TEACHER) {
            return classRoomRepository.findById(requiredManagedClassRoomId(user))
                    .map(ClassRoomEntity::getClassCode)
                    .orElseThrow(() -> new AccessDeniedException("当前老师账号未绑定班级"));
        }
        return requestedClassCode;
    }

    private ClassRoomEntity resolveClassRoom(UserEntity user, String classCode, List<ExamScoreEntity> scores) {
        if (!classCode.isBlank()) {
            return classRoomRepository.findByClassCode(classCode)
                    .orElseThrow(() -> new IllegalArgumentException("班级不存在"));
        }
        if (user.getRoleType() == RoleType.TEACHER) {
            return classRoomRepository.findById(requiredManagedClassRoomId(user))
                    .orElseThrow(() -> new AccessDeniedException("当前老师账号未绑定班级"));
        }
        return scores.stream()
                .map(score -> score.getStudent().getClassRoom())
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("当前考试没有可识别班级"));
    }

    private AiConfig loadAiConfig() {
        AiReviewConfigEntity entity = aiReviewConfigRepository.findByProviderCode(aiReviewProperties.getProviderCode()).orElse(null);
        if (entity == null) {
            return new AiConfig(
                    aiReviewProperties.getProviderName(),
                    aiReviewProperties.getApiBaseUrl(),
                    aiReviewProperties.getModelName(),
                    aiReviewProperties.getApiKey(),
                    !aiReviewProperties.getApiKey().isBlank()
            );
        }
        String apiKey = entity.getApiKeyCiphertext() == null || entity.getApiKeyCiphertext().isBlank()
                ? aiReviewProperties.getApiKey()
                : credentialCipherService.decrypt(entity.getApiKeyCiphertext());
        return new AiConfig(
                blankToDefault(entity.getProviderName(), aiReviewProperties.getProviderName()),
                blankToDefault(entity.getApiBaseUrl(), aiReviewProperties.getApiBaseUrl()),
                blankToDefault(entity.getModelName(), aiReviewProperties.getModelName()),
                apiKey,
                entity.isEnabled() && !apiKey.isBlank()
        );
    }

    private AiConfig loadVisionConfig() {
        AiReviewConfigEntity entity = aiReviewConfigRepository.findByProviderCode(SettingServiceImpl.VISION_PROVIDER_CODE).orElse(null);
        if (entity == null) {
            String apiKey = aiReviewProperties.getVisionApiKey();
            return new AiConfig(
                    blankToDefault(aiReviewProperties.getVisionProviderName(), "OpenAI"),
                    blankToDefault(aiReviewProperties.getVisionApiBaseUrl(), DEFAULT_VISION_API_BASE_URL),
                    blankToDefault(aiReviewProperties.getVisionModelName(), "gpt-5.4"),
                    apiKey,
                    apiKey != null && !apiKey.isBlank()
            );
        }
        String apiKey = entity.getApiKeyCiphertext() == null || entity.getApiKeyCiphertext().isBlank()
                ? aiReviewProperties.getVisionApiKey()
                : credentialCipherService.decrypt(entity.getApiKeyCiphertext());
        return new AiConfig(
                blankToDefault(entity.getProviderName(), aiReviewProperties.getVisionProviderName()),
                blankToDefault(entity.getApiBaseUrl(), aiReviewProperties.getVisionApiBaseUrl()),
                blankToDefault(entity.getModelName(), aiReviewProperties.getVisionModelName()),
                apiKey,
                entity.isEnabled() && apiKey != null && !apiKey.isBlank()
        );
    }

    private AiAnalysisDtos.ClassOption toClassOption(ClassRoomEntity entity) {
        return AiAnalysisDtos.ClassOption.builder()
                .id(entity.getId())
                .gradeName(entity.getGradeName())
                .classCode(entity.getClassCode())
                .className(entity.getClassName())
                .build();
    }

    private AiAnalysisDtos.StudentOption toStudentOption(StudentEntity entity) {
        return AiAnalysisDtos.StudentOption.builder()
                .studentCode(entity.getStudentCode())
                .studentName(entity.getStudentName())
                .classCode(entity.getClassRoom().getClassCode())
                .className(entity.getClassRoom().getClassName())
                .build();
    }

    private BigDecimal average(List<ExamScoreEntity> scores, Function<ExamScoreEntity, BigDecimal> mapper) {
        return averageValues(scores.stream().map(mapper).filter(Objects::nonNull).toList());
    }

    private BigDecimal averageValues(List<BigDecimal> values) {
        if (values.isEmpty()) {
            return null;
        }
        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal gap(AiAnalysisDtos.SubjectStat stat) {
        if (stat.getAverage() == null || stat.getSchoolAverage() == null) {
            return BigDecimal.ZERO;
        }
        return stat.getSchoolAverage().subtract(stat.getAverage());
    }

    private BigDecimal decimal(String value) {
        if (value == null || value.isBlank() || "-".equals(value)) {
            return null;
        }
        String normalized = value.replaceAll("[^0-9.\\-]", "");
        if (normalized.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String first(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            Object value = row.get(key);
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value);
            }
        }
        return "";
    }

    private String firstText(JsonNode node, String key1, String key2, String fallback) {
        String left = node.path(key1).asText("");
        if (!left.isBlank()) {
            return left;
        }
        String right = node.path(key2).asText("");
        return right.isBlank() ? fallback : right;
    }

    private String firstText(JsonNode node, String key1, String key2, String key3, String fallback) {
        String first = firstText(node, key1, key2, "");
        if (!first.isBlank()) {
            return first;
        }
        String third = node.path(key3).asText("");
        return third.isBlank() ? fallback : third;
    }

    private Map<String, String> safeNotes(Map<String, String> notes) {
        if (notes == null) {
            return Map.of();
        }
        Map<String, String> cleaned = new LinkedHashMap<>();
        notes.forEach((key, value) -> {
            if (key != null && !key.isBlank() && value != null && !value.isBlank()) {
                cleaned.put(key.trim(), value.trim());
            }
        });
        return cleaned;
    }

    private String displayStudentCode(ExamScoreEntity score) {
        if (score.getStudentCodeSnapshot() != null && !score.getStudentCodeSnapshot().isBlank()) {
            return score.getStudentCodeSnapshot().trim();
        }
        return score.getStudent().getStudentCode();
    }

    private String displayStudentName(ExamScoreEntity score) {
        if (score.getStudentNameSnapshot() != null && !score.getStudentNameSnapshot().isBlank()) {
            return score.getStudentNameSnapshot().trim();
        }
        return score.getStudent().getStudentName();
    }

    private String displayClassName(ExamScoreEntity score) {
        if (score.getClassNameSnapshot() != null && !score.getClassNameSnapshot().isBlank()) {
            return score.getClassNameSnapshot().trim();
        }
        return score.getStudent().getClassRoom().getClassName();
    }

    private Long requiredManagedClassRoomId(UserEntity user) {
        if (user.getManagedClassRoomId() == null) {
            throw new AccessDeniedException("当前老师账号未绑定班级");
        }
        return user.getManagedClassRoomId();
    }

    private UserEntity requiredUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean namesMatch(String source, String target) {
        String normalizedSource = normalize(source);
        String normalizedTarget = normalize(target);
        if (normalizedSource.isBlank() || normalizedTarget.isBlank()) {
            return false;
        }
        return normalizedSource.equals(normalizedTarget) || normalizedSource.contains(normalizedTarget);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String compactProviderError(String body) {
        String text = normalize(body);
        if (text.isBlank()) {
            return "供应商未返回错误详情";
        }
        if (text.startsWith("<!DOCTYPE") || text.startsWith("<html") || text.contains("CATCDN错误页面")) {
            return "供应商网关超时或源站异常";
        }
        return text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }

    private String inferImageMimeType(String url) {
        String lower = normalize(url).toLowerCase();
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

    private String trimTrailingSlash(String value, String fallback) {
        String normalized = blankToDefault(value, fallback);
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String valueText(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }

    private String signedValueText(BigDecimal value) {
        if (value == null) {
            return "-";
        }
        String text = value.stripTrailingZeros().toPlainString();
        return value.compareTo(BigDecimal.ZERO) > 0 ? "+" + text : text;
    }

    private String nullText(Object value) {
        return value == null ? "-" : String.valueOf(value);
    }

    private record SubjectDef(String key, String label, Function<ExamScoreEntity, BigDecimal> getter) {
        BigDecimal score(ExamScoreEntity score) {
            return getter.apply(score);
        }
    }

    private record AiConfig(String providerName, String apiBaseUrl, String modelName, String apiKey, boolean enabled) {
    }

    private record AiProviderResult(String markdown, AiAnalysisDtos.AiUsage usage) {
    }
}
