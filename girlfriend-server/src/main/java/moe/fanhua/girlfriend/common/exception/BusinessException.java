package moe.fanhua.girlfriend.common.exception;

import moe.fanhua.girlfriend.common.api.ErrorCode;

/**
 * 业务异常。由 GlobalExceptionHandler 统一转换为 ApiResponse。
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.defaultMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
