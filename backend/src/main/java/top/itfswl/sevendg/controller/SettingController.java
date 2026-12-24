package top.itfswl.sevendg.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.AiReviewDtos;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.security.AuthenticatedUser;
import top.itfswl.sevendg.service.SettingService;
import top.itfswl.sevendg.service.impl.SevenDayRoutes;
import top.itfswl.sevendg.service.impl.ProxyDirectory;

import java.util.List;

@RestController
@RequestMapping("/api/settings")
@RequiredArgsConstructor
public class SettingController {

    private final SettingService settingService;
    private final SevenDayRoutes routes;
    private final ProxyDirectory directory;
    private final top.itfswl.sevendg.service.impl.SevenDaySyncTaskService syncTasks;

    @PostMapping("/seven-day-sync-tasks")
    public SettingDtos.SevenDaySyncTaskResponse startSync(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestBody SettingDtos.SevenDaySyncRequest request) {
        return syncTasks.start(user.getId(), request);
    }

    @GetMapping("/seven-day-sync-tasks/current")
    public Object currentSync(@AuthenticationPrincipal AuthenticatedUser user) {
        var task = syncTasks.current(user.getId());
        return task == null ? com.fasterxml.jackson.databind.node.NullNode.getInstance() : task;
    }

    @GetMapping("/seven-day-sync-tasks/{id}")
    public SettingDtos.SevenDaySyncTaskResponse syncTask(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return syncTasks.get(user.getId(), id);
    }

    @GetMapping("/smtp-providers")
    public List<SettingDtos.SmtpProviderConfigResponse> smtpProviders() {
        return settingService.smtpProviders();
    }

    @PostMapping("/smtp-providers")
    public List<SettingDtos.SmtpProviderConfigResponse> updateSmtpProvider(@RequestBody SettingDtos.UpdateSmtpProviderRequest request) {
        return settingService.updateSmtpProvider(request);
    }

    @GetMapping("/seven-day-routes")
    public SevenDayRoutes.View routes() {
        return routes.view();
    }

    @GetMapping("/seven-day-routes/key")
    public ProxyDirectory.KeyStatus directoryKeyStatus() {
        return directory.status();
    }

    @PostMapping("/seven-day-routes/key")
    public ProxyDirectory.KeyStatus setDirectoryKey(@RequestBody com.fasterxml.jackson.databind.JsonNode body) {
        return directory.updateKey(body.path("key").textValue());
    }

    @DeleteMapping("/seven-day-routes/key")
    public ProxyDirectory.KeyStatus clearDirectoryKey() {
        return directory.clearKey();
    }

    @PostMapping("/seven-day-routes/rules")
    public SevenDayRoutes.View saveRouteRules(@RequestBody SevenDayRoutes.RulesUpdate update) {
        return routes.saveRules(update);
    }

    @PostMapping("/seven-day-routes/directory")
    public ProxyDirectory.Result directory(@RequestBody ProxyDirectory.Query query) {
        return directory.fetch(query, routes.approved());
    }

    @PostMapping("/seven-day-routes")
    public SevenDayRoutes.View saveRoutes(@RequestBody SevenDayRoutes.Settings settings) {
        return routes.save(settings);
    }

    @GetMapping("/seven-day-status")
    public SettingDtos.SevenDayStatusResponse sevenDayStatus() {
        return settingService.sevenDayStatus();
    }

    @PostMapping("/seven-day-sync")
    public SettingDtos.SevenDaySyncResponse syncSevenDay(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                         @RequestBody SettingDtos.SevenDaySyncRequest request) {
        return settingService.syncSevenDayScores(authenticatedUser.getId(), request);
    }

    @GetMapping("/operation-logs")
    public List<SettingDtos.OperationLogResponse> operationLogs(@RequestParam(required = false) String feature,
                                                                @RequestParam(required = false) String status,
                                                                @RequestParam(required = false) Integer limit) {
        return settingService.operationLogs(feature, status, limit);
    }

    @GetMapping("/operation-logs/{id}")
    public SettingDtos.OperationLogDetailResponse operationLog(@PathVariable Long id) {
        return settingService.operationLog(id);
    }

    @PostMapping("/seven-day-question-scores")
    public SettingDtos.SevenDayQuestionScoreResponse sevenDayQuestionScores(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                            @RequestBody SettingDtos.SevenDayQuestionScoreRequest request) {
        return settingService.querySevenDayQuestionScores(authenticatedUser.getId(), request);
    }

    @PostMapping("/seven-day-paper-images")
    public SettingDtos.SevenDayPaperQueryResponse sevenDayPaperImages(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                      @RequestBody SettingDtos.SevenDayPaperQueryRequest request) {
        return settingService.querySevenDayPaperImages(authenticatedUser.getId(), request);
    }

    @GetMapping("/review-accounts")
    public List<SettingDtos.ReviewAccountResponse> reviewAccounts(@AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        return settingService.reviewAccounts(authenticatedUser.getId());
    }

    @PostMapping("/review-accounts")
    public List<SettingDtos.ReviewAccountResponse> saveReviewAccount(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                     @RequestBody SettingDtos.SaveReviewAccountRequest request) {
        return settingService.saveReviewAccount(authenticatedUser.getId(), request);
    }

    @PostMapping("/ai-review/init")
    public AiReviewDtos.ReviewInitResponse initAiReview(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                        @RequestBody AiReviewDtos.ReviewInitRequest request) {
        return settingService.initAiReview(authenticatedUser.getId(), request);
    }

    @PostMapping("/ai-review/discover")
    public AiReviewDtos.ReviewDiscoveryResponse discoverAiReview(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                 @RequestBody AiReviewDtos.ReviewDiscoveryRequest request) {
        return settingService.discoverAiReview(authenticatedUser.getId(), request);
    }

    @PostMapping("/ai-review/suggest-score")
    public AiReviewDtos.ScoreSuggestionResponse suggestAiReviewScore(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                     @RequestBody AiReviewDtos.ScoreSuggestionRequest request) {
        return settingService.suggestAiReviewScore(authenticatedUser.getId(), request);
    }

    @PostMapping("/ai-review/submit-score")
    public AiReviewDtos.SubmitScoreResponse submitAiReviewScore(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                @RequestBody AiReviewDtos.SubmitScoreRequest request) {
        return settingService.submitAiReviewScore(authenticatedUser.getId(), request);
    }

    @GetMapping("/ai-review-config")
    public SettingDtos.AiReviewConfigResponse aiReviewConfig() {
        return settingService.aiReviewConfig();
    }

    @PostMapping("/ai-review-config")
    public SettingDtos.AiReviewConfigResponse updateAiReviewConfig(@RequestBody SettingDtos.UpdateAiReviewConfigRequest request) {
        return settingService.updateAiReviewConfig(request);
    }

    @GetMapping("/ai-provider-configs")
    public SettingDtos.AiProviderConfigsResponse aiProviderConfigs() {
        return settingService.aiProviderConfigs();
    }

    @GetMapping("/ai-review-tasks")
    public List<SettingDtos.AiReviewTaskResponse> aiReviewTasks(@AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        return settingService.aiReviewTasks(authenticatedUser.getId());
    }

    @PostMapping("/ai-review-tasks")
    public List<SettingDtos.AiReviewTaskResponse> createAiReviewTask(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                     @RequestBody SettingDtos.CreateAiReviewTaskRequest request) {
        return settingService.createAiReviewTask(authenticatedUser.getId(), request);
    }

    @GetMapping("/ai-review-tasks/{taskId}")
    public SettingDtos.AiReviewTaskDetailResponse aiReviewTask(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                               @PathVariable Long taskId) {
        return settingService.aiReviewTask(authenticatedUser.getId(), taskId);
    }

    @PostMapping("/ai-review-tasks/start")
    public SettingDtos.AiReviewTaskDetailResponse startAiReviewTask(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                    @RequestBody AiReviewDtos.CreateTaskRequest request) {
        return settingService.startAiReviewTask(authenticatedUser.getId(), request);
    }

    @GetMapping("/site-content")
    public SettingDtos.SiteContentResponse siteContent() {
        return settingService.siteContent();
    }

    @PostMapping("/site-content")
    public SettingDtos.SiteContentResponse updateSiteContent(@RequestBody SettingDtos.UpdateSiteContentRequest request) {
        return settingService.updateSiteContent(request);
    }
}
