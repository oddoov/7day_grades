package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.dto.AiReviewDtos;
import top.itfswl.sevendg.config.AiReviewProperties;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.entity.AiReviewConfigEntity;
import top.itfswl.sevendg.entity.AiReviewTaskLogEntity;
import top.itfswl.sevendg.entity.AiReviewTaskEntity;
import top.itfswl.sevendg.entity.OperationLogEntity;
import top.itfswl.sevendg.entity.ReviewAccountEntity;
import top.itfswl.sevendg.entity.SiteContentSettingEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.AiReviewTaskMode;
import top.itfswl.sevendg.enums.AiReviewTaskStatus;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.AiReviewConfigRepository;
import top.itfswl.sevendg.repository.AiReviewTaskLogRepository;
import top.itfswl.sevendg.repository.AiReviewTaskRepository;
import top.itfswl.sevendg.repository.NotificationProviderConfigRepository;
import top.itfswl.sevendg.repository.OperationLogRepository;
import top.itfswl.sevendg.repository.ReviewAccountRepository;
import top.itfswl.sevendg.repository.SiteContentSettingRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.SettingService;

import org.springframework.data.domain.PageRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SettingServiceImpl implements SettingService {

    public static final String VISION_PROVIDER_CODE = "OPENAI_VISION";

    private final NotificationProviderConfigRepository notificationProviderConfigRepository;
    private final SevenDaySyncService sevenDaySyncService;
    private final SevenDaySyncTaskService sevenDaySyncTaskService;
    private final SiteContentSettingRepository siteContentSettingRepository;
    private final top.itfswl.sevendg.service.SiteAssetService siteAssetService;
    private final ReviewAccountRepository reviewAccountRepository;
    private final AiReviewConfigRepository aiReviewConfigRepository;
    private final AiReviewTaskRepository aiReviewTaskRepository;
    private final AiReviewTaskLogRepository aiReviewTaskLogRepository;
    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final CredentialCipherService credentialCipherService;
    private final AiReviewProperties aiReviewProperties;
    private final SevenDayReviewService sevenDayReviewService;
    private final AiReviewTaskRunnerService aiReviewTaskRunnerService;
    private final OperationLogRepository operationLogRepository;

    @Override
    public List<SettingDtos.SmtpProviderConfigResponse> smtpProviders() {
        return notificationProviderConfigRepository.findAll().stream()
                .sorted(Comparator.comparing(entity -> entity.toProviderType().name()))
                .map(this::toResponse)
                .toList();
    }

    @Override
    public List<SettingDtos.SmtpProviderConfigResponse> updateSmtpProvider(SettingDtos.UpdateSmtpProviderRequest request) {
        var entity = notificationProviderConfigRepository.findById(request.getId()).orElse(null);
        if (entity == null) {
            throw new IllegalArgumentException("未找到 SMTP 配置");
        }

        if (request.isEnabled()) {
            notificationProviderConfigRepository.findAll().forEach(item -> {
                item.setEnabled(item.getId().equals(entity.getId()));
                notificationProviderConfigRepository.save(item);
            });
        }

        entity.setProviderName(request.getProviderName());
        entity.setSmtpHost(request.getHost());
        entity.setSmtpPort(request.getPort());
        entity.setSmtpUsername(request.getUsername());
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            entity.setSmtpPassword(request.getPassword());
        }
        entity.setSenderName(request.getSenderName());
        entity.setSenderEmail(request.getSenderEmail());
        entity.setEnabled(request.isEnabled());
        notificationProviderConfigRepository.save(entity);

        return smtpProviders();
    }

    @Override
    public SettingDtos.SevenDayStatusResponse sevenDayStatus() {
        return sevenDaySyncService.status();
    }

    @Override
    public SettingDtos.SevenDaySyncResponse syncSevenDayScores(Long currentUserId, SettingDtos.SevenDaySyncRequest request) {
        return sevenDaySyncTaskService.runBlocking(currentUserId, request);
    }

    @Override
    public List<SettingDtos.OperationLogResponse> operationLogs(String feature, String status, Integer limit) {
        String normalizedFeature = blankToNull(feature);
        String normalizedStatus = blankToNull(status);
        int safeLimit = limit == null ? 50 : Math.max(1, Math.min(limit, 200));
        return operationLogRepository.findRecent(normalizedFeature, normalizedStatus, PageRequest.of(0, safeLimit)).stream()
                .map(this::toOperationLogResponse)
                .toList();
    }

    @Override
    public SettingDtos.OperationLogDetailResponse operationLog(Long id) {
        OperationLogEntity log = operationLogRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("未找到操作日志"));
        return toOperationLogDetailResponse(log);
    }

    @Override
    public SettingDtos.SevenDayQuestionScoreResponse querySevenDayQuestionScores(Long currentUserId,
                                                                                 SettingDtos.SevenDayQuestionScoreRequest request) {
        UserEntity currentUser = requiredUser(currentUserId);
        SettingDtos.SevenDayQuestionScoreRequest safeRequest = request == null
                ? new SettingDtos.SevenDayQuestionScoreRequest()
                : request;
        if (currentUser.getRoleType() == RoleType.TEACHER) {
            String teacherClassCode = resolveTeacherClassCode(currentUser);
            if (teacherClassCode.isBlank()) {
                return SettingDtos.SevenDayQuestionScoreResponse.builder()
                        .configured(true)
                        .message("老师账号未绑定管理班级，不能查询小题分")
                        .rowCount(0)
                        .rows(List.of())
                        .build();
            }
            safeRequest.setClassCode(teacherClassCode);
            safeRequest.setOrgCodes(null);
        }
        return sevenDaySyncService.queryQuestionScores(safeRequest);
    }

    @Override
    public SettingDtos.SevenDayPaperQueryResponse querySevenDayPaperImages(Long currentUserId,
                                                                           SettingDtos.SevenDayPaperQueryRequest request) {
        UserEntity currentUser = requiredUser(currentUserId);
        SettingDtos.SevenDayPaperQueryRequest safeRequest = request == null
                ? new SettingDtos.SevenDayPaperQueryRequest()
                : request;
        String classCode = normalizeOrDefault(safeRequest.getClassCode(), "");
        if (currentUser.getRoleType() == RoleType.TEACHER) {
            classCode = resolveTeacherClassCode(currentUser);
            if (classCode.isBlank()) {
                return SettingDtos.SevenDayPaperQueryResponse.builder()
                        .configured(true)
                        .message("老师账号未绑定管理班级，不能查询答题卡")
                        .imageUrls(List.of())
                        .build();
            }
        }
        String studentName = normalizeOrDefault(safeRequest.getStudentName(), "");
        if (studentName.isBlank()) {
            StudentEntity student = findStudent(classCode, studentName);
            if (student != null) {
                studentName = normalizeOrDefault(student.getStudentName(), "");
            }
        }
        if (studentName.isBlank() && normalizeOrDefault(safeRequest.getStudentCode(), "").isBlank()) {
            return SettingDtos.SevenDayPaperQueryResponse.builder()
                    .configured(true)
                    .message("请先填写姓名，或从本场小题分名单点击答题卡")
                    .studentName(studentName)
                    .classCode(classCode)
                    .km(normalizeOrDefault(safeRequest.getKm(), "语文"))
                    .imageUrls(List.of())
                    .build();
        }
        safeRequest.setClassCode(classCode);
        safeRequest.setStudentName(studentName);
        return sevenDaySyncService.queryStudentPaperImages(safeRequest);
    }

    @Override
    public List<SettingDtos.ReviewAccountResponse> reviewAccounts(Long currentUserId) {
        UserEntity currentUser = requiredUser(currentUserId);
        List<ReviewAccountEntity> accounts = currentUser.getRoleType() == RoleType.ADMIN
                ? reviewAccountRepository.findAll().stream()
                .sorted(Comparator.comparing(ReviewAccountEntity::getUpdatedAt).reversed())
                .toList()
                : reviewAccountRepository.findByOwnerUserIdOrderByUpdatedAtDesc(currentUserId);
        return toReviewAccountResponses(accounts);
    }

    @Override
    public List<SettingDtos.ReviewAccountResponse> saveReviewAccount(Long currentUserId, SettingDtos.SaveReviewAccountRequest request) {
        UserEntity currentUser = requiredUser(currentUserId);
        if (request == null) {
            throw new IllegalArgumentException("请填写阅卷账号信息");
        }
        if (normalizeOrDefault(request.getLoginName(), "").isBlank()) {
            throw new IllegalArgumentException("请填写七天阅卷登录账号");
        }
        boolean hasPassword = !normalizeOrDefault(request.getPassword(), "").isBlank();
        if (request.getId() == null && !hasPassword) {
            throw new IllegalArgumentException("新增阅卷账号时请填写登录密码");
        }
        ReviewAccountEntity entity = request.getId() == null
                ? new ReviewAccountEntity()
                : reviewAccountRepository.findById(request.getId()).orElseThrow(() -> new IllegalArgumentException("未找到阅卷账号"));
        if (entity.getId() != null && currentUser.getRoleType() != RoleType.ADMIN && !entity.getOwnerUserId().equals(currentUserId)) {
            throw new IllegalArgumentException("无权修改该阅卷账号");
        }

        Long ownerUserId = currentUser.getRoleType() == RoleType.ADMIN && request.getOwnerUserId() != null
                ? request.getOwnerUserId()
                : currentUserId;
        requiredUser(ownerUserId);
        entity.setOwnerUserId(ownerUserId);
        entity.setProviderCode(normalizeOrDefault(request.getProviderCode(), "SEPTNET_REVIEW"));
        entity.setAccountName(normalizeOrDefault(request.getAccountName(), normalizeOrDefault(request.getLoginName(), "未命名阅卷账号")));
        entity.setLoginName(normalizeOrDefault(request.getLoginName(), ""));
        entity.setBaseUrl(normalizeOrDefault(request.getBaseUrl(), "https://yj.7net.cc"));
        entity.setTenantCode(blankToNull(request.getTenantCode()));
        entity.setTenantName(blankToNull(request.getTenantName()));
        if (request.getCookieText() != null && !request.getCookieText().isBlank()) {
            entity.setCookieText(request.getCookieText().trim());
        }
        entity.setEnabled(request.isEnabled());
        entity.setNotes(blankToNull(request.getNotes()));
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            entity.setEncryptedPassword(credentialCipherService.encrypt(request.getPassword().trim()));
        }
        reviewAccountRepository.save(entity);
        return reviewAccounts(currentUserId);
    }

    @Override
    public AiReviewDtos.ReviewInitResponse initAiReview(Long currentUserId, AiReviewDtos.ReviewInitRequest request) {
        ReviewAccountEntity account = requiredReviewAccount(currentUserId, request == null ? null : request.getReviewAccountId());
        return sevenDayReviewService.init(account, request);
    }

    @Override
    public AiReviewDtos.ReviewDiscoveryResponse discoverAiReview(Long currentUserId, AiReviewDtos.ReviewDiscoveryRequest request) {
        ReviewAccountEntity account = requiredReviewAccount(currentUserId, request == null ? null : request.getReviewAccountId());
        AiReviewDtos.ReviewDiscoveryResponse response = sevenDayReviewService.discover(account, request);
        if (response.isConfigured()) {
            ReviewAccountEntity latest = reviewAccountRepository.findById(account.getId()).orElse(account);
            if (response.getSuggestedContext() != null) {
                latest.setBaseUrl(normalizeOrDefault(response.getSuggestedContext().getBaseUrl(), latest.getBaseUrl()));
            }
            response.getIdentities().stream()
                    .filter(AiReviewDtos.ReviewIdentityOption::isSelected)
                    .findFirst()
                    .ifPresent(identity -> {
                        latest.setTenantCode(blankToNull(identity.getCode()));
                        latest.setTenantName(blankToNull(identity.getName()));
                    });
            reviewAccountRepository.save(latest);
        }
        return response;
    }

    @Override
    public AiReviewDtos.ScoreSuggestionResponse suggestAiReviewScore(Long currentUserId, AiReviewDtos.ScoreSuggestionRequest request) {
        ReviewAccountEntity account = requiredReviewAccount(currentUserId, request == null ? null : request.getReviewAccountId());
        return sevenDayReviewService.suggestScore(account, request);
    }

    @Override
    public AiReviewDtos.SubmitScoreResponse submitAiReviewScore(Long currentUserId, AiReviewDtos.SubmitScoreRequest request) {
        ReviewAccountEntity account = requiredReviewAccount(currentUserId, request == null ? null : request.getReviewAccountId());
        return sevenDayReviewService.submitScore(account, request);
    }

    @Override
    public SettingDtos.AiReviewConfigResponse aiReviewConfig() {
        return toAiReviewConfigResponse(ensureTextAiConfig());
    }

    @Override
    public SettingDtos.AiReviewConfigResponse updateAiReviewConfig(SettingDtos.UpdateAiReviewConfigRequest request) {
        String providerCode = normalizeOrDefault(request.getProviderCode(), aiReviewProperties.getProviderCode());
        AiReviewConfigEntity entity = aiReviewConfigRepository.findByProviderCode(providerCode)
                .orElseGet(AiReviewConfigEntity::new);
        boolean vision = VISION_PROVIDER_CODE.equals(providerCode);
        entity.setProviderCode(providerCode);
        entity.setProviderName(normalizeOrDefault(request.getProviderName(), vision ? aiReviewProperties.getVisionProviderName() : aiReviewProperties.getProviderName()));
        entity.setApiBaseUrl(normalizeOrDefault(request.getApiBaseUrl(), vision ? aiReviewProperties.getVisionApiBaseUrl() : aiReviewProperties.getApiBaseUrl()));
        entity.setModelName(normalizeOrDefault(request.getModelName(), vision ? aiReviewProperties.getVisionModelName() : aiReviewProperties.getModelName()));
        entity.setEnabled(request.isEnabled());
        if (request.getApiKey() != null && !request.getApiKey().isBlank()) {
            entity.setApiKeyCiphertext(credentialCipherService.encrypt(request.getApiKey().trim()));
        } else if (entity.getApiKeyCiphertext() == null) {
            entity.setApiKeyCiphertext("");
        }
        aiReviewConfigRepository.save(entity);
        return toAiReviewConfigResponse(entity);
    }

    @Override
    public SettingDtos.AiProviderConfigsResponse aiProviderConfigs() {
        return SettingDtos.AiProviderConfigsResponse.builder()
                .text(toAiReviewConfigResponse(ensureTextAiConfig()))
                .vision(toAiReviewConfigResponse(ensureVisionAiConfig()))
                .build();
    }

    @Override
    public List<SettingDtos.AiReviewTaskResponse> aiReviewTasks(Long currentUserId) {
        UserEntity currentUser = requiredUser(currentUserId);
        List<AiReviewTaskEntity> tasks = currentUser.getRoleType() == RoleType.ADMIN
                ? aiReviewTaskRepository.findAll().stream()
                .sorted(Comparator.comparing(AiReviewTaskEntity::getUpdatedAt).reversed())
                .toList()
                : aiReviewTaskRepository.findByCreatedByUserIdOrderByUpdatedAtDesc(currentUserId);
        return tasks.stream()
                .map(this::toAiReviewTaskResponse)
                .toList();
    }

    @Override
    public List<SettingDtos.AiReviewTaskResponse> createAiReviewTask(Long currentUserId, SettingDtos.CreateAiReviewTaskRequest request) {
        UserEntity currentUser = requiredUser(currentUserId);
        ReviewAccountEntity reviewAccount = reviewAccountRepository.findById(request.getReviewAccountId())
                .orElseThrow(() -> new IllegalArgumentException("未找到阅卷账号"));
        if (currentUser.getRoleType() != RoleType.ADMIN && !reviewAccount.getOwnerUserId().equals(currentUserId)) {
            throw new IllegalArgumentException("无权使用该阅卷账号");
        }

        AiReviewTaskEntity task = new AiReviewTaskEntity();
        task.setReviewAccountId(reviewAccount.getId());
        task.setCreatedByUserId(currentUserId);
        task.setExamGuid(normalizeOrDefault(request.getExamGuid(), ""));
        task.setExamName(normalizeOrDefault(request.getExamName(), ""));
        task.setSubjectName(normalizeOrDefault(request.getSubjectName(), ""));
        task.setTaskCode(blankToNull(request.getTaskCode()));
        task.setTeacherGuid(blankToNull(request.getTeacherGuid()));
        task.setMode(request.getMode() == null ? AiReviewTaskMode.MANUAL_AI : request.getMode());
        task.setReviewUrl(blankToNull(request.getReviewUrl()));
        task.setYjType(normalizeOrDefault(request.getYjType(), "yj"));
        task.setReviewMode(request.getReviewMode() == null ? 0 : Math.max(request.getReviewMode(), 0));
        task.setDirection(normalizeOrDefault(request.getDirection(), "1"));
        task.setCurrentViewIndex(request.getViewIndex() == null ? 0 : Math.max(request.getViewIndex(), 0));
        task.setMaxScripts(request.getMaxScripts() == null ? 0 : Math.max(request.getMaxScripts(), 0));
        task.setRubricText(blankToNull(request.getRubricText()));
        task.setStatus(AiReviewTaskStatus.PENDING);
        task.setTotalScripts(request.getTotalScripts() == null ? 0 : Math.max(request.getTotalScripts(), 0));
        task.setTotalScore(java.math.BigDecimal.ZERO);
        task.setLastMessage("任务已创建，等待启动");
        aiReviewTaskRepository.save(task);
        return aiReviewTasks(currentUserId);
    }

    @Override
    public SettingDtos.AiReviewTaskDetailResponse aiReviewTask(Long currentUserId, Long taskId) {
        AiReviewTaskEntity task = requiredTask(currentUserId, taskId);
        return toTaskDetailResponse(task);
    }

    @Override
    public SettingDtos.AiReviewTaskDetailResponse startAiReviewTask(Long currentUserId, AiReviewDtos.CreateTaskRequest request) {
        UserEntity currentUser = requiredUser(currentUserId);
        if (request == null) {
            throw new IllegalArgumentException("请填写自动阅卷任务信息");
        }
        ReviewAccountEntity reviewAccount = requiredReviewAccount(currentUserId, request.getReviewAccountId());
        AiReviewTaskEntity task = new AiReviewTaskEntity();
        task.setReviewAccountId(reviewAccount.getId());
        task.setCreatedByUserId(currentUserId);
        task.setExamGuid(normalizeOrDefault(request.getExamGuid(), ""));
        task.setExamName(normalizeOrDefault(request.getExamName(), ""));
        task.setSubjectName(normalizeOrDefault(request.getKm(), ""));
        task.setTaskCode(blankToNull(request.getTh()));
        task.setTeacherGuid(blankToNull(request.getTeacherGuid()));
        task.setMode(request.getMode() == null ? AiReviewTaskMode.AUTO_AI : request.getMode());
        task.setReviewUrl(blankToNull(request.getReviewUrl()));
        task.setYjType(normalizeOrDefault(request.getYjType(), "yj"));
        task.setReviewMode(request.getReviewMode() == null ? 0 : Math.max(request.getReviewMode(), 0));
        task.setDirection(normalizeOrDefault(request.getDirection(), "1"));
        task.setCurrentViewIndex(request.getViewIndex() == null ? 0 : Math.max(request.getViewIndex(), 0));
        task.setMaxScripts(request.getMaxScripts() == null ? 0 : Math.max(request.getMaxScripts(), 0));
        task.setRubricText(blankToNull(request.getRubricText()));
        task.setStatus(AiReviewTaskStatus.RUNNING);
        task.setTotalScripts(0);
        task.setProcessedScripts(0);
        task.setFailedScripts(0);
        task.setTotalScore(java.math.BigDecimal.ZERO);
        task.setLastMessage("自动阅卷已启动");
        task.setStartedAt(java.time.LocalDateTime.now());
        aiReviewTaskRepository.save(task);
        appendTaskLog(task.getId(), "INFO", "自动阅卷已启动", task.getCurrentViewIndex(), null, null);
        aiReviewTaskRunnerService.startAutoTask(task.getId());
        return toTaskDetailResponse(task);
    }

    @Override
    public SettingDtos.SiteContentResponse siteContent() {
        SettingDtos.SiteContentResponse response = siteContentSettingRepository.findTopByOrderByIdAsc()
                .map(this::toSiteContentResponse)
                .orElseGet(this::defaultSiteContent);
        var urls = siteAssetService.urls();
        response.setLogoUrl(urls.get("logo"));
        response.setWatermarkUrl(urls.get("watermark"));
        return response;
    }

    @Override
    public SettingDtos.SiteContentResponse updateSiteContent(SettingDtos.UpdateSiteContentRequest request) {
        SiteContentSettingEntity entity = siteContentSettingRepository.findTopByOrderByIdAsc()
                .orElseGet(SiteContentSettingEntity::new);
        entity.setBrandNameZh(normalizeOrDefault(request.getBrandNameZh(), "付尚未来"));
        entity.setBrandNameEn(normalizeOrDefault(request.getBrandNameEn(), "FUTSU"));
        entity.setSidebarSubtitle(normalizeOrDefault(request.getSidebarSubtitle(), "付尚未来成绩分析平台"));
        entity.setLoginEyebrow(normalizeOrDefault(request.getLoginEyebrow(), "FUTSU Studio"));
        entity.setLoginTitle(normalizeOrDefault(request.getLoginTitle(), "付尚未来成绩分析与通知入口"));
        entity.setLoginDescription(normalizeOrDefault(request.getLoginDescription(), "围绕成绩、分组、通知与家校触达打造统一入口，支持管理员、主任、老师、学生、家长五类角色。"));
        entity.setDashboardEyebrow(normalizeOrDefault(request.getDashboardEyebrow(), "FUTSU OS"));
        entity.setDashboardTitle(normalizeOrDefault(request.getDashboardTitle(), "付尚未来成绩中台"));
        entity.setDashboardDescription(normalizeOrDefault(request.getDashboardDescription(), "连接老师决策、学生成长与家校触达，让成绩分析、分组协同和通知能力统一落地。"));
        entity.setOverviewTitle(normalizeOrDefault(request.getOverviewTitle(), "平台基线"));
        entity.setOverviewDescription(normalizeOrDefault(request.getOverviewDescription(), "先把账号、成绩、通知和同步链路拉齐，后面才能稳定接小程序、短信和更多学校数据。"));
        entity.setAuthTitle(normalizeOrDefault(request.getAuthTitle(), "角色与权限"));
        entity.setAuthDescription(normalizeOrDefault(request.getAuthDescription(), "管理员负责全局配置，主任可查看全年级成绩，老师管理班级与小组，学生和家长只看与自己相关的数据。"));
        entity.setNotifyTitle(normalizeOrDefault(request.getNotifyTitle(), "通知通道"));
        entity.setNotifyDescription(normalizeOrDefault(request.getNotifyDescription(), "网页内切换腾讯云 SMTP / 阿里云 SMTP，并为短信、小程序订阅消息留扩展位。"));
        entity.setMiniappTitle(normalizeOrDefault(request.getMiniappTitle(), "FUTSU 小程序"));
        entity.setMiniappDescription(normalizeOrDefault(request.getMiniappDescription(), "登录后按角色自动查看数据，同一个班级也可以绑定多位老师账号。"));
        siteContentSettingRepository.save(entity);
        return siteContent();
    }

    private SettingDtos.OperationLogResponse toOperationLogResponse(OperationLogEntity log) {
        return SettingDtos.OperationLogResponse.builder()
                .id(log.getId())
                .operatorUserId(log.getOperatorUserId())
                .operatorUsername(log.getOperatorUsername())
                .operatorDisplayName(log.getOperatorDisplayName())
                .feature(log.getFeature())
                .action(log.getAction())
                .status(log.getStatus())
                .requestSummary(log.getRequestSummary())
                .resultSummary(log.getResultSummary())
                .errorMessage(log.getErrorMessage())
                .durationMs(log.getDurationMs())
                .createdAt(log.getCreatedAt())
                .updatedAt(log.getUpdatedAt())
                .build();
    }

    private SettingDtos.OperationLogDetailResponse toOperationLogDetailResponse(OperationLogEntity log) {
        return SettingDtos.OperationLogDetailResponse.builder()
                .id(log.getId())
                .operatorUserId(log.getOperatorUserId())
                .operatorUsername(log.getOperatorUsername())
                .operatorDisplayName(log.getOperatorDisplayName())
                .feature(log.getFeature())
                .action(log.getAction())
                .status(log.getStatus())
                .requestSummary(log.getRequestSummary())
                .resultSummary(log.getResultSummary())
                .rawLog(log.getRawLog())
                .errorMessage(log.getErrorMessage())
                .durationMs(log.getDurationMs())
                .createdAt(log.getCreatedAt())
                .updatedAt(log.getUpdatedAt())
                .build();
    }

    private SettingDtos.SmtpProviderConfigResponse toResponse(top.itfswl.sevendg.entity.NotificationProviderConfigEntity entity) {
        return SettingDtos.SmtpProviderConfigResponse.builder()
                .id(entity.getId())
                .providerType(entity.toProviderType())
                .providerName(entity.getProviderName())
                .host(entity.getSmtpHost())
                .port(entity.getSmtpPort())
                .username(entity.getSmtpUsername())
                .password(entity.getSmtpPassword())
                .senderName(entity.getSenderName())
                .senderEmail(entity.getSenderEmail())
                .enabled(entity.isEnabled())
                .build();
    }

    private StudentEntity findStudent(String classCode, String studentName) {
        String normalizedName = normalizeOrDefault(studentName, "");
        if (normalizedName.isBlank()) {
            return null;
        }
        List<StudentEntity> candidates = classCode.isBlank()
                ? studentRepository.findAll()
                : studentRepository.findByClassCode(classCode);
        return candidates.stream()
                .filter(item -> normalizedName.equals(normalizeOrDefault(item.getStudentName(), "")))
                .findFirst()
                .orElseGet(() -> candidates.stream()
                        .filter(item -> normalizeOrDefault(item.getStudentName(), "").contains(normalizedName))
                        .findFirst()
                        .orElse(null));
    }

    private List<SettingDtos.ReviewAccountResponse> toReviewAccountResponses(List<ReviewAccountEntity> entities) {
        List<SettingDtos.ReviewAccountResponse> responses = new ArrayList<>();
        for (ReviewAccountEntity entity : entities) {
            responses.add(SettingDtos.ReviewAccountResponse.builder()
                    .id(entity.getId())
                    .ownerUserId(entity.getOwnerUserId())
                    .ownerDisplayName(userRepository.findById(entity.getOwnerUserId()).map(user -> user.getDisplayName()).orElse(""))
                    .providerCode(entity.getProviderCode())
                    .accountName(entity.getAccountName())
                    .loginName(entity.getLoginName())
                    .baseUrl(entity.getBaseUrl())
                    .tenantCode(entity.getTenantCode())
                    .tenantName(entity.getTenantName())
                    .enabled(entity.isEnabled())
                    .hasPassword(entity.getEncryptedPassword() != null && !entity.getEncryptedPassword().isBlank())
                    .hasCookie(entity.getCookieText() != null && !entity.getCookieText().isBlank())
                    .cookiePreview(maskCookieText(entity.getCookieText()))
                    .notes(entity.getNotes())
                    .build());
        }
        return responses;
    }

    private SettingDtos.AiReviewConfigResponse toAiReviewConfigResponse(AiReviewConfigEntity entity) {
        return SettingDtos.AiReviewConfigResponse.builder()
                .id(entity.getId())
                .providerCode(entity.getProviderCode())
                .providerName(entity.getProviderName())
                .apiBaseUrl(entity.getApiBaseUrl())
                .modelName(entity.getModelName())
                .enabled(entity.isEnabled())
                .hasApiKey(entity.getApiKeyCiphertext() != null && !entity.getApiKeyCiphertext().isBlank())
                .build();
    }

    private AiReviewConfigEntity ensureTextAiConfig() {
        return aiReviewConfigRepository.findByProviderCode(aiReviewProperties.getProviderCode())
                .orElseGet(() -> {
                    AiReviewConfigEntity draft = new AiReviewConfigEntity();
                    draft.setProviderCode(aiReviewProperties.getProviderCode());
                    draft.setProviderName(aiReviewProperties.getProviderName());
                    draft.setApiBaseUrl(aiReviewProperties.getApiBaseUrl());
                    draft.setModelName(aiReviewProperties.getModelName());
                    draft.setApiKeyCiphertext(aiReviewProperties.getApiKey().isBlank() ? "" : credentialCipherService.encrypt(aiReviewProperties.getApiKey()));
                    draft.setEnabled(!aiReviewProperties.getApiKey().isBlank());
                    return aiReviewConfigRepository.save(draft);
                });
    }

    private AiReviewConfigEntity ensureVisionAiConfig() {
        return aiReviewConfigRepository.findByProviderCode(VISION_PROVIDER_CODE)
                .orElseGet(() -> {
                    AiReviewConfigEntity draft = new AiReviewConfigEntity();
                    draft.setProviderCode(VISION_PROVIDER_CODE);
                    draft.setProviderName(aiReviewProperties.getVisionProviderName());
                    draft.setApiBaseUrl(aiReviewProperties.getVisionApiBaseUrl());
                    draft.setModelName(aiReviewProperties.getVisionModelName());
                    draft.setApiKeyCiphertext(aiReviewProperties.getVisionApiKey().isBlank() ? "" : credentialCipherService.encrypt(aiReviewProperties.getVisionApiKey()));
                    draft.setEnabled(!aiReviewProperties.getVisionApiKey().isBlank());
                    return aiReviewConfigRepository.save(draft);
                });
    }

    private SettingDtos.AiReviewTaskResponse toAiReviewTaskResponse(AiReviewTaskEntity task) {
        String reviewAccountName = reviewAccountRepository.findById(task.getReviewAccountId())
                .map(ReviewAccountEntity::getAccountName)
                .orElse("");
        return SettingDtos.AiReviewTaskResponse.builder()
                .id(task.getId())
                .mode(task.getMode())
                .reviewAccountId(task.getReviewAccountId())
                .reviewAccountName(reviewAccountName)
                .examGuid(task.getExamGuid())
                .examName(task.getExamName())
                .subjectName(task.getSubjectName())
                .taskCode(task.getTaskCode())
                .teacherGuid(task.getTeacherGuid())
                .reviewUrl(task.getReviewUrl())
                .yjType(task.getYjType())
                .reviewMode(task.getReviewMode())
                .direction(task.getDirection())
                .currentViewIndex(task.getCurrentViewIndex())
                .maxScripts(task.getMaxScripts())
                .status(task.getStatus())
                .totalScripts(task.getTotalScripts())
                .processedScripts(task.getProcessedScripts())
                .failedScripts(task.getFailedScripts())
                .totalScore(task.getTotalScore())
                .lastMessage(task.getLastMessage())
                .build();
    }

    private SettingDtos.AiReviewTaskDetailResponse toTaskDetailResponse(AiReviewTaskEntity task) {
        List<SettingDtos.AiReviewTaskLogResponse> logs = aiReviewTaskLogRepository.findByAiReviewTaskIdOrderByCreatedAtAsc(task.getId()).stream()
                .map(this::toTaskLogResponse)
                .toList();
        return SettingDtos.AiReviewTaskDetailResponse.builder()
                .task(toAiReviewTaskResponse(task))
                .logs(logs)
                .build();
    }

    private SettingDtos.AiReviewTaskLogResponse toTaskLogResponse(AiReviewTaskLogEntity log) {
        return SettingDtos.AiReviewTaskLogResponse.builder()
                .id(log.getId())
                .level(log.getLevel())
                .message(log.getMessage())
                .viewIndex(log.getViewIndex())
                .regionGuid(log.getRegionGuid())
                .score(log.getScore())
                .createdAt(log.getCreatedAt() == null ? "" : log.getCreatedAt().toString())
                .build();
    }

    private void appendTaskLog(Long taskId, String level, String message, Integer viewIndex, String regionGuid, java.math.BigDecimal score) {
        AiReviewTaskLogEntity log = new AiReviewTaskLogEntity();
        log.setAiReviewTaskId(taskId);
        log.setLevel(normalizeOrDefault(level, "INFO"));
        log.setMessage(normalizeOrDefault(message, ""));
        log.setViewIndex(viewIndex);
        log.setRegionGuid(blankToNull(regionGuid));
        log.setScore(score);
        aiReviewTaskLogRepository.save(log);
    }

    private AiReviewTaskEntity requiredTask(Long currentUserId, Long taskId) {
        UserEntity currentUser = requiredUser(currentUserId);
        AiReviewTaskEntity task = aiReviewTaskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("未找到阅卷任务"));
        if (currentUser.getRoleType() != RoleType.ADMIN && !task.getCreatedByUserId().equals(currentUserId)) {
            throw new IllegalArgumentException("无权查看该阅卷任务");
        }
        return task;
    }

    private SettingDtos.SiteContentResponse toSiteContentResponse(SiteContentSettingEntity entity) {
        return SettingDtos.SiteContentResponse.builder()
                .brandNameZh(normalizeOrDefault(entity.getBrandNameZh(), "付尚未来"))
                .brandNameEn(normalizeOrDefault(entity.getBrandNameEn(), "FUTSU"))
                .sidebarSubtitle(normalizeOrDefault(entity.getSidebarSubtitle(), "付尚未来成绩分析平台"))
                .loginEyebrow(normalizeOrDefault(entity.getLoginEyebrow(), "FUTSU Studio"))
                .loginTitle(normalizeOrDefault(entity.getLoginTitle(), "付尚未来成绩分析与通知入口"))
                .loginDescription(normalizeOrDefault(entity.getLoginDescription(), "围绕成绩、分组、通知与家校触达打造统一入口，支持管理员、主任、老师、学生、家长五类角色。"))
                .dashboardEyebrow(normalizeOrDefault(entity.getDashboardEyebrow(), "FUTSU OS"))
                .dashboardTitle(normalizeOrDefault(entity.getDashboardTitle(), "付尚未来成绩中台"))
                .dashboardDescription(normalizeOrDefault(entity.getDashboardDescription(), "连接老师决策、学生成长与家校触达，让成绩分析、分组协同和通知能力统一落地。"))
                .overviewTitle(normalizeOrDefault(entity.getOverviewTitle(), "平台基线"))
                .overviewDescription(normalizeOrDefault(entity.getOverviewDescription(), "先把账号、成绩、通知和同步链路拉齐，后面才能稳定接小程序、短信和更多学校数据。"))
                .authTitle(normalizeOrDefault(entity.getAuthTitle(), "角色与权限"))
                .authDescription(normalizeOrDefault(entity.getAuthDescription(), "管理员负责全局配置，主任可查看全年级成绩，老师管理班级与小组，学生和家长只看与自己相关的数据。"))
                .notifyTitle(normalizeOrDefault(entity.getNotifyTitle(), "通知通道"))
                .notifyDescription(normalizeOrDefault(entity.getNotifyDescription(), "网页内切换腾讯云 SMTP / 阿里云 SMTP，并为短信、小程序订阅消息留扩展位。"))
                .miniappTitle(normalizeOrDefault(entity.getMiniappTitle(), "FUTSU 小程序"))
                .miniappDescription(normalizeOrDefault(entity.getMiniappDescription(), "登录后按角色自动查看数据，同一个班级也可以绑定多位老师账号。"))
                .build();
    }

    private SettingDtos.SiteContentResponse defaultSiteContent() {
        return SettingDtos.SiteContentResponse.builder()
                .brandNameZh("付尚未来")
                .brandNameEn("FUTSU")
                .sidebarSubtitle("付尚未来成绩分析平台")
                .loginEyebrow("FUTSU Studio")
                .loginTitle("付尚未来成绩分析与通知入口")
                .loginDescription("围绕成绩、分组、通知与家校触达打造统一入口，支持管理员、主任、老师、学生、家长五类角色。")
                .dashboardEyebrow("FUTSU OS")
                .dashboardTitle("付尚未来成绩中台")
                .dashboardDescription("连接老师决策、学生成长与家校触达，让成绩分析、分组协同和通知能力统一落地。")
                .overviewTitle("平台基线")
                .overviewDescription("先把账号、成绩、通知和同步链路拉齐，后面才能稳定接小程序、短信和更多学校数据。")
                .authTitle("角色与权限")
                .authDescription("管理员负责全局配置，主任可查看全年级成绩，老师管理班级与小组，学生和家长只看与自己相关的数据。")
                .notifyTitle("通知通道")
                .notifyDescription("网页内切换腾讯云 SMTP / 阿里云 SMTP，并为短信、小程序订阅消息留扩展位。")
                .miniappTitle("FUTSU 小程序")
                .miniappDescription("登录后按角色自动查看数据，同一个班级也可以绑定多位老师账号。")
                .build();
    }

    private String normalizeOrDefault(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String maskCookieText(String value) {
        String normalized = normalizeOrDefault(value, "");
        if (normalized.isBlank()) {
            return "";
        }
        if (normalized.length() <= 18) {
            return normalized;
        }
        return normalized.substring(0, 12) + "..." + normalized.substring(normalized.length() - 6);
    }

    private UserEntity requiredUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
    }

    private ReviewAccountEntity requiredReviewAccount(Long currentUserId, Long reviewAccountId) {
        UserEntity currentUser = requiredUser(currentUserId);
        if (reviewAccountId == null) {
            throw new IllegalArgumentException("请选择七天阅卷账号");
        }
        ReviewAccountEntity account = reviewAccountRepository.findById(reviewAccountId)
                .orElseThrow(() -> new IllegalArgumentException("未找到阅卷账号"));
        if (!account.isEnabled()) {
            throw new IllegalArgumentException("该阅卷账号已停用");
        }
        if (currentUser.getRoleType() != RoleType.ADMIN && !account.getOwnerUserId().equals(currentUserId)) {
            throw new IllegalArgumentException("无权使用该阅卷账号");
        }
        return account;
    }

    private String resolveTeacherClassCode(UserEntity user) {
        if (user.getManagedClassRoomId() == null) {
            return "";
        }
        return sevenDaySyncService.localClassCodeById(user.getManagedClassRoomId())
                .orElse("");
    }
}
