package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.itfswl.sevendg.dto.AuthDtos;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.FeaturePermission;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.security.JwtTokenService;
import top.itfswl.sevendg.service.AuthService;
import top.itfswl.sevendg.service.WeChatMiniProgramService;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final WeChatMiniProgramService weChatMiniProgramService;

    @Override
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request) {
        UserEntity user = userRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new BadCredentialsException("用户名或密码错误"));

        if (!user.isEnabled() || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("用户名或密码错误");
        }

        return toLoginResponse(user);
    }

    @Override
    @Transactional
    public AuthDtos.LoginResponse weChatLogin(AuthDtos.WeChatLoginRequest request) {
        AuthDtos.WeChatSession session = weChatMiniProgramService.exchangeLoginCode(request.getLoginCode());
        UserEntity user = findWechatBoundUser(session)
                .orElseThrow(() -> new BadCredentialsException("微信未绑定账号，请使用手机号一键登录"));
        assertUserEnabled(user);
        updateWechatBinding(user, session, null);
        return toLoginResponse(user);
    }

    @Override
    @Transactional
    public AuthDtos.LoginResponse weChatPhoneLogin(AuthDtos.WeChatPhoneLoginRequest request) {
        AuthDtos.WeChatSession session = weChatMiniProgramService.exchangeLoginCode(request.getLoginCode());
        Optional<UserEntity> boundUser = findWechatBoundUser(session);
        if (boundUser.isPresent()) {
            UserEntity user = boundUser.get();
            assertUserEnabled(user);
            updateWechatBinding(user, session, request);
            return toLoginResponse(user);
        }

        AuthDtos.WeChatPhoneInfo phoneInfo = weChatMiniProgramService.exchangePhoneCode(request.getPhoneCode());
        String phone = phoneInfo.getPurePhoneNumber() == null || phoneInfo.getPurePhoneNumber().isBlank()
                ? phoneInfo.getPhoneNumber()
                : phoneInfo.getPurePhoneNumber();
        if (weChatMiniProgramService.normalizePhone(phone).isBlank()) {
            throw new BadCredentialsException("微信未返回手机号，请重新授权手机号");
        }

        List<UserEntity> phoneUsers = weChatMiniProgramService.findUsersByPhone(phone);
        List<UserEntity> enabledUsers = phoneUsers.stream().filter(UserEntity::isEnabled).toList();
        if (enabledUsers.isEmpty()) {
            if (!phoneUsers.isEmpty()) {
                throw new BadCredentialsException("手机号对应账号已停用，请联系管理员");
            }
            throw new BadCredentialsException("该手机号未绑定系统账号，请联系管理员");
        }
        if (enabledUsers.size() > 1) {
            throw new BadCredentialsException("该手机号绑定了多个账号，请联系管理员处理");
        }

        UserEntity user = enabledUsers.get(0);
        updateWechatBinding(user, session, request);
        return toLoginResponse(user);
    }

    @Override
    public void updateWeChatSubscribeState(String username, AuthDtos.WeChatSubscribeStateRequest request) {
        UserEntity user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("用户不存在"));
        if (request == null) {
            return;
        }
        if (request.getDisciplineNoticeEnabled() != null) {
            boolean disciplineEnabled = Boolean.TRUE.equals(request.getDisciplineNoticeEnabled());
            user.setWechatDisciplineNoticeEnabled(disciplineEnabled);
            user.setWechatSubscribedAt(disciplineEnabled ? LocalDateTime.now() : null);
        }
        if (request.getGradeNoticeEnabled() != null) {
            boolean gradeEnabled = Boolean.TRUE.equals(request.getGradeNoticeEnabled());
            user.setWechatGradeNoticeEnabled(gradeEnabled);
            user.setWechatGradeSubscribedAt(gradeEnabled ? LocalDateTime.now() : null);
        }
        userRepository.save(user);
    }

    private AuthDtos.LoginResponse toLoginResponse(UserEntity user) {
        StudentEntity linkedStudent = user.getStudentId() == null
                ? null
                : studentRepository.findWithClassRoomById(user.getStudentId()).orElse(null);
        ClassRoomEntity classRoom = linkedStudent != null
                ? linkedStudent.getClassRoom()
                : (user.getManagedClassRoomId() == null ? null : classRoomRepository.findById(user.getManagedClassRoomId()).orElse(null));
        List<String> subscribeTemplateIds = subscribeTemplateIds();

        return AuthDtos.LoginResponse.builder()
                .accessToken(jwtTokenService.generateToken(user))
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .role(user.getRoleType())
                .phone(user.getPhone())
                .studentId(linkedStudent == null ? null : linkedStudent.getId())
                .studentCode(linkedStudent == null ? null : linkedStudent.getStudentCode())
                .classCode(classRoom == null ? null : classRoom.getClassCode())
                .className(classRoom == null ? null : classRoom.getClassName())
                .wechatBound(user.getWechatOpenid() != null && !user.getWechatOpenid().isBlank())
                .subscribeTemplateIds(subscribeTemplateIds)
                .disciplineSubscribeTemplateId(blankToNull(weChatMiniProgramService.disciplineTemplateId()))
                .gradeSubscribeTemplateId(blankToNull(weChatMiniProgramService.gradeTemplateId()))
                .featurePermissions(FeaturePermission.effectiveCodes(user.getRoleType(), user.getFeaturePermissions()))
                .expiresInMinutes(jwtTokenService.getExpiresInMinutes())
                .build();
    }

    @Override
    public void changePassword(String username, AuthDtos.ChangePasswordRequest request) {
        UserEntity user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("用户不存在"));

        if (!passwordEncoder.matches(request.getOldPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("原密码错误");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Optional<UserEntity> findWechatBoundUser(AuthDtos.WeChatSession session) {
        Optional<UserEntity> byOpenid = Optional.ofNullable(blankToNull(session.getOpenid()))
                .flatMap(userRepository::findByWechatOpenid);
        List<UserEntity> byUnionid = Optional.ofNullable(blankToNull(session.getUnionid()))
                .map(userRepository::findAllByWechatUnionid)
                .orElseGet(List::of);
        if (byUnionid.size() > 1) {
            throw new BadCredentialsException("微信身份绑定了多个账号，请联系管理员处理");
        }
        if (byOpenid.isPresent() && !byUnionid.isEmpty()
                && !byOpenid.get().getId().equals(byUnionid.get(0).getId())) {
            throw new BadCredentialsException("微信身份绑定冲突，请联系管理员处理");
        }
        return byOpenid.isPresent() ? byOpenid : byUnionid.stream().findFirst();
    }

    private void assertUserEnabled(UserEntity user) {
        if (!user.isEnabled()) {
            throw new BadCredentialsException("账号已停用，请联系管理员");
        }
    }

    private void updateWechatBinding(UserEntity user,
                                     AuthDtos.WeChatSession session,
                                     AuthDtos.WeChatPhoneLoginRequest request) {
        user.setWechatOpenid(session.getOpenid());
        String unionid = blankToNull(session.getUnionid());
        if (unionid != null) {
            user.setWechatUnionid(unionid);
        }
        if (request != null) {
            String nickname = blankToNull(request.getNickname());
            String avatarUrl = blankToNull(request.getAvatarUrl());
            if (nickname != null) {
                user.setWechatNickname(nickname);
            }
            if (avatarUrl != null) {
                user.setWechatAvatarUrl(avatarUrl);
            }
        }
        if (user.getWechatBoundAt() == null) {
            user.setWechatBoundAt(LocalDateTime.now());
        }
        userRepository.save(user);
    }

    private List<String> subscribeTemplateIds() {
        LinkedHashSet<String> templateIds = new LinkedHashSet<>();
        String disciplineTemplateId = weChatMiniProgramService.disciplineTemplateId();
        if (!disciplineTemplateId.isBlank()) {
            templateIds.add(disciplineTemplateId);
        }
        String gradeTemplateId = weChatMiniProgramService.gradeTemplateId();
        if (!gradeTemplateId.isBlank()) {
            templateIds.add(gradeTemplateId);
        }
        return List.copyOf(templateIds);
    }
}
