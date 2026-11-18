package moe.fanhua.girlfriend.gateway;

import java.util.ArrayList;
import java.util.List;

/**
 * 把模型回复拆成多条短消息，模拟真人连发。
 *
 * 规则：
 * 1. 模型按提示用 ||| 分隔（条数由模型决定）；
 * 2. 若模型没加分隔但回复很长，按句末标点切成 ≤ maxLen 的片段兜底；
 * 3. 最多保留 maxSegments 条，避免刷屏。
 */
public final class ChatMessageSplitter {

    /** 模型分条标记 */
    public static final String MARKER = "|||";

    private static final int FALLBACK_TRIGGER = 80;
    private static final int DEFAULT_MAX_LEN = 40;
    private static final int DEFAULT_MAX_SEGMENTS = 5;

    private ChatMessageSplitter() {
    }

    public static List<String> split(String reply) {
        return split(reply, DEFAULT_MAX_LEN, DEFAULT_MAX_SEGMENTS);
    }

    public static List<String> split(String reply, int maxLen, int maxSegments) {
        List<String> parts = new ArrayList<>();
        if (reply == null || reply.isBlank()) {
            return parts;
        }

        if (reply.contains(MARKER)) {
            for (String piece : reply.split("\\|\\|\\|")) {
                String trimmed = piece.strip();
                if (!trimmed.isEmpty()) {
                    parts.add(trimmed);
                }
            }
        } else {
            parts.add(reply.strip());
        }

        // 兜底：没分条但太长 → 按句末标点切
        List<String> normalized = new ArrayList<>();
        for (String part : parts) {
            if (part.length() > FALLBACK_TRIGGER) {
                normalized.addAll(splitBySentence(part, maxLen));
            } else {
                normalized.add(part);
            }
        }

        return normalized.stream()
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .limit(Math.max(1, maxSegments))
                .toList();
    }

    private static List<String> splitBySentence(String text, int maxLen) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            current.append(c);
            boolean sentenceEnd = c == '。' || c == '！' || c == '？' || c == '…' || c == '\n';
            if ((sentenceEnd && current.length() > 0) || current.length() >= maxLen) {
                result.add(current.toString().strip());
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString().strip());
        }
        return result;
    }
}
