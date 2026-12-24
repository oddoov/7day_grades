package top.itfswl.sevendg.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.GradeDtos;
import top.itfswl.sevendg.security.AuthenticatedUser;
import top.itfswl.sevendg.service.GradeService;

import java.util.List;

@RestController
@RequestMapping("/api/grades")
@RequiredArgsConstructor
public class GradeController {

    private final GradeService gradeService;

    @GetMapping("/comparison/exams")
    public java.util.List<top.itfswl.sevendg.dto.GradeAnalysisDtos.ExamOption> comparisonExams(@AuthenticationPrincipal AuthenticatedUser user) {
        return gradeService.comparisonExams(user.getId());
    }

    @GetMapping("/comparison")
    public top.itfswl.sevendg.dto.GradeAnalysisDtos.Comparison compare(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam Long examId) {
        return gradeService.compareClasses(user.getId(), examId);
    }

    @GetMapping("/student-progress")
    public top.itfswl.sevendg.dto.GradeAnalysisDtos.Progress progress(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) String studentCode,
            @RequestParam(required = false) String classCode,
            @RequestParam(required = false) String className,
            @RequestParam(required = false) String studentName,
            @RequestParam(defaultValue = "5") int count) {
        GradeDtos.StudentTrendResponse trend = studentName == null || studentName.isBlank()
                ? gradeService.studentTrend(user.getId(), studentCode)
                : gradeService.studentTrendByClassAndName(user.getId(), classCode, className, studentName);
        return top.itfswl.sevendg.util.GradeAnalysis.progress(trend, count);
    }
    private final top.itfswl.sevendg.service.GradeSheetExportService gradeSheetExportService;

    @PostMapping("/export")
    public org.springframework.http.ResponseEntity<byte[]> export(@RequestBody top.itfswl.sevendg.service.GradeSheetExportService.SheetRequest request) throws java.io.IOException {
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=grades.xlsx")
                .header("Cache-Control", "no-store")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(gradeSheetExportService.export(request));
    }

    @GetMapping("/scores")
    public List<GradeDtos.ScoreItem> listScores(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                @RequestParam(required = false) String classCode,
                                                @RequestParam(required = false) String examName,
                                                @RequestParam(required = false) Long examId) {
        return gradeService.listScores(authenticatedUser.getId(), classCode, examName, examId);
    }

    @GetMapping("/student-trend")
    public GradeDtos.StudentTrendResponse studentTrend(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                       @RequestParam String studentCode) {
        return gradeService.studentTrend(authenticatedUser.getId(), studentCode);
    }

    @PostMapping("/notifications/publish")
    public GradeDtos.PublishGradeNotificationResponse publishNotification(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                         @RequestBody GradeDtos.PublishGradeNotificationRequest request) {
        return gradeService.publishNotification(authenticatedUser.getId(), request);
    }

    @GetMapping("/publications")
    public List<GradeDtos.ExamPublicationItem> publicationStatus(@AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        return gradeService.listPublicationStatus(authenticatedUser.getId());
    }

    @PostMapping("/publications")
    public List<GradeDtos.ExamPublicationItem> publishExam(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                           @RequestBody GradePublicationRequest request) {
        if (request == null || request.examId() == null) {
            throw new IllegalArgumentException("请选择要发布的考试");
        }
        return gradeService.publishExam(authenticatedUser.getId(), request.examId());
    }

    @DeleteMapping("/publications/{examId}")
    public List<GradeDtos.ExamPublicationItem> unpublishExam(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                             @org.springframework.web.bind.annotation.PathVariable Long examId) {
        return gradeService.unpublishExam(authenticatedUser.getId(), examId);
    }

    private record GradePublicationRequest(Long examId) {
    }
}
