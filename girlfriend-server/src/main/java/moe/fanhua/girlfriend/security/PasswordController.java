package moe.fanhua.girlfriend.security;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 修改管理员密码。需要旧密码，改完记录审计。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class PasswordController {

    private final AdminUserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final moe.fanhua.girlfriend.audit.AuditService auditService;

    public PasswordController(AdminUserRepository repository, PasswordEncoder passwordEncoder,
                              moe.fanhua.girlfriend.audit.AuditService auditService) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    public record ChangeRequest(String currentPassword, String newPassword) {
    }

    @PostMapping("/password")
    public ApiResponse<Void> change(Authentication authentication, @RequestBody ChangeRequest request) {
        String username = authentication == null ? null : authentication.getName();
        if (username == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "未登录");
        }
        AdminUserEntity user = repository.findByUsername(username)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "账号不存在"));

        if (request.currentPassword() == null
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "当前密码不正确");
        }
        String next = request.newPassword() == null ? "" : request.newPassword().trim();
        if (next.length() < 10) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "新密码至少 10 位");
        }
        user.setPasswordHash(passwordEncoder.encode(next));
        repository.save(user);
        auditService.record("CHANGE_PASSWORD", "ADMIN", username, null, "SUCCESS");
        return ApiResponse.ok(null);
    }
}
