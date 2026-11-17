package moe.fanhua.girlfriend.memory;

/**
 * 从一句用户消息中抽取出的候选记忆（尚未入库）。
 */
public record MemoryCandidate(
        MemoryType type,
        String content,
        double importance,
        double confidence,
        boolean sensitive) {
}
