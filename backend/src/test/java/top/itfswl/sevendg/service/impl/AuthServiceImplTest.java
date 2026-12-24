package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import top.itfswl.sevendg.dto.AuthDtos;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.security.JwtTokenService;
import top.itfswl.sevendg.service.WeChatMiniProgramService;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private StudentRepository studentRepository;
    @Mock
    private ClassRoomRepository classRoomRepository;
    @Mock
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenService jwtTokenService;
    @Mock
    private WeChatMiniProgramService weChatMiniProgramService;

    @InjectMocks
    private AuthServiceImpl authService;

    @BeforeEach
    void setUpTemplateIds() {
        lenient().when(weChatMiniProgramService.disciplineTemplateId()).thenReturn("");
        lenient().when(weChatMiniProgramService.gradeTemplateId()).thenReturn("");
    }

    @Test
    void phoneLoginUsesExistingWechatBindingWithoutRequiringPhoneMatch() {
        UserEntity user = enabledUser(7L, "parent-one");
        user.setWechatOpenid("openid-one");
        AuthDtos.WeChatSession session = session("openid-one", "");
        AuthDtos.WeChatPhoneLoginRequest request = phoneLoginRequest();

        when(weChatMiniProgramService.exchangeLoginCode("login-code")).thenReturn(session);
        when(userRepository.findByWechatOpenid("openid-one")).thenReturn(Optional.of(user));

        AuthDtos.LoginResponse response = authService.weChatPhoneLogin(request);

        assertEquals("parent-one", response.getUsername());
        verify(weChatMiniProgramService, never()).exchangePhoneCode(any());
        verify(userRepository).save(user);
    }

    @Test
    void phoneLoginRestoresBindingThroughUnionid() {
        UserEntity user = enabledUser(8L, "parent-two");
        user.setWechatUnionid("union-two");
        AuthDtos.WeChatSession session = session("new-openid", "union-two");

        when(weChatMiniProgramService.exchangeLoginCode("login-code")).thenReturn(session);
        when(userRepository.findByWechatOpenid("new-openid")).thenReturn(Optional.empty());
        when(userRepository.findAllByWechatUnionid("union-two")).thenReturn(List.of(user));

        AuthDtos.LoginResponse response = authService.weChatPhoneLogin(phoneLoginRequest());

        assertEquals("parent-two", response.getUsername());
        assertEquals("new-openid", user.getWechatOpenid());
        verify(weChatMiniProgramService, never()).exchangePhoneCode(any());
    }

    @Test
    void phoneLoginReportsDisabledAccountInsteadOfUnboundPhone() {
        UserEntity disabled = enabledUser(9L, "disabled-parent");
        disabled.setEnabled(false);
        AuthDtos.WeChatPhoneInfo phoneInfo = AuthDtos.WeChatPhoneInfo.builder()
                .purePhoneNumber("10000000000")
                .build();

        when(weChatMiniProgramService.exchangeLoginCode("login-code")).thenReturn(session("new-openid", ""));
        when(userRepository.findByWechatOpenid("new-openid")).thenReturn(Optional.empty());
        when(weChatMiniProgramService.exchangePhoneCode("phone-code")).thenReturn(phoneInfo);
        when(weChatMiniProgramService.normalizePhone("10000000000")).thenReturn("10000000000");
        when(weChatMiniProgramService.findUsersByPhone("10000000000")).thenReturn(List.of(disabled));

        BadCredentialsException error = assertThrows(BadCredentialsException.class,
                () -> authService.weChatPhoneLogin(phoneLoginRequest()));

        assertEquals("手机号对应账号已停用，请联系管理员", error.getMessage());
    }

    private UserEntity enabledUser(Long id, String username) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setUsername(username);
        user.setDisplayName(username);
        user.setRoleType(RoleType.PARENT);
        user.setEnabled(true);
        return user;
    }

    private AuthDtos.WeChatSession session(String openid, String unionid) {
        return AuthDtos.WeChatSession.builder()
                .openid(openid)
                .unionid(unionid)
                .build();
    }

    private AuthDtos.WeChatPhoneLoginRequest phoneLoginRequest() {
        AuthDtos.WeChatPhoneLoginRequest request = new AuthDtos.WeChatPhoneLoginRequest();
        request.setLoginCode("login-code");
        request.setPhoneCode("phone-code");
        return request;
    }
}
