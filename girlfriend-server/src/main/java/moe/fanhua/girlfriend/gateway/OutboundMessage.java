package moe.fanhua.girlfriend.gateway;

/**
 * 待发送的归一化消息。
 */
public record OutboundMessage(String channel, String recipientId, String text) {
}
