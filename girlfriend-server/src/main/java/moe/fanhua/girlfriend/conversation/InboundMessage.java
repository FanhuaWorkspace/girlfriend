package moe.fanhua.girlfriend.conversation;

import java.time.Instant;

/**
 * 归一化入站消息。业务核心只认这个结构，不认 QQ 协议。
 */
public record InboundMessage(
        String channel,
        String externalId,
        String senderId,
        String senderName,
        String text,
        Instant occurredAt) {

    public static final String CHANNEL_QQ = "QQ";

    public static InboundMessage qq(String messageId, String qqNumber, String senderName, String text) {
        return new InboundMessage(CHANNEL_QQ, messageId, qqNumber, senderName, text, Instant.now());
    }
}
