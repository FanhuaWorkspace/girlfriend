package moe.fanhua.girlfriend.gateway;

import moe.fanhua.girlfriend.conversation.InboundMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 模拟真人打字：先置"输入中"状态，再按回复长度等待一段时间才发送。
 * 目的是让回复节奏更自然，而不是秒回。
 */
@Component
public class HumanTyping {

    private static final Logger log = LoggerFactory.getLogger(HumanTyping.class);

    private final boolean enabled;
    private final long baseMs;
    private final long perCharMs;
    private final long maxMs;
    private final boolean typingStatus;

    public HumanTyping(@Value("${app.humanize.enabled:true}") boolean enabled,
                       @Value("${app.humanize.base-ms:600}") long baseMs,
                       @Value("${app.humanize.per-char-ms:35}") long perCharMs,
                       @Value("${app.humanize.max-ms:6000}") long maxMs,
                       @Value("${app.humanize.typing-status:true}") boolean typingStatus) {
        this.enabled = enabled;
        this.baseMs = baseMs;
        this.perCharMs = perCharMs;
        this.maxMs = maxMs;
        this.typingStatus = typingStatus;
    }

    /** 纯函数，便于单测：base + 字数 × 每字毫秒，封顶 max。 */
    static long computeDelay(int length, long baseMs, long perCharMs, long maxMs) {
        long delay = baseMs + Math.max(0, length) * perCharMs;
        return Math.min(Math.max(delay, 0), maxMs);
    }

    public long delayMillis(String reply) {
        return computeDelay(reply == null ? 0 : reply.length(), baseMs, perCharMs, maxMs);
    }

    /**
     * 先标记"正在输入"，再等待模拟时长。任何失败都不影响正常发送。
     */
    public void simulate(MessagingGateway gateway, InboundMessage message, String reply) {
        if (!enabled) {
            return;
        }
        if (typingStatus && gateway != null && message != null) {
            try {
                gateway.typing(message.senderId());
            } catch (RuntimeException ex) {
                log.debug("typing status failed: {}", ex.getMessage());
            }
        }
        long delay = delayMillis(reply);
        if (delay <= 0) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
