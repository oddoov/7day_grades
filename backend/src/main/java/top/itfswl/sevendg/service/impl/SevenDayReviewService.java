package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.config.AiReviewProperties;
import top.itfswl.sevendg.config.SevenDayProperties;
import top.itfswl.sevendg.dto.AiAnalysisDtos;
import top.itfswl.sevendg.dto.AiReviewDtos;
import top.itfswl.sevendg.entity.AiReviewConfigEntity;
import top.itfswl.sevendg.entity.ReviewAccountEntity;
import top.itfswl.sevendg.repository.AiReviewConfigRepository;
import top.itfswl.sevendg.repository.ReviewAccountRepository;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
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
public class SevenDayReviewService {

    private static final String DEFAULT_REVIEW_BASE_URL = "https://yj.7net.cc";
    private static final String DEFAULT_FX_BASE_URL = "https://fx.7net.cc";
    private static final String DEFAULT_VISION_API_BASE_URL = "https://api.openai.com/v1";
    private static final Pattern SCORE_PATTERN = Pattern.compile("\"suggestedScore\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)");
    private static final List<String> DEFAULT_SUBJECTS = List.of("语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理");

    private final ObjectMapper objectMapper;
    private final ReviewAccountRepository reviewAccountRepository;
    private final AiReviewConfigRepository aiReviewConfigRepository;
    private final CredentialCipherService credentialCipherService;
    private final AiReviewProperties aiReviewProperties;
    private final SevenDayProperties sevenDayProperties;

    public AiReviewDtos.ReviewContext context(ReviewAccountEntity account, AiReviewDtos.ReviewInitRequest request) {
        return reviewContext(account, request);
    }

    public AiReviewDtos.ReviewInitResponse init(ReviewAccountEntity account, AiReviewDtos.ReviewInitRequest request) {
        try {
            AiReviewDtos.ReviewContext context = resolveInitContext(account, request);
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(20))
                    .build();
            JsonNode configRaw = reviewJson(client, context, "/Review/initYJConfig", Map.of(
                    "yjType", context.getYjType(),
                    "teacherGuid", context.getTeacherGuid(),
                    "km", context.getKm(),
                    "th", context.getTh()
            ));
            JsonNode configData = parseDataNode(configRaw);
            JsonNode dataRaw = reviewJson(client, context, "/Review/initYJData", dataPayload(context));
            JsonNode dataNode = parseDataNode(dataRaw);
            touchAccount(account);
            return AiReviewDtos.ReviewInitResponse.builder()
                    .configured(true)
                    .message("阅卷数据初始化完成")
                    .context(context)
                    .config(toReviewConfig(configData))
                    .data(toReviewData(dataNode, context.getViewIndex()))
                    .rawConfig(configRaw)
                    .rawData(dataRaw)
                    .build();
        } catch (Exception ex) {
            return AiReviewDtos.ReviewInitResponse.builder()
                    .configured(false)
                    .message("阅卷初始化失败: " + compactError(ex.getMessage()))
                    .context(null)
                    .config(null)
                    .data(null)
                    .rawConfig(null)
                    .rawData(null)
                    .build();
        }
    }

    private AiReviewDtos.ReviewContext resolveInitContext(ReviewAccountEntity account,
                                                          AiReviewDtos.ReviewInitRequest request) {
        try {
            return reviewContext(account, request);
        } catch (IllegalArgumentException ex) {
            if (!missingReviewFields(ex)) {
                throw ex;
            }
            AiReviewDtos.ReviewDiscoveryRequest discoveryRequest = discoveryRequest(request);
            AiReviewDtos.ReviewDiscoveryResponse discovery = discover(account, discoveryRequest);
            AiReviewDtos.ReviewContext suggested = discovery.getSuggestedContext();
            if (suggested == null || blank(suggested.getTeacherGuid()) || blank(suggested.getKm()) || blank(suggested.getTh())) {
                throw ex;
            }
            AiReviewDtos.ReviewInitRequest retry = new AiReviewDtos.ReviewInitRequest();
            retry.setReviewAccountId(request == null ? account.getId() : request.getReviewAccountId());
            retry.setReviewUrl(firstNonBlank(request == null ? "" : request.getReviewUrl(), suggested.getReviewUrl(), ""));
            retry.setYjType(firstNonBlank(request == null ? "" : request.getYjType(), suggested.getYjType(), "yj"));
            retry.setTeacherGuid(firstNonBlank(request == null ? "" : request.getTeacherGuid(), suggested.getTeacherGuid(), ""));
            retry.setKm(firstNonBlank(request == null ? "" : request.getKm(), suggested.getKm(), ""));
            retry.setTh(firstNonBlank(request == null ? "" : request.getTh(), suggested.getTh(), ""));
            retry.setReviewMode(request != null && request.getReviewMode() != null ? request.getReviewMode() : suggested.getReviewMode());
            retry.setDirection(firstNonBlank(request == null ? "" : request.getDirection(), suggested.getDirection(), "1"));
            retry.setViewIndex(request != null && request.getViewIndex() != null ? request.getViewIndex() : suggested.getViewIndex());
            return reviewContext(account, retry);
        }
    }

    private AiReviewDtos.ReviewDiscoveryRequest discoveryRequest(AiReviewDtos.ReviewInitRequest request) {
        AiReviewDtos.ReviewDiscoveryRequest discoveryRequest = new AiReviewDtos.ReviewDiscoveryRequest();
        if (request == null) {
            return discoveryRequest;
        }
        discoveryRequest.setReviewAccountId(request.getReviewAccountId());
        discoveryRequest.setReviewUrl(request.getReviewUrl());
        discoveryRequest.setYjType(request.getYjType());
        discoveryRequest.setTeacherGuid(request.getTeacherGuid());
        discoveryRequest.setKm(request.getKm());
        discoveryRequest.setTh(request.getTh());
        discoveryRequest.setReviewMode(request.getReviewMode());
        discoveryRequest.setDirection(request.getDirection());
        discoveryRequest.setViewIndex(request.getViewIndex());
        return discoveryRequest;
    }

    private boolean missingReviewFields(IllegalArgumentException ex) {
        return ex.getMessage() != null && ex.getMessage().contains("teacherGuid、科目和题号");
    }

    public AiReviewDtos.ReviewDiscoveryResponse discover(ReviewAccountEntity account, AiReviewDtos.ReviewDiscoveryRequest request) {
        AiReviewDtos.ReviewDiscoveryRequest safeRequest = request == null
                ? new AiReviewDtos.ReviewDiscoveryRequest()
                : request;
        String reviewUrl = normalize(safeRequest.getReviewUrl());
        Map<String, String> query = parseQuery(reviewUrl);
        List<AiReviewDtos.ReviewIdentityOption> identities = identityFallbacks(account, safeRequest);
        List<AiReviewDtos.ReviewExamOption> exams = List.of();
        List<AiReviewDtos.ReviewTeacherOption> teachers = teacherFallbacks(safeRequest, query);
        AiReviewDtos.ReviewConfig config = null;

        try {
            CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
            HttpClient client = HttpClient.newBuilder()
                    .cookieHandler(cookieManager)
                    .connectTimeout(Duration.ofSeconds(20))
                    .build();

            JsonNode loginRaw = loginFx(client, account);
            String token = loginRaw.path("data").path("token").asText("");
            if (token.isBlank()) {
                token = firstTextDeep(loginRaw, List.of("token", "Token", "accessToken", "AccessToken"));
            }
            if (token.isBlank()) {
                throw new IllegalStateException("七天登录失败，未返回 token");
            }

            List<AiReviewDtos.ReviewIdentityOption> discoveredIdentities = discoverIdentities(loginRaw, account, safeRequest);
            if (!discoveredIdentities.isEmpty()) {
                identities = discoveredIdentities;
            }
            List<AiReviewDtos.ReviewTeacherOption> discoveredTeachers = discoverTeachers(loginRaw, safeRequest, query);
            if (!discoveredTeachers.isEmpty()) {
                teachers = discoveredTeachers;
            }
            AiReviewDtos.ReviewIdentityOption selectedIdentity = selectedIdentity(identities, account, safeRequest);
            if (selectedIdentity != null && !blank(selectedIdentity.getCode())) {
                enterTenantFx(client, token, selectedIdentity);
            }

            account.setAccessToken(token);
            account.setCookieText(mergeCookieText(account.getCookieText(), cookieHeader(cookieManager), token));
            account.setLastLoginAt(LocalDateTime.now());
            account.setLastSyncAt(LocalDateTime.now());
            if (selectedIdentity != null) {
                account.setTenantCode(blankToNull(selectedIdentity.getCode()));
                account.setTenantName(blankToNull(selectedIdentity.getName()));
            }
            reviewAccountRepository.save(account);

            final String accessToken = token;
            exams = fetchDiscoveryExams(client, accessToken, safeRequest).stream()
                    .map(exam -> toDiscoveryExam(client, accessToken, exam, safeRequest))
                    .sorted(Comparator.comparing(AiReviewDtos.ReviewExamOption::getExamDate, Comparator.nullsLast(String::compareTo)).reversed())
                    .toList();

            AiReviewDtos.ReviewContext context = looseReviewContext(account, safeRequest, query, selectedTeacherGuid(teachers), null);
            if (context != null && !blank(context.getTeacherGuid()) && !blank(context.getKm()) && !blank(context.getTh())) {
                try {
                    JsonNode configRaw = reviewJson(HttpClient.newHttpClient(), context, "/Review/initYJConfig", Map.of(
                            "yjType", context.getYjType(),
                            "teacherGuid", context.getTeacherGuid(),
                            "km", context.getKm(),
                            "th", context.getTh()
                    ));
                    config = toReviewConfig(parseDataNode(configRaw));
                    context = looseReviewContext(account, safeRequest, query, selectedTeacherGuid(teachers), config);
                } catch (Exception ignored) {
                    // 参数发现不因为阅卷配置接口临时失败而中断，老师仍可在高级参数里兜底。
                }
            }

            return AiReviewDtos.ReviewDiscoveryResponse.builder()
                    .configured(true)
                    .message("已登录七天并拉取账号可用参数")
                    .cookieReady(!blank(account.getCookieText()))
                    .suggestedContext(context)
                    .identities(identities)
                    .teachers(teachers)
                    .exams(exams)
                    .subjects(mergeSubjects(safeRequest, query, config))
                    .questionGroups(config == null ? List.of() : config.getQuestionGroups())
                    .config(config)
                    .rawLogin(null)
                    .build();
        } catch (Exception ex) {
            return AiReviewDtos.ReviewDiscoveryResponse.builder()
                    .configured(false)
                    .message("自动读取失败: " + compactError(ex.getMessage()))
                    .cookieReady(!blank(account.getCookieText()))
                    .suggestedContext(looseReviewContext(account, safeRequest, query, selectedTeacherGuid(teachers), null))
                    .identities(identities)
                    .teachers(teachers)
                    .exams(exams)
                    .subjects(mergeSubjects(safeRequest, query, null))
                    .questionGroups(List.of())
                    .config(null)
                    .rawLogin(null)
                    .build();
        }
    }

    public AiReviewDtos.ScoreSuggestionResponse suggestScore(ReviewAccountEntity account, AiReviewDtos.ScoreSuggestionRequest request) {
        AiConfig config = loadVisionConfig();
        if (!config.enabled() || blank(config.apiKey())) {
            return AiReviewDtos.ScoreSuggestionResponse.builder()
                    .configured(false)
                    .message("未配置 OpenAI 图片识别 Key")
                    .providerName(config.providerName())
                    .modelName(config.modelName())
                    .build();
        }
        AiReviewDtos.ReviewContext context = reviewContext(account, request);
        AiReviewDtos.ReviewScript script = request.getScript();
        if (script == null || blank(script.getImageUrl())) {
            return AiReviewDtos.ScoreSuggestionResponse.builder()
                    .configured(true)
                    .message("当前答卷没有图片，无法给分")
                    .providerName(config.providerName())
                    .modelName(config.modelName())
                    .build();
        }
        try {
            AiProviderResult result = callScoreSuggestion(config, context, script, request.getRubricText());
            return AiReviewDtos.ScoreSuggestionResponse.builder()
                    .configured(true)
                    .message("AI 建议完成")
                    .providerName(config.providerName())
                    .modelName(config.modelName())
                    .suggestedScore(result.score())
                    .comment(result.comment())
                    .rawText(result.rawText())
                    .usage(result.usage())
                    .build();
        } catch (Exception ex) {
            return AiReviewDtos.ScoreSuggestionResponse.builder()
                    .configured(true)
                    .message("AI 建议失败: " + compactError(ex.getMessage()))
                    .providerName(config.providerName())
                    .modelName(config.modelName())
                    .build();
        }
    }

    public AiReviewDtos.SubmitScoreResponse submitScore(ReviewAccountEntity account, AiReviewDtos.SubmitScoreRequest request) {
        AiReviewDtos.ReviewContext context = reviewContext(account, request);
        if (blank(request.getRegionGuid())) {
            throw new IllegalArgumentException("缺少 regionGuid，不能提交分数");
        }
        if (request.getScore() == null) {
            throw new IllegalArgumentException("缺少分数，不能提交");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("score", scoreText(request.getScore()));
        form.put("remark", normalize(request.getRemark()));
        form.put("scoreXTF", "[]");
        form.put("regionGuid", request.getRegionGuid().trim());
        form.put("yjType", context.getYjType());
        form.put("km", context.getKm());
        form.put("teacherGuid", context.getTeacherGuid());
        form.put("tag", "[{\"th\":\"" + escapeJson(context.getTh()) + "\",\"tag\":\"" + escapeJson(normalize(request.getTag())) + "\"}]");
        form.put("tz", context.getTh());
        form.put("direction", context.getDirection());
        form.put("duration", String.valueOf(request.getDuration() == null ? 1 : Math.max(request.getDuration(), 1)));
        try {
            String raw = reviewText(HttpClient.newHttpClient(), context, "/Review/guid", form);
            boolean success = raw != null && raw.contains("+OK");
            if (success) {
                touchAccount(account);
            }
            return AiReviewDtos.SubmitScoreResponse.builder()
                    .success(success)
                    .message(success ? "七天已接收分数" : "七天未返回 +OK")
                    .rawText(raw)
                    .build();
        } catch (Exception ex) {
            return AiReviewDtos.SubmitScoreResponse.builder()
                    .success(false)
                    .message("提交失败: " + compactError(ex.getMessage()))
                    .rawText("")
                    .build();
        }
    }

    private AiReviewDtos.ReviewContext reviewContext(ReviewAccountEntity account, AiReviewDtos.ReviewInitRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("缺少阅卷参数");
        }
        String reviewUrl = normalize(request.getReviewUrl());
        Map<String, String> query = parseQuery(reviewUrl);
        String baseUrl = baseUrl(account, reviewUrl);
        String yjType = firstNonBlank(request.getYjType(), query.get("yjType"), "yj");
        String teacherGuid = firstNonBlank(request.getTeacherGuid(), query.get("teacherGuid"), "");
        String km = firstNonBlank(request.getKm(), query.get("km"), "");
        String th = firstNonBlank(request.getTh(), query.get("th"), "");
        if (teacherGuid.isBlank() || km.isBlank() || th.isBlank()) {
            throw new IllegalArgumentException("请填写阅卷链接，或补齐 teacherGuid、科目和题号");
        }
        int reviewMode = request.getReviewMode() == null
                ? intValue(query.get("reviewMode"), 0)
                : request.getReviewMode();
        int viewIndex = request.getViewIndex() == null ? 0 : Math.max(request.getViewIndex(), 0);
        return AiReviewDtos.ReviewContext.builder()
                .reviewAccountId(account.getId())
                .accountName(account.getAccountName())
                .baseUrl(baseUrl)
                .reviewUrl(reviewUrl.isBlank() ? reviewUrl(baseUrl, yjType, teacherGuid, km, th, reviewMode) : reviewUrl)
                .yjType(yjType)
                .teacherGuid(teacherGuid)
                .km(km)
                .th(th)
                .reviewMode(reviewMode)
                .direction(firstNonBlank(request.getDirection(), query.get("direction"), "1"))
                .viewIndex(viewIndex)
                .build();
    }

    private AiReviewDtos.ReviewContext looseReviewContext(ReviewAccountEntity account,
                                                          AiReviewDtos.ReviewDiscoveryRequest request,
                                                          Map<String, String> query,
                                                          String teacherGuidFallback,
                                                          AiReviewDtos.ReviewConfig config) {
        String reviewUrl = normalize(request.getReviewUrl());
        String baseUrl = baseUrl(account, reviewUrl);
        String yjType = firstNonBlank(request.getYjType(), query.get("yjType"), "yj");
        String teacherGuid = firstNonBlank(request.getTeacherGuid(), query.get("teacherGuid"), teacherGuidFallback);
        String km = firstNonBlank(request.getKm(), query.get("km"), firstFromList(mergeSubjects(request, query, config)));
        String th = firstNonBlank(request.getTh(), query.get("th"), firstFromList(config == null ? List.of() : config.getQuestionGroups()));
        if (blank(th)) {
            th = "1";
        }
        int reviewMode = request.getReviewMode() == null
                ? intValue(query.get("reviewMode"), 0)
                : Math.max(request.getReviewMode(), 0);
        int viewIndex = request.getViewIndex() == null ? 0 : Math.max(request.getViewIndex(), 0);
        return AiReviewDtos.ReviewContext.builder()
                .reviewAccountId(account.getId())
                .accountName(account.getAccountName())
                .baseUrl(baseUrl)
                .reviewUrl(reviewUrl.isBlank() && !blank(teacherGuid)
                        ? reviewUrl(baseUrl, yjType, teacherGuid, km, th, reviewMode)
                        : reviewUrl)
                .yjType(yjType)
                .teacherGuid(teacherGuid)
                .km(km)
                .th(th)
                .reviewMode(reviewMode)
                .direction(firstNonBlank(request.getDirection(), query.get("direction"), "1"))
                .viewIndex(viewIndex)
                .build();
    }

    private AiReviewDtos.ReviewContext reviewContext(ReviewAccountEntity account, AiReviewDtos.ScoreSuggestionRequest request) {
        AiReviewDtos.ReviewInitRequest initRequest = new AiReviewDtos.ReviewInitRequest();
        initRequest.setReviewAccountId(request.getReviewAccountId());
        initRequest.setReviewUrl(request.getReviewUrl());
        initRequest.setYjType(request.getYjType());
        initRequest.setTeacherGuid(request.getTeacherGuid());
        initRequest.setKm(request.getKm());
        initRequest.setTh(request.getTh());
        initRequest.setReviewMode(request.getReviewMode());
        initRequest.setDirection(request.getDirection());
        initRequest.setViewIndex(request.getViewIndex());
        return reviewContext(account, initRequest);
    }

    private JsonNode loginFx(HttpClient client, ReviewAccountEntity account) throws IOException, InterruptedException {
        String password = credentialCipherService.decrypt(account.getEncryptedPassword());
        if (blank(account.getLoginName()) || blank(password)) {
            throw new IllegalArgumentException("该阅卷账号未保存登录账号或密码，无法自动登录读取配置");
        }
        return postFx(client, "/fx/User/Login", Map.of(
                "userCode", account.getLoginName(),
                "password", password
        ), null);
    }

    private void enterTenantFx(HttpClient client, String token, AiReviewDtos.ReviewIdentityOption identity) throws IOException, InterruptedException {
        postFx(client, "/fx/User/EntryTenant", Map.of(
                "code", identity.getCode(),
                "globalRole", identity.getGlobalRole() == null ? 2 : identity.getGlobalRole(),
                "token", token
        ), token);
    }

    private List<JsonNode> fetchDiscoveryExams(HttpClient client,
                                               String token,
                                               AiReviewDtos.ReviewDiscoveryRequest request) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("DataSource", "-1");
        payload.put("endTime", currentSchoolYearEnd());
        payload.put("examName", blank(request.getExamName()) ? "" : request.getExamName().trim());
        payload.put("examType", sevenDayProperties.getExamType());
        payload.put("grade", sevenDayProperties.getGrade());
        payload.put("pageIndex", 1);
        payload.put("pageSize", 30);
        payload.put("publicType", "");
        payload.put("startTime", currentSchoolYearStart());
        payload.put("timedata", "");
        payload.put("token", token);
        payload.put("year", "");
        JsonNode response = postFx(client, "/fx/ExamInfo/List", payload, token);
        List<JsonNode> exams = new ArrayList<>();
        response.path("data").path("list").forEach(exams::add);
        if (exams.isEmpty()) {
            response.path("data").path("List").forEach(exams::add);
        }
        String selectedGuid = normalize(request.getExamGuid());
        String selectedName = normalizeSearchText(request.getExamName());
        exams.sort(Comparator.comparing(this::extractExamDate).reversed());
        if (!blank(selectedGuid) || !blank(selectedName)) {
            exams.sort((left, right) -> Boolean.compare(
                    examMatches(right, selectedGuid, selectedName),
                    examMatches(left, selectedGuid, selectedName)
            ));
        }
        return exams.stream().limit(12).toList();
    }

    private AiReviewDtos.ReviewExamOption toDiscoveryExam(HttpClient client,
                                                          String token,
                                                          JsonNode exam,
                                                          AiReviewDtos.ReviewDiscoveryRequest request) {
        String examGuid = firstText(exam, List.of("Guid", "ExamGuid", "examGuid", "guid"));
        String examName = firstText(exam, List.of("Name", "ExamName", "examName", "name"));
        String examRuCode = firstText(exam, List.of("RuCode", "ExamRuCode", "examRuCode", "SchoolCode", "TenantCode"));
        String selectedGuid = normalize(request.getExamGuid());
        String selectedName = normalizeSearchText(request.getExamName());
        String ruleGuid = "";
        if (!blank(examGuid)) {
            try {
                ruleGuid = fetchRuleGuidFx(client, token, examGuid);
            } catch (Exception ignored) {
                ruleGuid = "";
            }
        }
        return AiReviewDtos.ReviewExamOption.builder()
                .examGuid(examGuid)
                .examName(examName)
                .examRuCode(blank(examRuCode) ? firstNonBlank(request.getTenantCode(), sevenDayProperties.getSchoolCode(), "") : examRuCode)
                .examDate(extractExamDate(exam).toString())
                .ruleGuid(ruleGuid)
                .selected(examMatches(exam, selectedGuid, selectedName))
                .build();
    }

    private String fetchRuleGuidFx(HttpClient client, String token, String examGuid) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("examGuid", examGuid);
        payload.put("token", token);
        JsonNode response = postFx(client, "/fx/ExamInfo/ExamInfoRuleList", payload, token);
        for (JsonNode rule : response.path("data").path("list")) {
            String name = firstText(rule, List.of("Name", "name"));
            if (name.contains("原始分")) {
                return firstText(rule, List.of("RuleGuid", "ruleGuid", "Guid", "guid"));
            }
        }
        JsonNode first = response.path("data").path("list").path(0);
        return firstText(first, List.of("RuleGuid", "ruleGuid", "Guid", "guid"));
    }

    private JsonNode postFx(HttpClient client, String path, Object payload, String token) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(trimTrailingSlash(sevenDayProperties.getBaseUrl(), DEFAULT_FX_BASE_URL) + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json;charset=UTF-8")
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", trimTrailingSlash(sevenDayProperties.getBaseUrl(), DEFAULT_FX_BASE_URL))
                .header("Referer", trimTrailingSlash(sevenDayProperties.getBaseUrl(), DEFAULT_FX_BASE_URL) + "/")
                .header("guid", requestGuid());
        if (!blank(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("token", token);
        }
        HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private List<AiReviewDtos.ReviewIdentityOption> identityFallbacks(ReviewAccountEntity account,
                                                                      AiReviewDtos.ReviewDiscoveryRequest request) {
        List<AiReviewDtos.ReviewIdentityOption> options = new ArrayList<>();
        addIdentity(options,
                firstNonBlank(request.getTenantCode(), account.getTenantCode(), sevenDayProperties.getSchoolCode()),
                firstNonBlank(request.getTenantName(), account.getTenantName(), ""),
                request.getGlobalRole() == null ? 2 : request.getGlobalRole(),
                "老师",
                "账号配置",
                true);
        return options;
    }

    private List<AiReviewDtos.ReviewIdentityOption> discoverIdentities(JsonNode root,
                                                                       ReviewAccountEntity account,
                                                                       AiReviewDtos.ReviewDiscoveryRequest request) {
        List<AiReviewDtos.ReviewIdentityOption> options = new ArrayList<>(identityFallbacks(account, request));
        collectIdentityOptions(root, options);
        AiReviewDtos.ReviewIdentityOption selected = selectedIdentity(options, account, request);
        if (selected == null && !options.isEmpty()) {
            selected = options.get(0);
        }
        String selectedKey = selected == null ? "" : selected.getCode() + "#" + selected.getGlobalRole();
        Set<String> seen = new HashSet<>();
        return options.stream()
                .map(item -> AiReviewDtos.ReviewIdentityOption.builder()
                        .code(item.getCode())
                        .name(item.getName())
                        .globalRole(item.getGlobalRole())
                        .roleName(item.getRoleName())
                        .source(item.getSource())
                        .selected((item.getCode() + "#" + item.getGlobalRole()).equals(selectedKey))
                        .build())
                .filter(item -> !blank(item.getCode()))
                .filter(item -> seen.add(identityKey(item)))
                .toList();
    }

    private void collectIdentityOptions(JsonNode node, List<AiReviewDtos.ReviewIdentityOption> options) {
        collectIdentityOptions(node, options, new HashSet<>(), 0);
    }

    private void collectIdentityOptions(JsonNode node, List<AiReviewDtos.ReviewIdentityOption> options, Set<JsonNode> visited, int depth) {
        if (node == null || node.isNull() || node.isMissingNode() || visited.contains(node) || depth > 8) {
            return;
        }
        visited.add(node);
        if (node.isObject()) {
            String code = firstText(node, List.of("code", "Code", "schoolCode", "SchoolCode", "tenantCode", "TenantCode", "ruCode", "RuCode", "OrgCode", "orgCode"));
            Integer globalRole = firstInteger(node, List.of("globalRole", "GlobalRole", "role", "Role", "roleType", "RoleType"));
            String name = firstText(node, List.of("name", "Name", "schoolName", "SchoolName", "tenantName", "TenantName", "orgName", "OrgName", "ruName", "RuName"));
            if (!blank(code)) {
                addIdentity(options,
                        code,
                        name,
                        globalRole == null ? 2 : globalRole,
                        roleName(globalRole),
                        "登录返回",
                        false);
            }
            node.forEach(child -> collectIdentityOptions(child, options, visited, depth + 1));
            return;
        }
        if (node.isArray()) {
            node.forEach(child -> collectIdentityOptions(child, options, visited, depth + 1));
        }
    }

    private void addIdentity(List<AiReviewDtos.ReviewIdentityOption> options,
                             String code,
                             String name,
                             Integer globalRole,
                             String roleName,
                             String source,
                             boolean selected) {
        String normalizedCode = normalize(code);
        if (normalizedCode.isBlank()) {
            return;
        }
        int role = globalRole == null ? 2 : globalRole;
        boolean exists = options.stream()
                .anyMatch(item -> normalizedCode.equals(item.getCode()) && role == (item.getGlobalRole() == null ? 2 : item.getGlobalRole()));
        if (exists) {
            return;
        }
        options.add(AiReviewDtos.ReviewIdentityOption.builder()
                .code(normalizedCode)
                .name(blank(name) ? normalizedCode : name.trim())
                .globalRole(role)
                .roleName(blank(roleName) ? roleName(role) : roleName)
                .source(source)
                .selected(selected)
                .build());
    }

    private AiReviewDtos.ReviewIdentityOption selectedIdentity(List<AiReviewDtos.ReviewIdentityOption> options,
                                                               ReviewAccountEntity account,
                                                               AiReviewDtos.ReviewDiscoveryRequest request) {
        String requestCode = normalize(request.getTenantCode());
        Integer requestRole = request.getGlobalRole();
        if (!blank(requestCode)) {
            Optional<AiReviewDtos.ReviewIdentityOption> matched = options.stream()
                    .filter(item -> requestCode.equals(item.getCode()))
                    .filter(item -> requestRole == null || requestRole.equals(item.getGlobalRole()))
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        String accountCode = normalize(account.getTenantCode());
        if (!blank(accountCode)) {
            Optional<AiReviewDtos.ReviewIdentityOption> matched = options.stream()
                    .filter(item -> accountCode.equals(item.getCode()))
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        String defaultCode = normalize(sevenDayProperties.getSchoolCode());
        if (!blank(defaultCode)) {
            Optional<AiReviewDtos.ReviewIdentityOption> matched = options.stream()
                    .filter(item -> defaultCode.equals(item.getCode()))
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        return options.isEmpty() ? null : options.get(0);
    }

    private String identityKey(AiReviewDtos.ReviewIdentityOption identity) {
        return identity.getCode() + "#" + (identity.getGlobalRole() == null ? 2 : identity.getGlobalRole());
    }

    private List<AiReviewDtos.ReviewTeacherOption> teacherFallbacks(AiReviewDtos.ReviewDiscoveryRequest request,
                                                                    Map<String, String> query) {
        List<AiReviewDtos.ReviewTeacherOption> teachers = new ArrayList<>();
        String teacherGuid = firstNonBlank(request.getTeacherGuid(), query.get("teacherGuid"), "");
        addTeacher(teachers, teacherGuid, "", "", "阅卷链接", true);
        return teachers;
    }

    private List<AiReviewDtos.ReviewTeacherOption> discoverTeachers(JsonNode root,
                                                                    AiReviewDtos.ReviewDiscoveryRequest request,
                                                                    Map<String, String> query) {
        List<AiReviewDtos.ReviewTeacherOption> teachers = new ArrayList<>(teacherFallbacks(request, query));
        collectTeacherOptions(root, teachers);
        String selectedGuid = selectedTeacherGuid(teachers);
        Set<String> seen = new HashSet<>();
        return teachers.stream()
                .map(item -> AiReviewDtos.ReviewTeacherOption.builder()
                        .teacherGuid(item.getTeacherGuid())
                        .teacherName(item.getTeacherName())
                        .userCode(item.getUserCode())
                        .source(item.getSource())
                        .selected(!blank(item.getTeacherGuid()) && item.getTeacherGuid().equals(selectedGuid))
                        .build())
                .filter(item -> !blank(item.getTeacherGuid()))
                .filter(item -> seen.add(item.getTeacherGuid()))
                .toList();
    }

    private void collectTeacherOptions(JsonNode node, List<AiReviewDtos.ReviewTeacherOption> teachers) {
        collectTeacherOptions(node, teachers, new HashSet<>(), 0);
    }

    private void collectTeacherOptions(JsonNode node, List<AiReviewDtos.ReviewTeacherOption> teachers, Set<JsonNode> visited, int depth) {
        if (node == null || node.isNull() || node.isMissingNode() || visited.contains(node) || depth > 8) {
            return;
        }
        visited.add(node);
        if (node.isObject()) {
            String guid = firstText(node, List.of("teacherGuid", "TeacherGuid", "evGuid", "EvGuid", "guid", "Guid", "userGuid", "UserGuid"));
            String name = firstText(node, List.of("teacherName", "TeacherName", "name", "Name", "userName", "UserName", "realName", "RealName"));
            String userCode = firstText(node, List.of("userCode", "UserCode", "loginName", "LoginName", "phone", "Phone"));
            if (looksLikeGuid(guid)) {
                addTeacher(teachers, guid, name, userCode, "登录返回", false);
            }
            node.forEach(child -> collectTeacherOptions(child, teachers, visited, depth + 1));
            return;
        }
        if (node.isArray()) {
            node.forEach(child -> collectTeacherOptions(child, teachers, visited, depth + 1));
        }
    }

    private void addTeacher(List<AiReviewDtos.ReviewTeacherOption> teachers,
                            String teacherGuid,
                            String teacherName,
                            String userCode,
                            String source,
                            boolean selected) {
        String normalizedGuid = normalize(teacherGuid);
        if (!looksLikeGuid(normalizedGuid)) {
            return;
        }
        boolean exists = teachers.stream().anyMatch(item -> normalizedGuid.equals(item.getTeacherGuid()));
        if (exists) {
            return;
        }
        teachers.add(AiReviewDtos.ReviewTeacherOption.builder()
                .teacherGuid(normalizedGuid)
                .teacherName(blank(teacherName) ? "当前教师" : teacherName.trim())
                .userCode(normalize(userCode))
                .source(source)
                .selected(selected)
                .build());
    }

    private String selectedTeacherGuid(List<AiReviewDtos.ReviewTeacherOption> teachers) {
        return teachers.stream()
                .filter(AiReviewDtos.ReviewTeacherOption::isSelected)
                .map(AiReviewDtos.ReviewTeacherOption::getTeacherGuid)
                .filter(value -> !blank(value))
                .findFirst()
                .orElseGet(() -> teachers.stream()
                        .map(AiReviewDtos.ReviewTeacherOption::getTeacherGuid)
                        .filter(value -> !blank(value))
                        .findFirst()
                        .orElse(""));
    }

    private List<String> mergeSubjects(AiReviewDtos.ReviewDiscoveryRequest request,
                                       Map<String, String> query,
                                       AiReviewDtos.ReviewConfig config) {
        List<String> subjects = new ArrayList<>();
        appendDistinct(subjects, request.getKm());
        appendDistinct(subjects, query.get("km"));
        DEFAULT_SUBJECTS.forEach(subject -> appendDistinct(subjects, subject));
        return subjects;
    }


    private AiReviewDtos.ReviewContext reviewContext(ReviewAccountEntity account, AiReviewDtos.SubmitScoreRequest request) {
        AiReviewDtos.ReviewInitRequest initRequest = new AiReviewDtos.ReviewInitRequest();
        initRequest.setReviewAccountId(request.getReviewAccountId());
        initRequest.setReviewUrl(request.getReviewUrl());
        initRequest.setYjType(request.getYjType());
        initRequest.setTeacherGuid(request.getTeacherGuid());
        initRequest.setKm(request.getKm());
        initRequest.setTh(request.getTh());
        initRequest.setDirection(request.getDirection());
        return reviewContext(account, initRequest);
    }

    private Map<String, Object> dataPayload(AiReviewDtos.ReviewContext context) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("viewIndex", context.getViewIndex());
        payload.put("yjType", context.getYjType());
        payload.put("fl", "");
        payload.put("km", context.getKm());
        payload.put("teacherGuid", context.getTeacherGuid());
        payload.put("th", context.getTh());
        payload.put("recodeGuid", "");
        payload.put("reviewMode", context.getReviewMode());
        payload.put("direction", context.getDirection());
        return payload;
    }

    private JsonNode reviewJson(HttpClient client,
                                AiReviewDtos.ReviewContext context,
                                String path,
                                Map<String, Object> document) throws IOException, InterruptedException {
        String raw = reviewText(client, context, path, Map.of("_septnet_document", objectMapper.writeValueAsString(document)));
        return objectMapper.readTree(raw);
    }

    private String reviewText(HttpClient client,
                              AiReviewDtos.ReviewContext context,
                              String path,
                              Map<String, String> form) throws IOException, InterruptedException {
        String cookie = reviewCookieHeader(accountCookie(context.getReviewAccountId()));
        String body = formBody(form);
        HttpResponse<String> response = sendReviewRequest(client, context, path, cookie, body);
        if (shouldRefreshReviewSession(response)) {
            cookie = reviewCookieHeader(refreshAccountCookie(context.getReviewAccountId()));
            response = sendReviewRequest(client, context, path, cookie, body);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("七天阅卷接口请求失败: " + response.statusCode());
        }
        return response.body();
    }

    private HttpResponse<String> sendReviewRequest(HttpClient client,
                                                   AiReviewDtos.ReviewContext context,
                                                   String path,
                                                   String cookie,
                                                   String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(context.getBaseUrl() + path))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "*/*")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("Cookie", cookie)
                .header("Origin", context.getBaseUrl())
                .header("Referer", context.getReviewUrl())
                .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("guid", requestGuid())
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private boolean shouldRefreshReviewSession(HttpResponse<String> response) {
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            return true;
        }
        String body = normalize(response.body());
        return response.statusCode() == 200
                && (body.contains("请登录")
                || body.contains("登录超时")
                || body.contains("登录已过期")
                || body.contains("ticket失效")
                || body.contains("未登录"));
    }

    private String accountCookie(Long reviewAccountId) {
        ReviewAccountEntity account = reviewAccountRepository.findById(reviewAccountId)
                .orElseThrow(() -> new IllegalArgumentException("未找到阅卷账号"));
        String cookie = normalize(account.getCookieText());
        if (cookie.isBlank()) {
            cookie = loginAndSaveCookie(account);
        }
        return cookie;
    }

    private String refreshAccountCookie(Long reviewAccountId) {
        ReviewAccountEntity account = reviewAccountRepository.findById(reviewAccountId)
                .orElseThrow(() -> new IllegalArgumentException("未找到阅卷账号"));
        return loginAndSaveCookie(account);
    }

    private String loginAndSaveCookie(ReviewAccountEntity account) {
        try {
            CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
            HttpClient client = HttpClient.newBuilder()
                    .cookieHandler(cookieManager)
                    .connectTimeout(Duration.ofSeconds(20))
                    .build();
            JsonNode loginRaw = loginFx(client, account);
            String token = loginRaw.path("data").path("token").asText("");
            if (token.isBlank()) {
                token = firstTextDeep(loginRaw, List.of("token", "Token", "accessToken", "AccessToken"));
            }
            String cookie = mergeCookieText(account.getCookieText(), cookieHeader(cookieManager), token);
            if (cookie.isBlank()) {
                throw new IllegalStateException("七天登录成功但未返回可用登录态");
            }
            account.setAccessToken(blankToNull(token));
            account.setCookieText(cookie);
            account.setLastLoginAt(LocalDateTime.now());
            account.setLastSyncAt(LocalDateTime.now());
            reviewAccountRepository.save(account);
            return cookie;
        } catch (Exception ex) {
            throw new IllegalArgumentException("阅卷账号自动登录失败: " + compactError(ex.getMessage()));
        }
    }

    private JsonNode parseDataNode(JsonNode root) throws IOException {
        JsonNode data = root.path("data");
        if (data.isTextual()) {
            return objectMapper.readTree(data.asText("{}"));
        }
        return data;
    }

    private AiReviewDtos.ReviewConfig toReviewConfig(JsonNode data) {
        JsonNode firstConfig = data.path("configs").path(0);
        JsonNode warning = firstConfig.path("warning");
        List<String> tags = new ArrayList<>();
        firstConfig.path("tags").forEach(item -> {
            if (item.isTextual() && !item.asText("").isBlank()) {
                tags.add(item.asText(""));
            }
        });
        List<String> questionGroups = new ArrayList<>();
        data.path("tzTypes").forEach(item -> {
            String tz = item.path("tz").asText("");
            if (!tz.isBlank()) {
                questionGroups.add(tz);
            }
        });
        return AiReviewDtos.ReviewConfig.builder()
                .examName(data.path("examName").asText(""))
                .userId(data.path("userID").asText(""))
                .total(intNode(data.path("total")))
                .all(intNode(data.path("all")))
                .fullScore(decimalNode(firstConfig.path("full")))
                .minScore(decimalNode(warning.path("min")))
                .maxScore(decimalNode(warning.path("max")))
                .tags(tags)
                .questionGroups(questionGroups)
                .raw(data)
                .build();
    }

    private AiReviewDtos.ReviewData toReviewData(JsonNode data, Integer currentViewIndex) {
        List<AiReviewDtos.ReviewScript> scripts = new ArrayList<>();
        data.path("list").forEach(item -> scripts.add(toReviewScript(item)));
        return AiReviewDtos.ReviewData.builder()
                .all(intNode(data.path("all")))
                .selfYj(intNode(data.path("selfyj")))
                .nextViewIndex((currentViewIndex == null ? 0 : Math.max(currentViewIndex, 0)) + 1)
                .scripts(scripts)
                .build();
    }

    private AiReviewDtos.ReviewScript toReviewScript(JsonNode item) {
        JsonNode image = item.path("image");
        return AiReviewDtos.ReviewScript.builder()
                .id(intNode(item.path("id")))
                .guid(item.path("guid").asText(""))
                .responseGuid(item.path("responseGuid").asText(""))
                .evGuid(item.path("evGuid").asText(""))
                .imageUrl(image.path("url").asText(""))
                .imageUrl2(image.path("url2").asText(""))
                .imageWidth(intNode(image.path("width")))
                .imageHeight(intNode(image.path("height")))
                .className(item.path("className").asText(""))
                .studentName(item.path("studentName").asText(""))
                .marked(item.path("marked").asBoolean(false))
                .markedTime(item.path("markedTime").asText(""))
                .raw(item)
                .build();
    }

    private AiProviderResult callScoreSuggestion(AiConfig config,
                                                 AiReviewDtos.ReviewContext context,
                                                 AiReviewDtos.ReviewScript script,
                                                 String rubricText) throws IOException, InterruptedException {
        List<Map<String, Object>> content = new ArrayList<>();
        content.add(Map.of(
                "type", "text",
                "text", scorePrompt(context, script, rubricText)
        ));
        content.add(Map.of(
                "type", "image_url",
                "image_url", Map.of("url", visionImageDataUrl(script.getImageUrl()))
        ));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.modelName());
        body.put("stream", false);
        body.put("temperature", 0.0);
        body.put("max_tokens", 500);
        body.put("messages", List.of(
                Map.of("role", "system", "content", scoreSystemPrompt()),
                Map.of("role", "user", "content", content)
        ));
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(trimTrailingSlash(config.apiBaseUrl(), DEFAULT_VISION_API_BASE_URL) + "/chat/completions"))
                .timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + compactError(response.body()));
        }
        JsonNode root = objectMapper.readTree(response.body());
        String text = root.path("choices").path(0).path("message").path("content").asText("");
        if (text.isBlank()) {
            throw new IllegalStateException("AI 未返回给分内容");
        }
        BigDecimal score = extractScore(text);
        JsonNode usage = root.path("usage");
        return new AiProviderResult(score, text, text, AiAnalysisDtos.AiUsage.builder()
                .promptTokens(usage.path("prompt_tokens").isNumber() ? usage.path("prompt_tokens").asInt() : null)
                .completionTokens(usage.path("completion_tokens").isNumber() ? usage.path("completion_tokens").asInt() : null)
                .totalTokens(usage.path("total_tokens").isNumber() ? usage.path("total_tokens").asInt() : null)
                .build());
    }

    private String scoreSystemPrompt() {
        return """
                你是英语作文阅卷助手。只根据图片内容和评分规则给出建议分，不要替老师最终提交。
                必须输出严格 JSON，不要 Markdown，不要代码块：
                {"suggestedScore": 0, "comment": "简短说明"}
                suggestedScore 必须是数字，且不得超过题目满分。看不清、空白、无作答时给 0 并说明原因。
                """;
    }

    private String scorePrompt(AiReviewDtos.ReviewContext context,
                               AiReviewDtos.ReviewScript script,
                               String rubricText) {
        return """
                请为这份答卷给出建议分。
                科目：%s
                题号：%s
                试题ID：%s
                答卷 guid：%s
                评分规则：%s
                只返回 JSON。
                """.formatted(
                context.getKm(),
                context.getTh(),
                script.getId() == null ? "-" : script.getId(),
                script.getGuid(),
                blank(rubricText) ? "本题按满分制评分；若图片为空白或未作答，建议 0 分。请结合书写内容、完整度、语言表达、错误多少估分。" : rubricText.trim()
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
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300 || response.body() == null || response.body().length == 0) {
                throw new IllegalStateException("图片下载失败: HTTP " + response.statusCode());
            }
            if (response.body().length > 8 * 1024 * 1024) {
                throw new IllegalStateException("图片超过 8MB，不能提交给图片识别");
            }
            return inferImageMimeType(url, response.headers().firstValue("Content-Type").orElse(""))
                    + ";base64," + Base64.getEncoder().encodeToString(response.body());
        } catch (Exception ex) {
            throw new IllegalStateException("图片转 Base64 失败: " + ex.getMessage());
        }
    }

    private String inferImageMimeType(String url, String contentType) {
        String normalizedContentType = normalize(contentType).toLowerCase();
        if (normalizedContentType.startsWith("image/")) {
            return "data:" + normalizedContentType.split(";", 2)[0];
        }
        String lowerUrl = normalize(url).toLowerCase();
        if (lowerUrl.contains(".png")) {
            return "data:image/png";
        }
        if (lowerUrl.contains(".webp")) {
            return "data:image/webp";
        }
        if (lowerUrl.contains(".gif")) {
            return "data:image/gif";
        }
        return "data:image/jpeg";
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

    private BigDecimal extractScore(String text) throws IOException {
        try {
            JsonNode root = objectMapper.readTree(stripCodeFence(text));
            JsonNode score = root.path("suggestedScore");
            if (score.isNumber() || score.isTextual()) {
                return new BigDecimal(score.asText());
            }
        } catch (Exception ignored) {
            Matcher matcher = SCORE_PATTERN.matcher(text);
            if (matcher.find()) {
                return new BigDecimal(matcher.group(1));
            }
        }
        throw new IOException("AI 返回中没有 suggestedScore");
    }

    private String stripCodeFence(String text) {
        String normalized = normalize(text);
        if (normalized.startsWith("```")) {
            normalized = normalized.replaceFirst("^```(?:json)?", "").replaceFirst("```$", "").trim();
        }
        return normalized;
    }

    private void touchAccount(ReviewAccountEntity account) {
        account.setLastSyncAt(LocalDateTime.now());
        reviewAccountRepository.save(account);
    }

    private String cookieHeader(CookieManager cookieManager) {
        return cookieManager.getCookieStore().getCookies().stream()
                .filter(cookie -> !cookie.hasExpired())
                .map(cookie -> cookie.getName() + "=" + cookie.getValue())
                .distinct()
                .reduce((left, right) -> left + "; " + right)
                .orElse("");
    }

    private String mergeCookieText(String existingCookie, String discoveredCookie, String token) {
        Map<String, String> values = parseCookieText(existingCookie);
        values.putAll(parseCookieText(discoveredCookie));
        if (!blank(token)) {
            values.put("7netticket", token);
        }
        return values.entrySet().stream()
                .filter(entry -> !blank(entry.getKey()) && !blank(entry.getValue()))
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .reduce((left, right) -> left + "; " + right)
                .orElse("");
    }

    private Map<String, String> parseCookieText(String cookieText) {
        Map<String, String> values = new LinkedHashMap<>();
        if (blank(cookieText)) {
            return values;
        }
        for (String rawItem : cookieText.split(";")) {
            String item = rawItem.trim();
            int split = item.indexOf('=');
            if (split <= 0) {
                continue;
            }
            String key = item.substring(0, split).trim();
            String value = item.substring(split + 1).trim();
            if (!key.isBlank() && !value.isBlank()) {
                values.put(key, value);
            }
        }
        return values;
    }

    private String reviewCookieHeader(String cookie) {
        StringBuilder builder = new StringBuilder(normalize(cookie));
        Set<String> names = cookieNames(cookie);
        appendCookieDefault(builder, names, "imgW", "0");
        appendCookieDefault(builder, names, "imgH", "0");
        appendCookieDefault(builder, names, "recordid", "");
        appendCookieDefault(builder, names, "recordselth", "");
        appendCookieDefault(builder, names, "recorddscore", "");
        appendCookieDefault(builder, names, "recordgscore", "");
        appendCookieDefault(builder, names, "recordpageIndex", "");
        appendCookieDefault(builder, names, "recordpageSize", "");
        appendCookieDefault(builder, names, "recordtxtType", "");
        appendCookieDefault(builder, names, "recordtag", "");
        appendCookieDefault(builder, names, "recordscores", "");
        appendCookieDefault(builder, names, "usingDirection", "");
        appendCookieDefault(builder, names, "selectNO", "");
        appendCookieDefault(builder, names, "dicFL", "null");
        appendCookieDefault(builder, names, "initStep", "1");
        return builder.toString();
    }

    private Set<String> cookieNames(String cookieText) {
        Set<String> names = new HashSet<>();
        if (blank(cookieText)) {
            return names;
        }
        for (String rawItem : cookieText.split(";")) {
            String item = rawItem.trim();
            if (item.isBlank()) {
                continue;
            }
            int split = item.indexOf('=');
            String key = split <= 0 ? item : item.substring(0, split).trim();
            if (!key.isBlank()) {
                names.add(key);
            }
        }
        return names;
    }

    private void appendCookieDefault(StringBuilder builder, Set<String> names, String key, String value) {
        if (names.contains(key)) {
            return;
        }
        if (builder.length() > 0) {
            builder.append("; ");
        }
        builder.append(key).append("=").append(value);
        names.add(key);
    }

    private String baseUrl(ReviewAccountEntity account, String reviewUrl) {
        if (!blank(reviewUrl)) {
            Matcher matcher = Pattern.compile("^(https?://[^/?#]+)", Pattern.CASE_INSENSITIVE).matcher(reviewUrl.trim());
            if (matcher.find()) {
                return trimTrailingSlash(matcher.group(1), DEFAULT_REVIEW_BASE_URL);
            }
        }
        return trimTrailingSlash(blankToDefault(account.getBaseUrl(), DEFAULT_REVIEW_BASE_URL), DEFAULT_REVIEW_BASE_URL);
    }

    private String reviewUrl(String baseUrl, String yjType, String teacherGuid, String km, String th, int reviewMode) {
        return baseUrl + "/Review?first=yes&reviewMode=" + reviewMode
                + "&km=" + encodeLegacyQueryValue(km)
                + "&th=" + encode(th)
                + "&yjType=" + encode(yjType)
                + "&teacherGuid=" + encode(teacherGuid);
    }

    private Map<String, String> parseQuery(String url) {
        if (blank(url)) {
            return Map.of();
        }
        String query = rawQuery(url);
        if (blank(query)) {
            return Map.of();
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (String item : query.split("&")) {
            String[] pair = item.split("=", 2);
            if (pair.length == 2) {
                values.put(decode(pair[0]), decode(pair[1]));
            }
        }
        return values;
    }

    private String rawQuery(String url) {
        int queryStart = url.indexOf('?');
        if (queryStart < 0 || queryStart == url.length() - 1) {
            return "";
        }
        int fragmentStart = url.indexOf('#', queryStart + 1);
        return fragmentStart < 0 ? url.substring(queryStart + 1) : url.substring(queryStart + 1, fragmentStart);
    }

    private String formBody(Map<String, String> form) {
        return form.entrySet().stream()
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .reduce((left, right) -> left + "&" + right)
                .orElse("");
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private String encodeLegacyQueryValue(String value) {
        String text = value == null ? "" : value;
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < text.length(); index++) {
            char ch = text.charAt(index);
            if (isQuerySafe(ch)) {
                builder.append(ch);
            } else if (ch < 128) {
                builder.append('%').append(String.format("%02X", (int) ch));
            } else {
                builder.append("%u").append(String.format("%04X", (int) ch));
            }
        }
        return builder.toString();
    }

    private boolean isQuerySafe(char ch) {
        return ch >= 'A' && ch <= 'Z'
                || ch >= 'a' && ch <= 'z'
                || ch >= '0' && ch <= '9'
                || ch == '-' || ch == '_' || ch == '.' || ch == '~';
    }

    private String decode(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder normalized = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            if (index + 5 < value.length()
                    && value.charAt(index) == '%'
                    && (value.charAt(index + 1) == 'u' || value.charAt(index + 1) == 'U')) {
                try {
                    normalized.append((char) Integer.parseInt(value.substring(index + 2, index + 6), 16));
                    index += 5;
                } catch (NumberFormatException ex) {
                    normalized.append(value.charAt(index));
                }
            } else {
                normalized.append(value.charAt(index));
            }
        }
        try {
            return java.net.URLDecoder.decode(normalized.toString(), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return normalized.toString();
        }
    }

    private String trimTrailingSlash(String value, String fallback) {
        String normalized = blankToDefault(value, fallback);
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String firstNonBlank(String first, String second, String fallback) {
        if (!blank(first)) {
            return first.trim();
        }
        if (!blank(second)) {
            return second.trim();
        }
        return fallback;
    }

    private String firstFromList(List<String> values) {
        return values == null
                ? ""
                : values.stream().filter(value -> !blank(value)).findFirst().orElse("");
    }

    private void appendDistinct(List<String> values, String value) {
        String normalized = normalize(value);
        if (!normalized.isBlank() && !values.contains(normalized)) {
            values.add(normalized);
        }
    }

    private String firstText(JsonNode node, List<String> fields) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        for (String field : fields) {
            String value = node.path(field).asText("");
            if (!blank(value)) {
                return value.trim();
            }
        }
        return "";
    }

    private String firstTextDeep(JsonNode root, List<String> fields) {
        return firstTextDeep(root, fields, new HashSet<>(), 0);
    }

    private String firstTextDeep(JsonNode node, List<String> fields, Set<JsonNode> visited, int depth) {
        if (node == null || node.isNull() || node.isMissingNode() || visited.contains(node) || depth > 8) {
            return "";
        }
        visited.add(node);
        if (node.isObject()) {
            String direct = firstText(node, fields);
            if (!blank(direct)) {
                return direct;
            }
            for (JsonNode child : node) {
                String value = firstTextDeep(child, fields, visited, depth + 1);
                if (!blank(value)) {
                    return value;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                String value = firstTextDeep(child, fields, visited, depth + 1);
                if (!blank(value)) {
                    return value;
                }
            }
        }
        return "";
    }

    private Integer firstInteger(JsonNode node, List<String> fields) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.path(field);
            if (value.isNumber() || value.isTextual() && !value.asText("").isBlank()) {
                try {
                    return Integer.parseInt(value.asText());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private boolean looksLikeGuid(String value) {
        String normalized = normalize(value);
        return normalized.length() >= 24 && normalized.contains("-");
    }

    private boolean examMatches(JsonNode exam, String selectedGuid, String selectedName) {
        String guid = firstText(exam, List.of("Guid", "ExamGuid", "examGuid", "guid"));
        String name = normalizeSearchText(firstText(exam, List.of("Name", "ExamName", "examName", "name")));
        return !blank(selectedGuid) && selectedGuid.equals(guid)
                || !blank(selectedName) && (name.equals(selectedName) || name.contains(selectedName));
    }

    private LocalDate extractExamDate(JsonNode node) {
        String name = firstText(node, List.of("Name", "ExamName", "examName", "name"));
        Matcher matcher = Pattern.compile("(20\\d{2})(\\d{2})(\\d{2})").matcher(name);
        if (matcher.find()) {
            try {
                return LocalDate.of(
                        Integer.parseInt(matcher.group(1)),
                        Integer.parseInt(matcher.group(2)),
                        Integer.parseInt(matcher.group(3))
                );
            } catch (Exception ignored) {
                return LocalDate.MIN;
            }
        }
        return LocalDate.MIN;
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
        return "yj" + Long.toString(System.currentTimeMillis(), 36);
    }

    private String normalizeSearchText(String value) {
        return normalize(value).replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private String roleName(Integer globalRole) {
        if (globalRole == null) {
            return "老师";
        }
        return switch (globalRole) {
            case 1 -> "管理员";
            case 2 -> "老师";
            case 3 -> "学生";
            case 4 -> "家长";
            default -> "身份 " + globalRole;
        };
    }

    private Integer intNode(JsonNode node) {
        return node.isNumber() || node.isTextual() && !node.asText("").isBlank() ? node.asInt() : null;
    }

    private int intValue(String value, int fallback) {
        if (blank(value)) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private BigDecimal decimalNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || node.asText("").isBlank()) {
            return null;
        }
        return new BigDecimal(node.asText());
    }

    private String scoreText(BigDecimal score) {
        return score.stripTrailingZeros().toPlainString();
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private String escapeJson(String value) {
        return normalize(value).replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String compactError(String body) {
        String text = normalize(body);
        if (text.isBlank()) {
            return "接口未返回错误详情";
        }
        if (text.startsWith("<!DOCTYPE") || text.startsWith("<html") || text.contains("CATCDN错误页面")) {
            return "网关超时或源站异常";
        }
        return text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }

    private record AiConfig(String providerName, String apiBaseUrl, String modelName, String apiKey, boolean enabled) {
    }

    private record AiProviderResult(BigDecimal score, String comment, String rawText, AiAnalysisDtos.AiUsage usage) {
    }
}
