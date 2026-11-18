package moe.fanhua.girlfriend.gateway;

import java.util.Random;
import java.util.Set;

import moe.fanhua.girlfriend.conversation.InboundMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 模拟真人打字：先置"输入中"状态，再按回复长度等待。
 *
 * 节奏按真人中文输入估算（约 120 字/分钟）：
 * - 基础 800ms（看到消息 + 思考）
 * - 每字约 500ms
 * - 标点处额外停顿 400ms
 * - 每次 ±30% 随机抖动，避免机械化
 * - 封顶 20 秒
 */
@Component
public class HumanTyping {

    private static final Logger log = LoggerFactory.getLogger(HumanTyping.class);

    /** 需要额外停顿的标点 */
    private static final Set<Character> PAUSES = Set.of(
            '，', '。', '！', '？', '…', '、', '；', '：', ',', '.', '!', '?', ';', ':');

    private final boolean enabled;
    private final long baseMs;
    private final long perCharMs;
    private final long punctuationPauseMs;
    private final double jitter;
    private final long maxMs;
    private final boolean typingStatus;
    private final Random random = new Random();

    public HumanTyping(@Value("${app.humanize.enabled:true}") boolean enabled,
                       @Value("${app.humanize.base-ms:800}") long baseMs,
                       @Value("${app.humanize.per-char-ms:500}") long perCharMs,
                       @Value("${app.humanize.punctuation-pause-ms:400}") long punctuationPauseMs,
                       @Value("${app.humanize.jitter:0.3}") double jitter,
                       @Value("${app.humanize.max-ms:20000}") long maxMs,
                       @Value("${app.humanize.typing-status:true}") boolean typingStatus) {
        this.enabled = enabled;
        this.baseMs = baseMs;
        this.perCharMs = perCharMs;
        this.punctuationPauseMs = punctuationPauseMs;
        this.jitter = Math.max(0, Math.min(jitter, 0.9));
        this.maxMs = maxMs;
        this.typingStatus = typingStatus;
    }

    /** 纯函数（不含抖动），便于单测。 */
    static long computeDelay(int length, int pauses, long baseMs, long perCharMs, long pauseMs, long maxMs) {
        long delay = baseMs + Math.max(0, length) * perCharMs + Math.max(0, pauses) * pauseMs;
        return Math.min(Math.max(delay, 0), maxMs);
    }

    static int countPauses(String reply) {
        if (reply == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < reply.length(); i++) {
            if (PAUSES.contains(reply.charAt(i))) {
                count++;
            }
        }
        return count;
    }

    /** 实际等待时长（含随机抖动）。 */
    public long delayMillis(String reply) {
        int length = reply == null ? 0 : reply.length();
        long base = computeDelay(length, countPauses(reply), baseMs, perCharMs, punctuationPauseMs, maxMs);
        if (jitter <= 0) {
            return base;
        }
        double factor = 1.0 + (random.nextDouble() * 2 - 1) * jitter;
        return Math.min(Math.max((long) (base * factor), 0), maxMs);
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
