package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.AiReviewDtos;
import top.itfswl.sevendg.dto.SettingDtos;

import java.util.List;

public interface SettingService {

    List<SettingDtos.SmtpProviderConfigResponse> smtpProviders();

    List<SettingDtos.SmtpProviderConfigResponse> updateSmtpProvider(SettingDtos.UpdateSmtpProviderRequest request);

    SettingDtos.SevenDayStatusResponse sevenDayStatus();

    SettingDtos.SevenDaySyncResponse syncSevenDayScores(Long currentUserId, SettingDtos.SevenDaySyncRequest request);

    List<SettingDtos.OperationLogResponse> operationLogs(String feature, String status, Integer limit);

    SettingDtos.OperationLogDetailResponse operationLog(Long id);

    SettingDtos.SevenDayQuestionScoreResponse querySevenDayQuestionScores(Long currentUserId,
                                                                          SettingDtos.SevenDayQuestionScoreRequest request);

    SettingDtos.SevenDayPaperQueryResponse querySevenDayPaperImages(Long currentUserId,
                                                                    SettingDtos.SevenDayPaperQueryRequest request);

    List<SettingDtos.ReviewAccountResponse> reviewAccounts(Long currentUserId);

    List<SettingDtos.ReviewAccountResponse> saveReviewAccount(Long currentUserId, SettingDtos.SaveReviewAccountRequest request);

    AiReviewDtos.ReviewInitResponse initAiReview(Long currentUserId, AiReviewDtos.ReviewInitRequest request);

    AiReviewDtos.ReviewDiscoveryResponse discoverAiReview(Long currentUserId, AiReviewDtos.ReviewDiscoveryRequest request);

    AiReviewDtos.ScoreSuggestionResponse suggestAiReviewScore(Long currentUserId, AiReviewDtos.ScoreSuggestionRequest request);

    AiReviewDtos.SubmitScoreResponse submitAiReviewScore(Long currentUserId, AiReviewDtos.SubmitScoreRequest request);

    SettingDtos.AiReviewConfigResponse aiReviewConfig();

    SettingDtos.AiReviewConfigResponse updateAiReviewConfig(SettingDtos.UpdateAiReviewConfigRequest request);

    SettingDtos.AiProviderConfigsResponse aiProviderConfigs();

    List<SettingDtos.AiReviewTaskResponse> aiReviewTasks(Long currentUserId);

    List<SettingDtos.AiReviewTaskResponse> createAiReviewTask(Long currentUserId, SettingDtos.CreateAiReviewTaskRequest request);

    SettingDtos.AiReviewTaskDetailResponse aiReviewTask(Long currentUserId, Long taskId);

    SettingDtos.AiReviewTaskDetailResponse startAiReviewTask(Long currentUserId, AiReviewDtos.CreateTaskRequest request);

    SettingDtos.SiteContentResponse siteContent();

    SettingDtos.SiteContentResponse updateSiteContent(SettingDtos.UpdateSiteContentRequest request);
}
