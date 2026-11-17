package moe.fanhua.girlfriend.security;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理端登录。连续 5 次失败锁定 15 分钟（简单内存实现，单实例足够）。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final int MAX_FAILURES = 5;
    private static final long LOCK_SECONDS = 900;

    private final AdminUserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final moe.fanhua.girlfriend.audit.AuditService auditService;

    private final Map<String, FailState> failures = new ConcurrentHashMap<>();

    public AuthController(AdminUserRepository repository, PasswordEncoder passwordEncoder, JwtService jwtService,
                          moe.fanhua.girlfriend.audit.AuditService auditService) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    public record LoginRequest(String username, String password) {
    }

    private record FailState(int count, Instant lockedUntil) {
    }

    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody LoginRequest request) {
        String username = request.username() == null ? "" : request.username().trim();
        String password = request.password() == null ? "" : request.password();

        FailState state = failures.get(username);
        if (state != null && state.lockedUntil() != null && state.lockedUntil().isAfter(Instant.now())) {
            throw new BusinessException(ErrorCode.RATE_LIMITED, "失败次数过多，请 15 分钟后再试");
        }

        AdminUserEntity user = repository.findByUsername(username).orElse(null);
        if (user == null || !user.isEnabled() || !passwordEncoder.matches(password, user.getPasswordHash())) {
            recordFailure(username);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }

        failures.remove(username);
        String token = jwtService.issue(username);
        auditService.recordAs(username, "LOGIN", "ADMIN", username, null, "SUCCESS");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("accessToken", token);
        data.put("tokenType", "Bearer");
        data.put("expiresIn", jwtService.ttlSeconds());
        data.put("username", username);
        return ApiResponse.ok(data);
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me(org.springframework.security.core.Authentication authentication) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("username", authentication == null ? null : authentication.getName());
        data.put("role", "ADMIN");
        return ApiResponse.ok(data);
    }

    private void recordFailure(String username) {
        failures.compute(username, (k, old) -> {
            int count = (old == null ? 0 : old.count()) + 1;
            Instant lockedUntil = count >= MAX_FAILURES ? Instant.now().plusSeconds(LOCK_SECONDS) : null;
            return new FailState(count, lockedUntil);
        });
    }
}
