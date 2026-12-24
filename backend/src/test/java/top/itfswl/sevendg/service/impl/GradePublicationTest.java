package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import top.itfswl.sevendg.dto.GradeDtos;
import top.itfswl.sevendg.entity.*;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.*;
import top.itfswl.sevendg.service.WeChatMiniProgramService;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GradePublicationTest {
    @Mock ExamScoreRepository examScoreRepository;
    @Mock ExamRepository examRepository;
    @Mock UserRepository userRepository;
    @Mock StudentRepository studentRepository;
    @Mock ClassRoomRepository classRoomRepository;
    @Mock GradeNotificationRepository gradeNotificationRepository;
    @Mock GradePublicationRepository gradePublicationRepository;
    @Mock OperationLogRepository operationLogRepository;
    @Mock WeChatMiniProgramService weChatMiniProgramService;
    @Mock ApplicationEventPublisher eventPublisher;
    @InjectMocks GradeServiceImpl service;

    UserEntity user;
    StudentEntity student;
    ExamEntity draft;
    ExamEntity published;
    ExamScoreEntity draftScore;
    ExamScoreEntity publishedScore;

    @BeforeEach
    void setup() {
        user = new UserEntity();
        user.setId(1L); user.setUsername("test"); user.setDisplayName("Test"); user.setRoleType(RoleType.ADMIN);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        ClassRoomEntity classroom = new ClassRoomEntity();
        classroom.setId(10L); classroom.setClassCode("G201"); classroom.setClassName("G201");
        student = new StudentEntity();
        student.setId(20L); student.setStudentName("Test student"); student.setStudentCode("202601"); student.setClassRoom(classroom);
        draft = exam(31L); published = exam(32L);
        draftScore = score(draft); publishedScore = score(published);
    }

    @Test void staffCannotPublishByDefault() {
        for (RoleType role : List.of(RoleType.TEACHER, RoleType.DIRECTOR)) {
            user.setRoleType(role);
            assertThrows(AccessDeniedException.class, () -> service.publishExam(1L, 31L));
            assertThrows(AccessDeniedException.class, () -> service.unpublishExam(1L, 31L));
        }
        verifyNoInteractions(examRepository, gradePublicationRepository);
    }

    @Test void explicitGrantAllowsPublicationAndRevocationTakesEffect() {
        user.setRoleType(RoleType.DIRECTOR); user.setFeaturePermissions("GRADE_PUBLISH");
        when(examRepository.findForPublicationById(31L)).thenReturn(Optional.of(draft));
        when(examScoreRepository.findByExamId(31L)).thenReturn(List.of(draftScore));
        service.publishExam(1L, 31L);
        verify(gradePublicationRepository).save(argThat(value -> value.getExam().getId().equals(31L) && value.getPublishedByUserId().equals(1L)));
        verify(operationLogRepository).save(argThat(log -> "GRADE_PUBLISH".equals(log.getFeature())));
        user.setFeaturePermissions("");
        assertThrows(AccessDeniedException.class, () -> service.publishExam(1L, 31L));
        assertThrows(AccessDeniedException.class, () -> service.unpublishExam(1L, 31L));
    }

    @Test void studentCannotPublishEvenWithStaleStaffGrants() {
        user.setRoleType(RoleType.STUDENT); user.setFeaturePermissions("GRADE_PUBLISH,SETTINGS");
        assertThrows(AccessDeniedException.class, () -> service.publishExam(1L, 31L));
    }

    @Test void emptyExamCannotBePublished() {
        when(examRepository.findForPublicationById(31L)).thenReturn(Optional.of(draft));
        assertThrows(IllegalArgumentException.class, () -> service.publishExam(1L, 31L));
        verify(gradePublicationRepository, never()).save(any());
    }

    @Test void publishingTwiceDoesNotReplaceFirstPublisher() {
        GradePublicationEntity publication = new GradePublicationEntity();
        publication.setId(99L); publication.setExam(draft); publication.setPublishedByUserId(2L);
        when(examRepository.findForPublicationById(31L)).thenReturn(Optional.of(draft));
        when(examScoreRepository.findByExamId(31L)).thenReturn(List.of(draftScore));
        when(gradePublicationRepository.findByExam_Id(31L)).thenReturn(Optional.of(publication));
        service.publishExam(1L, 31L);
        verify(gradePublicationRepository, never()).save(any());
        assertEquals(2L, publication.getPublishedByUserId());
    }

    @Test void withdrawalRemovesOnlyPublication() {
        GradePublicationEntity publication = new GradePublicationEntity(); publication.setExam(draft);
        when(examRepository.findForPublicationById(31L)).thenReturn(Optional.of(draft));
        when(gradePublicationRepository.findByExam_Id(31L)).thenReturn(Optional.of(publication));
        service.unpublishExam(1L, 31L);
        verify(gradePublicationRepository).delete(publication);
        verifyNoInteractions(examScoreRepository, gradeNotificationRepository, eventPublisher);
    }

    @Test void studentScoresAndBothTrendQueriesHideDraftEvenWithSameExamName() {
        bindStudent(RoleType.STUDENT);
        when(gradePublicationRepository.findPublishedExamIds()).thenReturn(List.of(32L));
        assertEquals(List.of(32L), service.listScores(1L, null, null).stream().map(GradeDtos.ScoreItem::getExamId).toList());
        when(studentRepository.findByStudentCode("202601")).thenReturn(Optional.of(student));
        assertEquals(32L, service.studentTrend(1L, "202601").getScores().get(0).getExamId());
        assertEquals(1, service.studentTrendByClassAndName(1L, "G201", "G201", "Test student").getScores().size());
        when(gradePublicationRepository.findPublishedExamIds()).thenReturn(List.of());
        assertTrue(service.listScores(1L, null, null).isEmpty());
        assertTrue(service.studentTrend(1L, "202601").getScores().isEmpty());
    }

    @Test void parentCanOnlySeeBoundStudentsPublishedScores() {
        bindStudent(RoleType.PARENT);
        student.setParentUserId(1L);
        when(studentRepository.findByParentUserId(1L)).thenReturn(List.of(student));
        when(gradePublicationRepository.findPublishedExamIds()).thenReturn(List.of(32L));
        assertEquals(1, service.listScores(1L, null, null).size());
        assertTrue(service.listScores(1L, null, null, 31L).isEmpty());
        when(studentRepository.findWithClassRoomById(20L)).thenReturn(Optional.of(student));
        assertEquals(1, service.studentTrendByClassAndName(1L, "G201", "G201", "Test student").getScores().size());
        assertThrows(AccessDeniedException.class, () -> service.studentTrendByClassAndName(1L, "G202", "G202", "Someone else"));
    }

    @Test void staffCanInspectDraftByExactExamId() {
        when(examScoreRepository.findForList(null, null)).thenReturn(List.of(draftScore, publishedScore));
        var rows = service.listScores(1L, null, null, 31L);
        assertEquals(1, rows.size()); assertEquals(31L, rows.get(0).getExamId());
    }

    @Test void notificationsCannotExposeUnpublishedGrades() {
        when(examRepository.findByExamName("Exam")).thenReturn(Optional.of(draft));
        when(examRepository.findForPublicationById(31L)).thenReturn(Optional.of(draft));
        GradeDtos.PublishGradeNotificationRequest request = new GradeDtos.PublishGradeNotificationRequest(); request.setExamName("Exam");
        assertThrows(IllegalArgumentException.class, () -> service.publishNotification(1L, request));
        verifyNoInteractions(gradeNotificationRepository, eventPublisher);
    }

    private void bindStudent(RoleType role) {
        user.setRoleType(role); user.setStudentId(20L);
        if (role == RoleType.STUDENT) when(studentRepository.findWithClassRoomById(20L)).thenReturn(Optional.of(student));
        when(examScoreRepository.findForStudentId(20L, null)).thenReturn(List.of(draftScore, publishedScore));
    }

    private ExamEntity exam(Long id) {
        ExamEntity exam = new ExamEntity(); exam.setId(id); exam.setExamName("Exam"); exam.setExamDate(LocalDate.of(2026, 9, 20)); return exam;
    }

    private ExamScoreEntity score(ExamEntity exam) {
        ExamScoreEntity score = new ExamScoreEntity(); score.setId(exam.getId()); score.setExam(exam); score.setStudent(student); return score;
    }
}
