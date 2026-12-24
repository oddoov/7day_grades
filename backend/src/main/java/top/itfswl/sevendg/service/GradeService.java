package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.GradeDtos;

import java.util.List;

public interface GradeService {
    List<top.itfswl.sevendg.dto.GradeAnalysisDtos.ExamOption> comparisonExams(Long userId);
    top.itfswl.sevendg.dto.GradeAnalysisDtos.Comparison compareClasses(Long userId, Long examId);

    List<GradeDtos.ScoreItem> listScores(Long userId, String classCode, String examName);

    List<GradeDtos.ScoreItem> listScores(Long userId, String classCode, String examName, Long examId);

    GradeDtos.StudentTrendResponse studentTrend(Long userId, String studentCode);

    GradeDtos.StudentTrendResponse studentTrendByClassAndName(Long userId,
                                                               String classCode,
                                                               String className,
                                                               String studentName);

    GradeDtos.PublishGradeNotificationResponse publishNotification(Long userId,
                                                                    GradeDtos.PublishGradeNotificationRequest request);

    List<GradeDtos.ExamPublicationItem> listPublicationStatus(Long userId);

    List<GradeDtos.ExamPublicationItem> publishExam(Long userId, Long examId);

    List<GradeDtos.ExamPublicationItem> unpublishExam(Long userId, Long examId);
}
