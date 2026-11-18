package moe.fanhua.girlfriend.memory;

import java.util.Map;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.conversation.PrimaryUserResolver;
import moe.fanhua.girlfriend.conversation.UserRepository;
import moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端记忆接口（P7）。JWT 保护；内部代理到 memory-service。
 * scope 由服务端根据当前用户解析，前端无法指定。
 */
@RestController
@RequestMapping("/api/v1/memory")
public class MemoryAdminController {

    private final ObjectProvider<MemoryRemoteClient> clientProvider;
    private final PrimaryUserResolver primaryUserResolver;
    private final UserRepository userRepository;

    public MemoryAdminController(ObjectProvider<MemoryRemoteClient> clientProvider,
                                 PrimaryUserResolver primaryUserResolver,
                                 UserRepository userRepository) {
        this.clientProvider = clientProvider;
        this.primaryUserResolver = primaryUserResolver;
        this.userRepository = userRepository;
    }

    public record ReviewRequest(String reason) {
    }

    public record PurgeRequest(String confirm) {
    }

    public record EditRequest(String content, Integer expectedVersion, String reason) {
    }

    /** 编辑记忆内容：走版本 + 重新审核（乐观锁）。 */
    @org.springframework.web.bind.annotation.PutMapping("/records/{publicId}")
    public ApiResponse<Map> edit(@PathVariable String publicId,
                                 @org.springframework.web.bind.annotation.RequestBody EditRequest request) {
        if (request == null || request.content() == null || request.content().isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "内容不能为空");
        }
        if (request.expectedVersion() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少 expectedVersion");
        }
        String json = client().updateMemory(scope(), publicId, request.content(),
                request.expectedVersion(), request.reason());
        audit("MEMORY_EDIT", publicId);
        return ApiResponse.ok(read(json));
    }

    /**
     * 清空所有记忆（不可逆）。必须显式传 confirm=PURGE，避免误调用。
     */
    @PostMapping("/records/purge")
    public ApiResponse<Map> purge(@RequestBody(required = false) PurgeRequest request) {
        if (request == null || !"PURGE".equals(request.confirm())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "必须传 confirm=PURGE 才能清空所有记忆");
        }
        Map<String, Object> result = read(client().purgeAll(scope(), "PURGE"));
        org.slf4j.LoggerFactory.getLogger(MemoryAdminController.class)
                .warn("memory purge executed scope={} result={}", scope(), result);
        return ApiResponse.ok(result);
    }

    @GetMapping("/stats")
    public ApiResponse<Map> stats() {
        return ApiResponse.ok(read(client().stats()));
    }

    @GetMapping("/records")
    public ApiResponse<Map> records(@RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(read(client().listMemories(scope(), status, Math.min(Math.max(limit, 1), 200))));
    }

    @GetMapping("/records/{publicId}/timeline")
    public ApiResponse<Map> timeline(@PathVariable String publicId) {
        return ApiResponse.ok(read(client().getTimelineJson(scope(), publicId)));
    }

    @PostMapping("/records/{publicId}/approve")
    public ApiResponse<Void> approve(@PathVariable String publicId, @RequestBody(required = false) ReviewRequest request) {
        client().approve(scope(), publicId, request == null ? null : request.reason());
        audit("MEMORY_APPROVE", publicId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/records/{publicId}/reject")
    public ApiResponse<Void> reject(@PathVariable String publicId, @RequestBody(required = false) ReviewRequest request) {
        client().reject(scope(), publicId, request == null ? null : request.reason());
        audit("MEMORY_REJECT", publicId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/outbox/dead")
    public ApiResponse<Map> deadEvents(@RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(read(client().deadEvents(limit)));
    }

    @PostMapping("/outbox/retry-dead")
    public ApiResponse<Void> retryDead() {
        client().retryDead();
        audit("MEMORY_OUTBOX_RETRY", "-");
        return ApiResponse.ok(null);
    }

    private MemoryRemoteClient client() {
        MemoryRemoteClient client = clientProvider.getIfAvailable();
        if (client == null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "记忆服务未启用");
        }
        return client;
    }

    private String scope() {
        Long userId = primaryUserResolver.resolve()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "还没有用户"));
        return userRepository.findById(userId)
                .map(moe.fanhua.girlfriend.conversation.UserEntity::getPublicId)
                .orElse(String.valueOf(userId));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> read(String json) {
        try {
            return JsonCodec.read(json, Map.class);
        } catch (RuntimeException ex) {
            throw new BusinessException(ErrorCode.UPSTREAM_ERROR, "记忆服务返回无法解析");
        }
    }

    private void audit(String action, String target) {
        // 写操作审计由 AuditInterceptor 统一记录 HTTP 方法+路径，这里补充业务语义
        org.slf4j.LoggerFactory.getLogger(MemoryAdminController.class)
                .info("memory admin action={} target={}", action, target);
    }
}
