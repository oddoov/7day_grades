package top.itfswl.sevendg.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.AiAnalysisDtos;
import top.itfswl.sevendg.security.AuthenticatedUser;
import top.itfswl.sevendg.service.AiAnalysisService;

@RestController
@RequestMapping("/api/ai-analysis")
@RequiredArgsConstructor
public class AiAnalysisController {

    private final AiAnalysisService aiAnalysisService;

    @GetMapping("/options")
    public AiAnalysisDtos.AnalysisOptions options(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                  @RequestParam(required = false) String classCode) {
        return aiAnalysisService.options(authenticatedUser.getId(), classCode);
    }

    @PostMapping
    public AiAnalysisDtos.AnalysisResponse analyze(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                   @RequestBody AiAnalysisDtos.AnalysisRequest request) {
        return aiAnalysisService.analyze(authenticatedUser.getId(), request);
    }

    @PostMapping("/vision")
    public AiAnalysisDtos.VisionAnalysisResponse analyzeVision(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                               @RequestBody AiAnalysisDtos.VisionAnalysisRequest request) {
        return aiAnalysisService.analyzeVision(authenticatedUser.getId(), request);
    }
}
