package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import top.itfswl.sevendg.dto.UserDtos;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserPermissionsTest {
    @Mock UserRepository users;
    @Mock StudentRepository students;
    @Mock ClassRoomRepository classes;
    @Mock PasswordEncoder encoder;
    @InjectMocks UserServiceImpl service;
    UserEntity teacher;

    @BeforeEach void setup() {
        teacher = new UserEntity();
        teacher.setId(10L); teacher.setUsername("teacher"); teacher.setDisplayName("Teacher"); teacher.setRoleType(RoleType.TEACHER);
        when(users.findById(10L)).thenReturn(Optional.of(teacher));
    }

    @Test void grantAndRevokeRoundTripThroughUserList() {
        when(users.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(users.findAll()).thenReturn(List.of(teacher));
        var request = new UserDtos.UpdatePermissionsRequest();
        request.setFeaturePermissions(List.of("GRADE_VIEW", "GRADE_PUBLISH"));
        assertEquals(request.getFeaturePermissions(), service.updatePermissions(10L, request).getFeaturePermissions());
        assertEquals(request.getFeaturePermissions(), service.listUsers(null).get(0).getFeaturePermissions());
        request.setFeaturePermissions(List.of());
        assertTrue(service.updatePermissions(10L, request).getFeaturePermissions().isEmpty());
        assertEquals("", teacher.getFeaturePermissions());
        assertTrue(service.listUsers(null).get(0).getFeaturePermissions().isEmpty());
    }

    @Test void legacyProfileEditDoesNotEraseGrantedPermissions() {
        teacher.setFeaturePermissions("GRADE_VIEW,GRADE_PUBLISH");
        var request = new UserDtos.UpdateUserRequest();
        request.setUsername("teacher"); request.setDisplayName("New name");
        service.updateUser(10L, request);
        assertEquals("GRADE_VIEW,GRADE_PUBLISH", teacher.getFeaturePermissions());
        assertEquals("New name", teacher.getDisplayName());
    }

    @Test void staffCannotBeGrantedUserManagement() {
        var request = new UserDtos.UpdatePermissionsRequest();
        request.setFeaturePermissions(List.of("USER_MANAGE"));
        assertThrows(IllegalArgumentException.class, () -> service.updatePermissions(10L, request));
        verify(users, never()).save(any());
    }
}
