package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.entity.OperationLogEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.FeaturePermission;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.OperationLogRepository;
import top.itfswl.sevendg.repository.UserRepository;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

@Service
public class SevenDaySyncTaskService {
    private static final String FEATURE = "SEVEN_DAY_SYNC";
    private final SevenDaySyncService syncService;
    private final OperationLogRepository logs;
    private final UserRepository users;
    private final ObjectMapper mapper;
    private final Executor executor;
    private final Object syncLock = new Object();
    private Long activeId;

    public SevenDaySyncTaskService(SevenDaySyncService syncService, OperationLogRepository logs,
                                  UserRepository users, ObjectMapper mapper,
                                  @Qualifier("scoreSyncExecutor") Executor executor) {
        this.syncService = syncService; this.logs = logs; this.users = users;
        this.mapper = mapper; this.executor = executor;
    }

    public SettingDtos.SevenDaySyncTaskResponse start(Long userId, SettingDtos.SevenDaySyncRequest request) {
        UserEntity user = requiredUser(userId);
        synchronized (syncLock) {
            if (activeId != null) {
                OperationLogEntity active = logs.findById(activeId).orElseThrow();
                if (userId.equals(active.getOperatorUserId())) return snapshot(active);
                throw new ResponseStatusException(HttpStatus.CONFLICT, "已有成绩同步正在运行，请稍后再试");
            }
            SettingDtos.SevenDaySyncRequest scoped = scope(user, request);
            OperationLogEntity log = createLog(user, scoped);
            activeId = log.getId();
            var response = snapshot(log);
            try {
                executor.execute(() -> run(log, scoped));
            } catch (RuntimeException ex) {
                activeId = null;
                fail(log, "同步任务启动失败，请稍后重试", 0);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "同步任务启动失败，请稍后重试", ex);
            }
            return response;
        }
    }

    public SettingDtos.SevenDaySyncResponse runBlocking(Long userId, SettingDtos.SevenDaySyncRequest request) {
        UserEntity user = requiredUser(userId);
        SettingDtos.SevenDaySyncRequest scoped = scope(user, request);
        OperationLogEntity log;
        synchronized (syncLock) {
            if (activeId != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "已有成绩同步正在运行，请查看同步进度");
            log = createLog(user, scoped);
            activeId = log.getId();
        }
        return run(log, scoped);
    }

    public SettingDtos.SevenDaySyncTaskResponse current(Long userId) {
        requiredUser(userId);
        return logs.findFirstByOperatorUserIdAndFeatureOrderByIdDesc(userId, FEATURE).map(this::snapshot).orElse(null);
    }

    public SettingDtos.SevenDaySyncTaskResponse get(Long userId, Long taskId) {
        UserEntity user = requiredUser(userId);
        OperationLogEntity log = logs.findById(taskId)
                .filter(item -> FEATURE.equals(item.getFeature()))
                .orElseThrow(() -> new IllegalArgumentException("同步任务不存在"));
        if (user.getRoleType() != RoleType.ADMIN && !userId.equals(log.getOperatorUserId())) {
            throw new AccessDeniedException("只能查看自己的同步任务");
        }
        return snapshot(log);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedTasks() {
        for (OperationLogEntity log : logs.findByFeatureAndStatus(FEATURE, "RUNNING")) {
            fail(log, "服务已重启，上次同步已中断；已写入成绩保留，请重新拉取", 0);
        }
    }

    private SettingDtos.SevenDaySyncResponse run(OperationLogEntity log, SettingDtos.SevenDaySyncRequest request) {
        long started = System.currentTimeMillis();
        StringBuilder raw = new StringBuilder();
        long[] lastSave = {0};
        try {
            requiredUser(log.getOperatorUserId());
            var result = syncService.sync(request, line -> {
                raw.append(line).append('\n');
                log.setResultSummary(line);
                if (System.currentTimeMillis() - lastSave[0] >= 1000) {
                    log.setRawLog(raw.toString());
                    log.setDurationMs(System.currentTimeMillis() - started);
                    logs.save(log);
                    lastSave[0] = System.currentTimeMillis();
                }
            });
            String message = result.getMessage() == null ? "同步未返回结果" : result.getMessage();
            log.setStatus(message.startsWith("同步失败") ? "FAILED" : !result.isConfigured() || Integer.valueOf(0).equals(result.getSyncedExamCount()) ? "SKIPPED" : "SUCCESS");
            if ("SKIPPED".equals(log.getStatus()) && result.isConfigured()) message = "未找到可同步的成绩，请查看原始日志中的考试和班级参数";
            log.setResultSummary(message + "；已同步 " + result.getSyncedExamCount() + " 场，写入/更新 " + result.getUpsertedScoreCount() + " 条成绩");
            if ("FAILED".equals(log.getStatus())) log.setErrorMessage(message);
            log.setRawLog(result.getRawLog());
            // Raw output is available through operation-logs, not duplicated in every poll response.
            String savedRawLog = result.getRawLog();
            result.setRawLog(null);
            log.setResultJson(mapper.writeValueAsString(result));
            result.setRawLog(savedRawLog);
            log.setDurationMs(System.currentTimeMillis() - started);
            logs.save(log);
            return result;
        } catch (Exception ex) {
            fail(log, "同步失败: " + ex.getMessage(), System.currentTimeMillis() - started);
            throw new IllegalStateException(log.getErrorMessage(), ex);
        } finally {
            synchronized (syncLock) { if (log.getId().equals(activeId)) activeId = null; }
        }
    }

    private void fail(OperationLogEntity log, String message, long duration) {
        log.setStatus("FAILED"); log.setErrorMessage(message); log.setResultSummary(message);
        log.setRawLog((log.getRawLog() == null ? "" : log.getRawLog() + "\n") + message);
        log.setDurationMs(duration); logs.save(log);
    }

    private UserEntity requiredUser(Long id) {
        UserEntity user = users.findById(id).orElseThrow(() -> new AccessDeniedException("账号不存在"));
        if (!user.isEnabled() || !Set.of(RoleType.ADMIN, RoleType.DIRECTOR, RoleType.TEACHER).contains(user.getRoleType())
                || !FeaturePermission.has(user.getRoleType(), user.getFeaturePermissions(), FeaturePermission.SCORE_SYNC)) {
            throw new AccessDeniedException("当前账号没有拉取成绩权限");
        }
        return user;
    }

    private SettingDtos.SevenDaySyncRequest scope(UserEntity user, SettingDtos.SevenDaySyncRequest request) {
        var source = request == null ? new SettingDtos.SevenDaySyncRequest() : request;
        var copy = new SettingDtos.SevenDaySyncRequest(source.getClassCode(), source.getRecentExamCount(), source.getIncludeUnpublished(),
                source.getIncludeQuestionScores(), source.getQuestionScoreSubjects() == null ? null : List.copyOf(source.getQuestionScoreSubjects()));
        if (user.getRoleType() == RoleType.TEACHER) {
            String code = user.getManagedClassRoomId() == null ? "" : syncService.localClassCodeById(user.getManagedClassRoomId()).orElse("");
            if (code.isBlank()) throw new IllegalArgumentException("老师账号未绑定班级，请联系管理员");
            copy.setClassCode(code);
        }
        return copy;
    }

    private OperationLogEntity createLog(UserEntity user, SettingDtos.SevenDaySyncRequest request) {
        OperationLogEntity log = new OperationLogEntity();
        log.setOperatorUserId(user.getId()); log.setOperatorUsername(user.getUsername()); log.setOperatorDisplayName(user.getDisplayName());
        log.setFeature(FEATURE); log.setAction("拉取七天成绩"); log.setStatus("RUNNING");
        log.setRequestSummary("班级=" + (request.getClassCode() == null || request.getClassCode().isBlank() ? "全部班级" : request.getClassCode())
                + "；最近考试数=" + (request.getRecentExamCount() == null ? 5 : request.getRecentExamCount())
                + "；同步小题分=" + !Boolean.FALSE.equals(request.getIncludeQuestionScores())
                + "；科目=" + (request.getQuestionScoreSubjects() == null ? "全部" : String.join(",", request.getQuestionScoreSubjects())));
        log.setResultSummary("任务已创建，正在准备连接七天网络");
        return logs.save(log);
    }

    private SettingDtos.SevenDaySyncTaskResponse snapshot(OperationLogEntity log) {
        SettingDtos.SevenDaySyncResponse result = null;
        try {
            if (log.getResultJson() != null) result = mapper.readValue(log.getResultJson(), SettingDtos.SevenDaySyncResponse.class);
        } catch (JsonProcessingException ex) { throw new IllegalStateException("同步结果读取失败，请查看原始日志", ex); }
        return SettingDtos.SevenDaySyncTaskResponse.builder().id(log.getId()).status(log.getStatus())
                .message(log.getResultSummary()).updatedAt(log.getUpdatedAt()).result(result).build();
    }
}
