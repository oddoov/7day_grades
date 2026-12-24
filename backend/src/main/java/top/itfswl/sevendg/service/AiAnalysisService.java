package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.AiAnalysisDtos;

public interface AiAnalysisService {

    AiAnalysisDtos.AnalysisOptions options(Long currentUserId, String classCode);

    AiAnalysisDtos.AnalysisResponse analyze(Long currentUserId, AiAnalysisDtos.AnalysisRequest request);

    AiAnalysisDtos.VisionAnalysisResponse analyzeVision(Long currentUserId, AiAnalysisDtos.VisionAnalysisRequest request);
}
