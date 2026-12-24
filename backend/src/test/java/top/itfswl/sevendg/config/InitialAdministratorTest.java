package top.itfswl.sevendg.config;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.UserRepository;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InitialAdministratorTest {
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final MockEnvironment env = new MockEnvironment();
    private final InitialAdministrator runner = new InitialAdministrator(users, encoder, env);

    @Test void requiresExplicitPasswordForEmptyDatabase() {
        assertThrows(IllegalStateException.class, () -> runner.run(null));
        for (String invalid : new String[]{"short", " ".repeat(20), "密".repeat(25)}) {
            env.setProperty("BOOTSTRAP_ADMIN_PASSWORD", invalid);
            assertThrows(IllegalStateException.class, () -> runner.run(null));
        }
        verify(users, never()).save(any());
    }

    @Test void neverResetsExistingUsers() {
        when(users.count()).thenReturn(1L);
        runner.run(null);
        env.setProperty("BOOTSTRAP_ADMIN_PASSWORD", UUID.randomUUID().toString());
        runner.run(null);
        verify(users, never()).save(any());
    }

    @Test void savesOneEnabledAdminWithBcryptHash() {
        String password = UUID.randomUUID().toString();
        env.setProperty("BOOTSTRAP_ADMIN_PASSWORD", password);
        runner.run(null);
        var captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(users).save(captor.capture());
        UserEntity account = captor.getValue();
        assertEquals("admin", account.getUsername());
        assertEquals(RoleType.ADMIN, account.getRoleType());
        assertTrue(account.isEnabled());
        assertNotEquals(password, account.getPasswordHash());
        assertTrue(encoder.matches(password, account.getPasswordHash()));
    }
}
