package moe.fanhua.girlfriend.gateway;

/**
 * 发送结果。
 */
public record SendResult(boolean success, String errorCode, String errorMessage) {

    public static SendResult ok() {
        return new SendResult(true, null, null);
    }

    public static SendResult failed(String code, String message) {
        return new SendResult(false, code, message);
    }
}
