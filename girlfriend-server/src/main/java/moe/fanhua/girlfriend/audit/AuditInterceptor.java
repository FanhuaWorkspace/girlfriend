package moe.fanhua.girlfriend.audit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;

/**
 * 通用写操作审计：对所有 /api/v1/** 的写请求记录方法、路径与结果。
 * 细粒度业务事件（如登录、改密）由业务代码显式记录，两者互补。
 */
@Component
public class AuditInterceptor implements HandlerInterceptor {

    private final AuditService auditService;

    public AuditInterceptor(AuditService auditService) {
        this.auditService = auditService;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        String method = request.getMethod();
        if (!("POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method)
                || "PATCH".equals(method))) {
            return;
        }
        String path = request.getRequestURI();
        if (path == null || path.contains("/gateway/")) {
            return;
        }
        String result = ex == null ? "HTTP_" + response.getStatus() : "EXCEPTION";
        try {
            // 列宽有限：截断；且审计失败绝不影响业务响应
            auditService.record(truncate(method + " " + path, 200), "API", truncate(path, 200),
                    Map.of("query", String.valueOf(request.getQueryString())), truncate(result, 32));
        } catch (RuntimeException ignored) {
            // 忽略审计异常
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
