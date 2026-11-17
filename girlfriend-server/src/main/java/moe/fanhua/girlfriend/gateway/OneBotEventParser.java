package moe.fanhua.girlfriend.gateway;

import moe.fanhua.girlfriend.conversation.InboundMessage;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * OneBot 11 事件解析：只接受私聊文本消息，其余一律忽略。
 */
@Component
public class OneBotEventParser {

    @SuppressWarnings("unchecked")
    public Optional<InboundMessage> parse(Map<String, Object> event) {
        if (event == null) {
            return Optional.empty();
        }
        if (!"message".equals(event.get("post_type")) || !"private".equals(event.get("message_type"))) {
            return Optional.empty();
        }
        Object messageId = event.get("message_id");
        Object userId = event.get("user_id");
        if (messageId == null || userId == null) {
            return Optional.empty();
        }
        String text = extractText(event.get("message"));
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String senderName = "";
        if (event.get("sender") instanceof Map<?, ?> sender && sender.get("nickname") instanceof String nick) {
            senderName = nick;
        }
        Instant occurredAt = Instant.now();
        if (event.get("time") instanceof Number epochSeconds) {
            occurredAt = Instant.ofEpochSecond(epochSeconds.longValue());
        }
        return Optional.of(new InboundMessage(
                InboundMessage.CHANNEL_QQ,
                String.valueOf(messageId),
                String.valueOf(userId),
                senderName,
                text.strip(),
                occurredAt));
    }

    @SuppressWarnings("unchecked")
    private String extractText(Object message) {
        if (message instanceof String s) {
            return stripCqCodes(s);
        }
        if (message instanceof List<?> segments) {
            StringBuilder sb = new StringBuilder();
            for (Object segment : segments) {
                if (segment instanceof Map<?, ?> map && "text".equals(map.get("type"))
                        && map.get("data") instanceof Map<?, ?> data
                        && data.get("text") instanceof String t) {
                    sb.append(t);
                }
            }
            return sb.toString();
        }
        return null;
    }

    /** 去掉 CQ 码（图片/表情等非文本段），避免把控制串当成正文。 */
    private String stripCqCodes(String raw) {
        return raw.replaceAll("\\[CQ:[^]]*]", "").strip();
    }
}
