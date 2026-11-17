package moe.fanhua.girlfriend.security;

import moe.fanhua.girlfriend.audit.AuditService;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PasswordControllerTest {

    private AdminUserRepository repository;
    private PasswordEncoder encoder;
    private PasswordController controller;
    private AdminUserEntity admin;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        repository = mock(AdminUserRepository.class);
        encoder = mock(PasswordEncoder.class);
        controller = new PasswordController(repository, encoder, mock(AuditService.class));

        admin = mock(AdminUserEntity.class);
        when(admin.getPasswordHash()).thenReturn("old-hash");
        when(repository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        auth = new UsernamePasswordAuthenticationToken("admin", null, List.of());
    }

    @Test
    void changesPasswordWithCorrectCurrent() {
        when(encoder.matches("old-pass", "old-hash")).thenReturn(true);
        when(encoder.encode("new-password-123")).thenReturn("new-hash");

        controller.change(auth, new PasswordController.ChangeRequest("old-pass", "new-password-123"));

        verify(admin).setPasswordHash("new-hash");
        verify(repository).save(admin);
    }

    @Test
    void rejectsWrongCurrentPassword() {
        when(encoder.matches(anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> controller.change(auth,
                new PasswordController.ChangeRequest("wrong", "new-password-123")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("当前密码不正确");
    }

    @Test
    void rejectsShortNewPassword() {
        when(encoder.matches(anyString(), anyString())).thenReturn(true);

        assertThatThrownBy(() -> controller.change(auth,
                new PasswordController.ChangeRequest("old-pass", "short")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少 10 位");
    }
}
