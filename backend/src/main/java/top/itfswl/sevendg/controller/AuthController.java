package top.itfswl.sevendg.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.AuthDtos;
import top.itfswl.sevendg.security.AuthenticatedUser;
import top.itfswl.sevendg.service.AuthService;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @org.springframework.web.bind.annotation.GetMapping("/permissions")
    public java.util.Map<String, Object> permissions(@AuthenticationPrincipal AuthenticatedUser user) {
        var authorities = user.getAuthorities().stream().map(org.springframework.security.core.GrantedAuthority::getAuthority).toList();
        return java.util.Map.of("role", authorities.stream().filter(code -> code.startsWith("ROLE_")).findFirst().orElseThrow().substring(5),
                "featurePermissions", authorities.stream().filter(code -> code.startsWith("FEATURE_")).map(code -> code.substring(8)).toList());
    }

    @PostMapping("/login")
    public AuthDtos.LoginResponse login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/wechat/login")
    public AuthDtos.LoginResponse weChatLogin(@Valid @RequestBody AuthDtos.WeChatLoginRequest request) {
        return authService.weChatLogin(request);
    }

    @PostMapping("/wechat/phone-login")
    public AuthDtos.LoginResponse weChatPhoneLogin(@Valid @RequestBody AuthDtos.WeChatPhoneLoginRequest request) {
        return authService.weChatPhoneLogin(request);
    }

    @PostMapping("/wechat/subscribe-state")
    public void updateWeChatSubscribeState(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                           @Valid @RequestBody AuthDtos.WeChatSubscribeStateRequest request) {
        authService.updateWeChatSubscribeState(authenticatedUser.getUsername(), request);
    }

    @PostMapping("/change-password")
    public void changePassword(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                               @Valid @RequestBody AuthDtos.ChangePasswordRequest request) {
        authService.changePassword(authenticatedUser.getUsername(), request);
    }
}
