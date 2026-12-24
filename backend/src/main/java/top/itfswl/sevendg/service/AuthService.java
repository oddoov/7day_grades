package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.AuthDtos;

public interface AuthService {

    AuthDtos.LoginResponse login(AuthDtos.LoginRequest request);

    AuthDtos.LoginResponse weChatLogin(AuthDtos.WeChatLoginRequest request);

    AuthDtos.LoginResponse weChatPhoneLogin(AuthDtos.WeChatPhoneLoginRequest request);

    void updateWeChatSubscribeState(String username, AuthDtos.WeChatSubscribeStateRequest request);

    void changePassword(String username, AuthDtos.ChangePasswordRequest request);
}
