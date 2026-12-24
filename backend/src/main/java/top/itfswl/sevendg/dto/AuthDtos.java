package top.itfswl.sevendg.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Data;
import top.itfswl.sevendg.enums.RoleType;

import java.util.List;

public class AuthDtos {

    @Data
    public static class LoginRequest {
        @NotBlank
        private String username;

        @NotBlank
        private String password;
    }

    @Data
    public static class ChangePasswordRequest {
        @NotBlank
        private String oldPassword;

        @NotBlank
        private String newPassword;
    }

    @Data
    public static class WeChatLoginRequest {
        @NotBlank
        private String loginCode;
    }

    @Data
    public static class WeChatPhoneLoginRequest {
        @NotBlank
        private String loginCode;
        @NotBlank
        private String phoneCode;
        private String nickname;
        private String avatarUrl;
    }

    @Data
    public static class WeChatSubscribeStateRequest {
        private Boolean disciplineNoticeEnabled;
        private Boolean gradeNoticeEnabled;
    }

    @Data
    @Builder
    public static class WeChatSession {
        private String openid;
        private String unionid;
        private String sessionKey;
    }

    @Data
    @Builder
    public static class WeChatPhoneInfo {
        private String phoneNumber;
        private String purePhoneNumber;
        private String countryCode;
    }

    @Data
    @Builder
    public static class LoginResponse {
        private String accessToken;
        private String username;
        private String displayName;
        private RoleType role;
        private String phone;
        private Long studentId;
        private String studentCode;
        private String classCode;
        private String className;
        private boolean wechatBound;
        private List<String> subscribeTemplateIds;
        private String disciplineSubscribeTemplateId;
        private String gradeSubscribeTemplateId;
        private List<String> featurePermissions;
        private long expiresInMinutes;
    }
}
