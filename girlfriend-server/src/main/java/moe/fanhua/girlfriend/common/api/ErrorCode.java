package moe.fanhua.girlfriend.common.api;

import org.springframework.http.HttpStatus;

/**
 * 统一错误码。HTTP 状态与业务码分离：业务码稳定，HTTP 状态用于传输层语义。
 */
public enum ErrorCode {

    OK(HttpStatus.OK, "OK", "success"),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "参数校验失败"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "未认证或凭证已失效"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "FORBIDDEN", "无权限"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "NOT_FOUND", "资源不存在"),
    CONFLICT(HttpStatus.CONFLICT, "CONFLICT", "状态冲突"),
    BUSINESS_RULE_VIOLATION(HttpStatus.UNPROCESSABLE_ENTITY, "BUSINESS_RULE_VIOLATION", "业务规则不满足"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "请求过于频繁"),
    UPSTREAM_ERROR(HttpStatus.BAD_GATEWAY, "UPSTREAM_ERROR", "上游服务异常"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "依赖服务不可用"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "服务器内部错误");

    private final HttpStatus status;
    private final String code;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String code, String defaultMessage) {
        this.status = status;
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
