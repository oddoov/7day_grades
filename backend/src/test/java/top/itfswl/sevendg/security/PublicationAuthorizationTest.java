package top.itfswl.sevendg.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import top.itfswl.sevendg.config.SecurityConfig;
import top.itfswl.sevendg.controller.GradeController;
import top.itfswl.sevendg.controller.UserController;
import top.itfswl.sevendg.controller.SettingController;
import top.itfswl.sevendg.service.SettingService;
import top.itfswl.sevendg.service.impl.SevenDaySyncTaskService;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.service.GradeService;
import top.itfswl.sevendg.service.GradeSheetExportService;
import top.itfswl.sevendg.service.UserService;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({GradeController.class, UserController.class, SettingController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class PublicationAuthorizationTest {
    @Autowired MockMvc mvc;
    @MockBean GradeService grades;
    @MockBean GradeSheetExportService export;
    @MockBean UserService users;
    @MockBean SettingService settings;
    @MockBean SevenDaySyncTaskService syncTasks;
    @MockBean top.itfswl.sevendg.service.impl.SevenDayRoutes routes;
    @MockBean top.itfswl.sevendg.service.impl.ProxyDirectory directory;
    @MockBean JwtTokenService tokens;
    @MockBean CustomUserDetailsService details;
    UserEntity user;

    @BeforeEach void setup() {
        user = new UserEntity(); user.setId(1L); user.setUsername("teacher"); user.setRoleType(RoleType.TEACHER);
        when(tokens.isTokenValid("same-token")).thenReturn(true);
        when(tokens.parseUsername("same-token")).thenReturn("teacher");
        when(details.loadUserByUsername("teacher")).thenAnswer(invocation -> new AuthenticatedUser(user));
    }

    @Test void onlyAdministratorsCanManageRoutes() throws Exception {
        user.setFeaturePermissions("SETTINGS,SCORE_SYNC");
        String path = "/api/settings/seven-day-routes";
        mvc.perform(get(path).header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post(path + "/directory").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"count\":1}")).andExpect(status().isForbidden());
        mvc.perform(get(path + "/key").header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        mvc.perform(post(path + "/key").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(delete(path + "/key").header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        mvc.perform(post(path + "/rules").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        verifyNoInteractions(routes, directory);
        user.setRoleType(RoleType.ADMIN);
        mvc.perform(get(path).header("Authorization", "Bearer same-token")).andExpect(status().isOk());
        mvc.perform(post(path).header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"revision\":0,\"active\":\"direct\",\"profiles\":[]}"))
                .andExpect(status().isOk());
        verify(routes).view();
        verify(routes).save(any());
    }

    @Test void publicationRequiresExplicitGrantAndRevocationAppliesToExistingToken() throws Exception {
        mvc.perform(post("/api/grades/publications").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"examId\":31}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/grades/publications/31").header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        verifyNoInteractions(grades);
        user.setFeaturePermissions("GRADE_VIEW,GRADE_PUBLISH");
        mvc.perform(post("/api/grades/publications").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"examId\":31}")).andExpect(status().isOk());
        verify(grades).publishExam(1L, 31L);
        user.setFeaturePermissions("GRADE_VIEW");
        mvc.perform(delete("/api/grades/publications/31").header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        verify(grades, never()).unpublishExam(anyLong(), anyLong());
    }

    @Test void publisherCannotGrantPermissionsButAdminCan() throws Exception {
        user.setFeaturePermissions("GRADE_VIEW,GRADE_PUBLISH,USER_MANAGE");
        mvc.perform(put("/api/users/2/permissions").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"featurePermissions\":[\"GRADE_PUBLISH\"]}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(users);
        user.setRoleType(RoleType.ADMIN);
        mvc.perform(put("/api/users/2/permissions").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"featurePermissions\":[\"GRADE_PUBLISH\"]}"))
                .andExpect(status().isOk());
        verify(users).updatePermissions(eq(2L), any());
    }

    @Test void removingBasicViewDeniesScoresAndProgress() throws Exception {
        user.setFeaturePermissions("");
        mvc.perform(get("/api/grades/scores").header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        mvc.perform(get("/api/grades/student-progress?studentCode=1").header("Authorization", "Bearer same-token")).andExpect(status().isForbidden());
        verifyNoInteractions(grades);
    }

    @Test void disabledPublisherIsRejected() throws Exception {
        user.setFeaturePermissions("GRADE_PUBLISH"); user.setEnabled(false);
        mvc.perform(post("/api/grades/publications").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"examId\":31}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(grades);
    }

    @Test void syncTasksRequireSyncPermissionForSubmissionAndPolling() throws Exception {
        user.setFeaturePermissions("SETTINGS");
        mvc.perform(post("/api/settings/seven-day-sync-tasks").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{}")) .andExpect(status().isForbidden());
        mvc.perform(get("/api/settings/seven-day-sync-tasks/current").header("Authorization", "Bearer same-token")) .andExpect(status().isForbidden());
        mvc.perform(get("/api/settings/seven-day-sync-tasks/1").header("Authorization", "Bearer same-token")) .andExpect(status().isForbidden());
        verifyNoInteractions(syncTasks);
        user.setFeaturePermissions("SCORE_SYNC");
        mvc.perform(get("/api/settings/seven-day-sync-tasks/current").header("Authorization", "Bearer same-token"))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string("null"));
        verify(syncTasks).current(1L);
    }

    @Test void busySyncReportsConflictRatherThanGenericServerError() throws Exception {
        when(syncTasks.start(eq(1L), any())).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "已有成绩同步正在运行"));
        mvc.perform(post("/api/settings/seven-day-sync-tasks").header("Authorization", "Bearer same-token")
                .contentType(MediaType.APPLICATION_JSON).content("{}")) .andExpect(status().isConflict());
    }
}
