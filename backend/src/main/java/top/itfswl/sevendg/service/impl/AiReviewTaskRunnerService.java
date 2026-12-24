package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.dto.AiReviewDtos;
import top.itfswl.sevendg.entity.AiReviewResultEntity;
import top.itfswl.sevendg.entity.AiReviewTaskEntity;
import top.itfswl.sevendg.entity.AiReviewTaskLogEntity;
import top.itfswl.sevendg.entity.ReviewAccountEntity;
import top.itfswl.sevendg.enums.AiReviewTaskStatus;
import top.itfswl.sevendg.repository.AiReviewResultRepository;
import top.itfswl.sevendg.repository.AiReviewTaskLogRepository;
import top.itfswl.sevendg.repository.AiReviewTaskRepository;
import top.itfswl.sevendg.repository.ReviewAccountRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AiReviewTaskRunnerService {

    private final AiReviewTaskRepository aiReviewTaskRepository;
    private final AiReviewResultRepository aiReviewResultRepository;
    private final AiReviewTaskLogRepository aiReviewTaskLogRepository;
    private final ReviewAccountRepository reviewAccountRepository;
    private final SevenDayReviewService sevenDayReviewService;
    private final ObjectMapper objectMapper;

    @Async
    public void startAutoTask(Long taskId) {
        runAutoTask(taskId);
    }

    private void runAutoTask(Long taskId) {
        AiReviewTaskEntity task = aiReviewTaskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        try {
            ReviewAccountEntity account = reviewAccountRepository.findById(task.getReviewAccountId())
                    .orElseThrow(() -> new IllegalArgumentException("未找到阅卷账号"));
            int attempted = 0;
            int plannedLimit = task.getMaxScripts() == null ? 0 : Math.max(task.getMaxScripts(), 0);
            boolean unlimitedByUser = plannedLimit <= 0;
            task.setStatus(AiReviewTaskStatus.RUNNING);
            task.setStartedAt(task.getStartedAt() == null ? LocalDateTime.now() : task.getStartedAt());
            task.setLastMessage("正在拉取七天阅卷数据");
            aiReviewTaskRepository.save(task);

            while (plannedLimit <= 0 || attempted < plannedLimit) {
                task = aiReviewTaskRepository.findById(taskId).orElseThrow(() -> new IllegalArgumentException("未找到阅卷任务"));
                int viewIndex = task.getCurrentViewIndex() == null ? 0 : Math.max(task.getCurrentViewIndex(), 0);
                appendLog(taskId, "INFO", "开始拉取第 " + (viewIndex + 1) + " 份答卷", viewIndex, null, null);
                AiReviewDtos.ReviewInitResponse init = sevenDayReviewService.init(account, initRequest(task, viewIndex));
                if (!init.isConfigured() || init.getData() == null || init.getData().getScripts() == null) {
                    if (plannedLimit <= 0) {
                        failTask(task, "七天阅卷初始化失败: " + compact(init.getMessage()), viewIndex);
                        return;
                    }
                    markFailedAndMoveNext(task, viewIndex, "七天拉卷失败，已跳过: " + compact(init.getMessage()), null);
                    attempted++;
                    continue;
                }

                AiReviewDtos.ReviewContext context = init.getContext();
                AiReviewDtos.ReviewConfig config = init.getConfig();
                task = refreshTaskFromContext(task, context, config, plannedLimit);
                if (plannedLimit <= 0) {
                    int configTotal = task.getTotalScripts() == null || task.getTotalScripts() <= 0 ? 1 : task.getTotalScripts();
                    plannedLimit = unlimitedByUser ? configTotal : 1;
                }
                if (init.getData().getScripts().isEmpty()) {
                    completeTask(task, "七天没有返回更多待评答卷");
                    return;
                }

                AiReviewDtos.ReviewScript script = init.getData().getScripts().get(0);
                if (script.isMarked()) {
                    markSkipped(task, viewIndex, script, "该答卷七天已显示为已评，自动跳过");
                    attempted++;
                    continue;
                }

                AiReviewDtos.ScoreSuggestionResponse suggestion = sevenDayReviewService.suggestScore(account, scoreRequest(task, context, script));
                if (suggestion.getSuggestedScore() == null) {
                    markFailedAndMoveNext(task, viewIndex, "AI 未返回建议分，已跳过: " + compact(suggestion.getMessage()), script);
                    attempted++;
                    continue;
                }

                BigDecimal finalScore = clampScore(suggestion.getSuggestedScore(), config);
                AiReviewDtos.SubmitScoreResponse submit = sevenDayReviewService.submitScore(account, submitRequest(task, context, script, finalScore, suggestion));
                saveResult(task, viewIndex, script, suggestion, submit, finalScore);
                if (submit.isSuccess()) {
                    markSuccessAndMoveNext(task, viewIndex, script, finalScore, submit.getMessage());
                } else {
                    markFailedAndMoveNext(task, viewIndex, "提交七天失败: " + compact(submit.getMessage()), script);
                }
                attempted++;
            }

            task = aiReviewTaskRepository.findById(taskId).orElseThrow(() -> new IllegalArgumentException("未找到阅卷任务"));
            completeTask(task, "自动阅卷已完成，共成功 " + task.getProcessedScripts() + " 份，失败 " + task.getFailedScripts() + " 份");
        } catch (Exception ex) {
            AiReviewTaskEntity latest = aiReviewTaskRepository.findById(taskId).orElse(null);
            if (latest != null) {
                failTask(latest, "自动阅卷异常: " + compact(ex.getMessage()), latest.getCurrentViewIndex());
            }
        }
    }

    private AiReviewDtos.ReviewInitRequest initRequest(AiReviewTaskEntity task, int viewIndex) {
        AiReviewDtos.ReviewInitRequest request = new AiReviewDtos.ReviewInitRequest();
        request.setReviewAccountId(task.getReviewAccountId());
        request.setReviewUrl(task.getReviewUrl());
        request.setYjType(task.getYjType());
        request.setTeacherGuid(task.getTeacherGuid());
        request.setKm(task.getSubjectName());
        request.setTh(task.getTaskCode());
        request.setReviewMode(task.getReviewMode());
        request.setDirection(task.getDirection());
        request.setViewIndex(viewIndex);
        return request;
    }

    private AiReviewDtos.ScoreSuggestionRequest scoreRequest(AiReviewTaskEntity task,
                                                             AiReviewDtos.ReviewContext context,
                                                             AiReviewDtos.ReviewScript script) {
        AiReviewDtos.ScoreSuggestionRequest request = new AiReviewDtos.ScoreSuggestionRequest();
        request.setReviewAccountId(task.getReviewAccountId());
        request.setReviewUrl(context.getReviewUrl());
        request.setYjType(context.getYjType());
        request.setTeacherGuid(context.getTeacherGuid());
        request.setKm(context.getKm());
        request.setTh(context.getTh());
        request.setReviewMode(context.getReviewMode());
        request.setDirection(context.getDirection());
        request.setViewIndex(context.getViewIndex());
        request.setScript(script);
        request.setRubricText(task.getRubricText());
        return request;
    }

    private AiReviewDtos.SubmitScoreRequest submitRequest(AiReviewTaskEntity task,
                                                          AiReviewDtos.ReviewContext context,
                                                          AiReviewDtos.ReviewScript script,
                                                          BigDecimal score,
                                                          AiReviewDtos.ScoreSuggestionResponse suggestion) {
        AiReviewDtos.SubmitScoreRequest request = new AiReviewDtos.SubmitScoreRequest();
        request.setReviewAccountId(task.getReviewAccountId());
        request.setReviewUrl(context.getReviewUrl());
        request.setYjType(context.getYjType());
        request.setTeacherGuid(context.getTeacherGuid());
        request.setKm(context.getKm());
        request.setTh(context.getTh());
        request.setDirection(context.getDirection());
        request.setRegionGuid(script.getGuid());
        request.setScore(score);
        request.setRemark(firstNonBlank(suggestion.getComment(), suggestion.getRawText(), ""));
        request.setTag("");
        request.setDuration(3);
        return request;
    }

    private AiReviewTaskEntity refreshTaskFromContext(AiReviewTaskEntity task,
                                                      AiReviewDtos.ReviewContext context,
                                                      AiReviewDtos.ReviewConfig config,
                                                      int plannedLimit) {
        if (context != null) {
            task.setReviewUrl(context.getReviewUrl());
            task.setYjType(context.getYjType());
            task.setTeacherGuid(context.getTeacherGuid());
            task.setSubjectName(context.getKm());
            task.setTaskCode(context.getTh());
            task.setReviewMode(context.getReviewMode());
            task.setDirection(context.getDirection());
            task.setCurrentViewIndex(context.getViewIndex());
        }
        if (config != null) {
            if (isBlank(task.getExamName()) && !isBlank(config.getExamName())) {
                task.setExamName(config.getExamName());
            }
            Integer configTotal = config.getTotal() == null || config.getTotal() <= 0 ? config.getAll() : config.getTotal();
            if (task.getTotalScripts() == null || task.getTotalScripts() <= 0) {
                if (plannedLimit > 0 && configTotal != null && configTotal > 0) {
                    task.setTotalScripts(Math.min(plannedLimit, configTotal));
                } else if (plannedLimit > 0) {
                    task.setTotalScripts(plannedLimit);
                } else if (configTotal != null && configTotal > 0) {
                    task.setTotalScripts(configTotal);
                }
            }
        }
        if ((task.getTotalScripts() == null || task.getTotalScripts() <= 0) && plannedLimit > 0) {
            task.setTotalScripts(plannedLimit);
        }
        task.setLastMessage("已连接七天阅卷，正在处理答卷");
        return aiReviewTaskRepository.save(task);
    }

    private void saveResult(AiReviewTaskEntity task,
                            int viewIndex,
                            AiReviewDtos.ReviewScript script,
                            AiReviewDtos.ScoreSuggestionResponse suggestion,
                            AiReviewDtos.SubmitScoreResponse submit,
                            BigDecimal finalScore) {
        AiReviewResultEntity result = new AiReviewResultEntity();
        result.setAiReviewTaskId(task.getId());
        result.setRegionGuid(script.getGuid());
        result.setResponseGuid(script.getResponseGuid());
        result.setScriptId(script.getId());
        result.setViewIndex(viewIndex);
        result.setImageUrl(script.getImageUrl());
        result.setStudentName(script.getStudentName());
        result.setClassName(script.getClassName());
        result.setSuggestedScore(suggestion.getSuggestedScore());
        result.setFinalScore(submit.isSuccess() ? finalScore : null);
        result.setSubmitSuccess(submit.isSuccess());
        result.setSubmitMessage(compact(submit.getMessage()));
        result.setPlagiarismFlag(false);
        result.setReviewComment(firstNonBlank(suggestion.getComment(), suggestion.getRawText(), ""));
        result.setSourcePayloadJson(sourcePayload(viewIndex, script, suggestion, submit));
        aiReviewResultRepository.save(result);
    }

    private String sourcePayload(int viewIndex,
                                 AiReviewDtos.ReviewScript script,
                                 AiReviewDtos.ScoreSuggestionResponse suggestion,
                                 AiReviewDtos.SubmitScoreResponse submit) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("viewIndex", viewIndex);
            payload.put("script", script);
            payload.put("suggestionMessage", suggestion.getMessage());
            payload.put("suggestedScore", suggestion.getSuggestedScore());
            payload.put("submitSuccess", submit.isSuccess());
            payload.put("submitMessage", submit.getMessage());
            payload.put("submitRawText", submit.getRawText());
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private void markSuccessAndMoveNext(AiReviewTaskEntity task,
                                        int viewIndex,
                                        AiReviewDtos.ReviewScript script,
                                        BigDecimal score,
                                        String message) {
        task.setProcessedScripts((task.getProcessedScripts() == null ? 0 : task.getProcessedScripts()) + 1);
        task.setTotalScore((task.getTotalScore() == null ? BigDecimal.ZERO : task.getTotalScore()).add(score));
        task.setCurrentViewIndex(viewIndex + 1);
        task.setLastMessage("成功提交第 " + (viewIndex + 1) + " 份，得分 " + score.stripTrailingZeros().toPlainString());
        aiReviewTaskRepository.save(task);
        appendLog(task.getId(), "SUCCESS", task.getLastMessage() + "。" + compact(message), viewIndex, script.getGuid(), score);
    }

    private void markFailedAndMoveNext(AiReviewTaskEntity task,
                                       int viewIndex,
                                       String message,
                                       AiReviewDtos.ReviewScript script) {
        task.setFailedScripts((task.getFailedScripts() == null ? 0 : task.getFailedScripts()) + 1);
        task.setCurrentViewIndex(viewIndex + 1);
        task.setLastMessage(message);
        aiReviewTaskRepository.save(task);
        appendLog(task.getId(), "WARN", message, viewIndex, script == null ? null : script.getGuid(), null);
    }

    private void markSkipped(AiReviewTaskEntity task,
                             int viewIndex,
                             AiReviewDtos.ReviewScript script,
                             String message) {
        task.setCurrentViewIndex(viewIndex + 1);
        task.setLastMessage(message);
        aiReviewTaskRepository.save(task);
        appendLog(task.getId(), "INFO", message, viewIndex, script.getGuid(), null);
    }

    private void completeTask(AiReviewTaskEntity task, String message) {
        task.setStatus(AiReviewTaskStatus.COMPLETED);
        task.setFinishedAt(LocalDateTime.now());
        task.setLastMessage(message);
        aiReviewTaskRepository.save(task);
        appendLog(task.getId(), "SUCCESS", message, task.getCurrentViewIndex(), null, null);
    }

    private void failTask(AiReviewTaskEntity task, String message, Integer viewIndex) {
        task.setStatus(AiReviewTaskStatus.FAILED);
        task.setFinishedAt(LocalDateTime.now());
        task.setLastMessage(message);
        aiReviewTaskRepository.save(task);
        appendLog(task.getId(), "ERROR", message, viewIndex, null, null);
    }

    private BigDecimal clampScore(BigDecimal score, AiReviewDtos.ReviewConfig config) {
        BigDecimal value = score == null ? BigDecimal.ZERO : score;
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            value = BigDecimal.ZERO;
        }
        BigDecimal max = config == null ? null : firstNonNull(config.getMaxScore(), config.getFullScore());
        if (max != null && value.compareTo(max) > 0) {
            value = max;
        }
        return value;
    }

    private void appendLog(Long taskId, String level, String message, Integer viewIndex, String regionGuid, BigDecimal score) {
        AiReviewTaskLogEntity log = new AiReviewTaskLogEntity();
        log.setAiReviewTaskId(taskId);
        log.setLevel(isBlank(level) ? "INFO" : level.trim());
        log.setMessage(compact(message));
        log.setViewIndex(viewIndex);
        log.setRegionGuid(isBlank(regionGuid) ? null : regionGuid.trim());
        log.setScore(score);
        aiReviewTaskLogRepository.save(log);
    }

    private BigDecimal firstNonNull(BigDecimal first, BigDecimal second) {
        return first == null ? second : first;
    }

    private String firstNonBlank(String first, String second, String fallback) {
        if (!isBlank(first)) {
            return first.trim();
        }
        if (!isBlank(second)) {
            return second.trim();
        }
        return fallback;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String compact(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isBlank()) {
            return "无返回信息";
        }
        if (text.startsWith("<!DOCTYPE") || text.startsWith("<html") || text.contains("CATCDN错误页面")) {
            return "网关超时或源站异常";
        }
        return text.length() > 500 ? text.substring(0, 500) : text;
    }
}
