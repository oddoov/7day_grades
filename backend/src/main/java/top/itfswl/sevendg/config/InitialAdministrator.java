package top.itfswl.sevendg.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.UserRepository;

import java.nio.charset.StandardCharsets;

/** Initialize an empty database once. Never overwrite an existing user or reset their password. */
@Component
@RequiredArgsConstructor
public class InitialAdministrator implements ApplicationRunner {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final Environment environment;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() != 0) return;
        String password = environment.getProperty("BOOTSTRAP_ADMIN_PASSWORD");
        if (password == null || password.isBlank() || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("空数据库首次启动需设置 BOOTSTRAP_ADMIN_PASSWORD，至少 12 个字符，最多 72 个 UTF-8 字节。");
        }
        UserEntity admin = new UserEntity();
        admin.setUsername("admin");
        admin.setDisplayName("系统管理员");
        admin.setRoleType(RoleType.ADMIN);
        admin.setEnabled(true);
        admin.setPasswordHash(encoder.encode(password));
        users.save(admin);
    }
}
