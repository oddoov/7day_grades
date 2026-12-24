package top.itfswl.sevendg.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Data;
import top.itfswl.sevendg.enums.RoleType;

import java.util.List;

public class UserDtos {

    @Data
    @Builder
    public static class UserResponse {
        private Long id;
        private String username;
        private String displayName;
        private String email;
        private String phone;
        private RoleType roleType;
        private Long studentId;
        private String studentName;
        private Long managedClassRoomId;
        private String managedClassCode;
        private String managedClassName;
        private List<String> featurePermissions;
        private boolean enabled;
    }

    @Data
    public static class CreateUserRequest {
        @NotBlank
        private String username;

        @NotBlank
        private String password;

        @NotBlank
        private String displayName;

        private String email;
        private String phone;
        private RoleType roleType;
        private Long studentId;
        private Long managedClassRoomId;
        private List<String> featurePermissions;
    }

    @Data
    public static class UpdateUserRequest {
        @NotBlank
        private String username;

        private String password;

        @NotBlank
        private String displayName;

        private String email;
        private String phone;
        private RoleType roleType;
        private Long studentId;
        private Long managedClassRoomId;
        private List<String> featurePermissions;
    }

    @Data
    public static class UpdatePermissionsRequest {
        @NotNull
        private List<String> featurePermissions;
    }

    @Data
    public static class UpdateUserEnabledRequest {
        @NotNull
        private Boolean enabled;
    }

    @Data
    public static class ImportStudentsRequest {
        @NotBlank
        private String classCode;

        @NotBlank
        private String gradeName;

        @NotBlank
        private String className;

        @NotBlank
        private String rosterText;
    }

    @Data
    @Builder
    public static class StudentOptionResponse {
        private Long id;
        private String studentCode;
        private String studentName;
        private String classCode;
        private String className;
        private Long parentUserId;
    }

    @Data
    @Builder
    public static class ClassRoomOptionResponse {
        private Long id;
        private String gradeName;
        private String gradeCode;
        private String classCode;
        private String className;
    }

    @Data
    public static class UpdateClassRoomRequest {
        @NotBlank
        private String gradeCode;

        @NotBlank
        private String gradeName;
    }

    @Data
    @Builder
    public static class ImportStudentsResponse {
        private String classCode;
        private int importedCount;
        private List<StudentOptionResponse> students;
    }
}
