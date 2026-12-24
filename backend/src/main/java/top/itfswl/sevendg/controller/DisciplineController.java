package top.itfswl.sevendg.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.DisciplineDtos;
import top.itfswl.sevendg.security.AuthenticatedUser;
import top.itfswl.sevendg.service.DisciplineService;

import java.util.List;

@RestController
@RequestMapping("/api/discipline")
@RequiredArgsConstructor
public class DisciplineController {

    private final DisciplineService disciplineService;

    @GetMapping("/overview")
    public DisciplineDtos.OverviewResponse overview(@AuthenticationPrincipal AuthenticatedUser user,
                                                    @RequestParam(required = false) String classCode,
                                                    @RequestParam(required = false) Long studentId) {
        return disciplineService.overview(user.getId(), classCode, studentId);
    }

    @GetMapping("/records")
    public List<DisciplineDtos.RecordResponse> records(@AuthenticationPrincipal AuthenticatedUser user,
                                                       @RequestParam(required = false) String classCode,
                                                       @RequestParam(required = false) Long studentId) {
        return disciplineService.records(user.getId(), classCode, studentId);
    }

    @GetMapping("/rankings")
    public List<DisciplineDtos.RankingItem> rankings(@AuthenticationPrincipal AuthenticatedUser user,
                                                     @RequestParam(required = false) String classCode) {
        return disciplineService.rankings(user.getId(), classCode);
    }

    @GetMapping("/notifications")
    public List<DisciplineDtos.NotificationResponse> notifications(@AuthenticationPrincipal AuthenticatedUser user) {
        return disciplineService.notifications(user.getId());
    }

    @PostMapping("/records")
    public DisciplineDtos.RecordResponse createRecord(@AuthenticationPrincipal AuthenticatedUser user,
                                                      @Valid @RequestBody DisciplineDtos.CreateRecordRequest request) {
        return disciplineService.createRecord(user.getId(), request);
    }

    @PutMapping("/records/{recordId}")
    public DisciplineDtos.RecordResponse updateRecord(@AuthenticationPrincipal AuthenticatedUser user,
                                                      @PathVariable Long recordId,
                                                      @Valid @RequestBody DisciplineDtos.UpdateRecordRequest request) {
        return disciplineService.updateRecord(user.getId(), recordId, request);
    }

    @DeleteMapping("/records/{recordId}")
    public void deleteRecord(@AuthenticationPrincipal AuthenticatedUser user,
                             @PathVariable Long recordId) {
        disciplineService.deleteRecord(user.getId(), recordId);
    }
}
