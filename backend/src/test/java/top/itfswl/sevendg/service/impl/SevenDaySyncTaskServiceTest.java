package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.entity.OperationLogEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.OperationLogRepository;
import top.itfswl.sevendg.repository.UserRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SevenDaySyncTaskServiceTest {
    SevenDaySyncService sync;
    OperationLogRepository logs;
    UserRepository users;
    SevenDaySyncTaskService service;
    List<Runnable> pending;
    Map<Long, OperationLogEntity> stored;
    UserEntity user;

    @BeforeEach void setup() {
        sync = mock(SevenDaySyncService.class); logs = mock(OperationLogRepository.class); users = mock(UserRepository.class);
        pending = new ArrayList<>(); stored = new HashMap<>();
        user = user(1L, RoleType.ADMIN);
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(logs.save(any())).thenAnswer(call -> {
            OperationLogEntity log = call.getArgument(0);
            if (log.getId() == null) log.setId((long) stored.size() + 1);
            stored.put(log.getId(), log); return log;
        });
        when(logs.findById(anyLong())).thenAnswer(call -> Optional.ofNullable(stored.get(call.getArgument(0))));
        service = new SevenDaySyncTaskService(sync, logs, users, new ObjectMapper(), pending::add);
    }

    @Test void submissionReturnsBeforeUpstreamAndDuplicateDoesNotStartAnotherJob() {
        var first = service.start(1L, request());
        assertEquals("RUNNING", first.getStatus());
        assertEquals(first.getId(), service.start(1L, request()).getId());
        assertEquals(1, pending.size());
        verifyNoInteractions(sync);
    }

    @Test void completedResultAndProgressSurviveServiceRecreation() {
        when(sync.sync(any(), any())).thenAnswer(call -> {
            Consumer<String> progress = call.getArgument(1);
            progress.accept("英语 第 2 页完成，累计 20 行");
            assertTrue(stored.get(1L).getResultSummary().contains("第 2 页"));
            return result("同步完成", 1, 20);
        });
        long id = service.start(1L, request()).getId();
        pending.remove(0).run();
        var reloaded = new SevenDaySyncTaskService(sync, logs, users, new ObjectMapper(), pending::add).get(1L, id);
        assertEquals("SUCCESS", reloaded.getStatus());
        assertEquals(20, reloaded.getResult().getUpsertedScoreCount());
        assertNull(reloaded.getResult().getRawLog());
        assertEquals("raw progress", stored.get(id).getRawLog());
        service.start(1L, request());
        assertEquals(1, pending.size());
    }

    @Test void upstreamFailureRetainsPartialCountsAndNeverReportsSuccess() {
        when(sync.sync(any(), any())).thenReturn(result("同步失败: 七天接口超时", 1, 15));
        long id = service.start(1L, request()).getId(); pending.remove(0).run();
        var task = service.get(1L, id);
        assertEquals("FAILED", task.getStatus());
        assertEquals(15, task.getResult().getUpsertedScoreCount());
        assertTrue(task.getMessage().contains("超时"));
    }

    @Test void noScoresIsReportedAsSkipped() {
        when(sync.sync(any(), any())).thenReturn(result("同步完成", 0, 0));
        long id = service.start(1L, request()).getId(); pending.remove(0).run();
        assertEquals("SKIPPED", service.get(1L, id).getStatus());
        assertTrue(service.get(1L, id).getMessage().contains("未找到"));
    }

    @Test void unexpectedFailureReleasesBusyState() {
        when(sync.sync(any(), any())).thenThrow(new IllegalStateException("database unavailable"));
        long id = service.start(1L, request()).getId();
        assertThrows(IllegalStateException.class, () -> pending.remove(0).run());
        assertEquals("FAILED", service.get(1L, id).getStatus());
        assertDoesNotThrow(() -> service.start(1L, request()));
    }

    @Test void teacherScopeCannotBeOverriddenBySubmittedClass() {
        user.setRoleType(RoleType.TEACHER); user.setManagedClassRoomId(8L);
        when(sync.localClassCodeById(8L)).thenReturn(Optional.of("G201"));
        var request = request(); request.setClassCode("G299");
        when(sync.sync(any(), any())).thenReturn(result("同步完成", 1, 1));
        service.start(1L, request); pending.remove(0).run();
        verify(sync).sync(argThat(value -> "G201".equals(value.getClassCode())), any());
        assertEquals("G299", request.getClassCode());
    }

    @Test void otherUsersCannotReadTasksAndConcurrentSyncIsRejected() {
        UserEntity teacher = user(2L, RoleType.DIRECTOR);
        when(users.findById(2L)).thenReturn(Optional.of(teacher));
        long id = service.start(1L, request()).getId();
        assertThrows(AccessDeniedException.class, () -> service.get(2L, id));
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.start(2L, request())).getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> service.runBlocking(1L, request()));
        user.setRoleType(RoleType.TEACHER); user.setFeaturePermissions("");
        assertThrows(AccessDeniedException.class, () -> service.get(1L, id));
    }

    @Test void restartMarksOrphanedTaskFailedAndCurrentCanBeRestored() {
        long id = service.start(1L, request()).getId();
        when(logs.findByFeatureAndStatus("SEVEN_DAY_SYNC", "RUNNING")).thenReturn(List.of(stored.get(id)));
        when(logs.findFirstByOperatorUserIdAndFeatureOrderByIdDesc(1L, "SEVEN_DAY_SYNC")).thenReturn(Optional.of(stored.get(id)));
        var restarted = new SevenDaySyncTaskService(sync, logs, users, new ObjectMapper(), pending::add);
        restarted.recoverInterruptedTasks();
        assertEquals("FAILED", restarted.current(1L).getStatus());
        assertTrue(restarted.current(1L).getMessage().contains("服务已重启"));
        assertDoesNotThrow(() -> restarted.start(1L, request()));
    }

    @Test void executorRejectionDoesNotLeaveTaskRunning() {
        Executor rejecting = task -> { throw new java.util.concurrent.RejectedExecutionException(); };
        service = new SevenDaySyncTaskService(sync, logs, users, new ObjectMapper(), rejecting);
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> service.start(1L, request())).getStatusCode().value());
        assertEquals("FAILED", stored.get(1L).getStatus());
    }

    private UserEntity user(Long id, RoleType role) {
        UserEntity entity = new UserEntity(); entity.setId(id); entity.setUsername("test" + id);
        entity.setDisplayName("Test"); entity.setRoleType(role); return entity;
    }
    private SettingDtos.SevenDaySyncRequest request() { return new SettingDtos.SevenDaySyncRequest("G201", 1, true, false, List.of()); }
    private SettingDtos.SevenDaySyncResponse result(String message, int exams, int rows) {
        return SettingDtos.SevenDaySyncResponse.builder().configured(true).message(message).syncedExamCount(exams)
                .upsertedScoreCount(rows).examNames(List.of("Test exam")).rawLog("raw progress").build();
    }
}
