package moe.fanhua.girlfriend.security;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthControllerTest {

    private AdminUserRepository repository;
    private PasswordEncoder encoder;
    private AuthController controller;
    private AdminUserEntity admin;

    @BeforeEach
    void setUp() {
        repository = mock(AdminUserRepository.class);
        encoder = mock(PasswordEncoder.class);
        JwtService jwtService = mock(JwtService.class);
        when(jwtService.issue(anyString())).thenReturn("token-123");
        when(jwtService.ttlSeconds()).thenReturn(7200L);
        controller = new AuthController(repository, encoder, jwtService, mock(moe.fanhua.girlfriend.audit.AuditService.class));

        admin = mock(AdminUserEntity.class);
        when(admin.getUsername()).thenReturn("admin");
        when(admin.getPasswordHash()).thenReturn("hash");
        when(admin.isEnabled()).thenReturn(true);
    }

    @Test
    void loginSucceedsWithCorrectPassword() {
        when(repository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(encoder.matches("pw", "hash")).thenReturn(true);

        ApiResponse<Map<String, Object>> response = controller.login(new AuthController.LoginRequest("admin", "pw"));

        assertThat(response.code()).isEqualTo("OK");
        assertThat(response.data()).containsEntry("accessToken", "token-123");
        assertThat(response.data()).containsEntry("username", "admin");
    }

    @Test
    void loginFailsWithWrongPassword() {
        when(repository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(encoder.matches("bad", "hash")).thenReturn(false);

        assertThatThrownBy(() -> controller.login(new AuthController.LoginRequest("admin", "bad")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户名或密码错误");
    }

    @Test
    void loginFailsForUnknownUser() {
        when(repository.findByUsername("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.login(new AuthController.LoginRequest("nobody", "pw")))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void locksAfterFiveFailures() {
        when(repository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(encoder.matches(anyString(), anyString())).thenReturn(false);

        for (int i = 0; i < 5; i++) {
            try {
                controller.login(new AuthController.LoginRequest("admin", "bad"));
            } catch (BusinessException ignored) {
                // 预期失败
            }
        }

        assertThatThrownBy(() -> controller.login(new AuthController.LoginRequest("admin", "bad")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("失败次数过多");
    }
}

