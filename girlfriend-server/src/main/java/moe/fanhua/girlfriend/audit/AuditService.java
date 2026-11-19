package moe.fanhua.girlfriend.audit;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 审计记录。记录失败不影响主流程。
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String targetType, String targetId, Map<String, Object> detail, String result) {
        String actor = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()) {
            actor = auth.getName();
        }
        recordAs(actor, action, targetType, targetId, detail, result);
    }

    /** 显式指定操作者（例如登录成功时还没有 SecurityContext）。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAs(String actor, String action, String targetType, String targetId,
                         Map<String, Object> detail, String result) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("actor", actor == null ? "anonymous" : actor);
            if (detail != null) {
                payload.putAll(detail);
            }
            repository.saveAndFlush(AuditLogEntity.of(action, targetType, targetId,
                    JsonCodec.write(payload), result));
        } catch (RuntimeException ex) {
            // 审计失败不回滚业务
        }
    }

    @Transactional(readOnly = true)
    public List<AuditView> list() {
        return repository.findTop100ByOrderByIdDesc().stream()
                .map(e -> new AuditView(e.getAction(), e.getTargetType(), e.getTargetId(),
                        e.getDetail(), e.getResult(), e.getCreatedAt()))
                .toList();
    }

    public record AuditView(String action, String targetType, String targetId,
                            String detail, String result, java.time.Instant createdAt) {
    }
}
