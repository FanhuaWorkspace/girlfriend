package moe.fanhua.girlfriend.memory;

import java.time.Instant;

/**
 * 记忆对外视图。
 */
public record MemoryView(
        String publicId,
        String type,
        String content,
        double importance,
        double confidence,
        String status,
        boolean enabled,
        boolean sensitive,
        Instant expiresAt,
        Instant createdAt,
        Instant updatedAt) {

    public static MemoryView of(MemoryEntity e) {
        return new MemoryView(
                e.getPublicId(),
                e.getType(),
                e.getContent(),
                e.getImportance().doubleValue(),
                e.getConfidence().doubleValue(),
                e.getStatus(),
                e.isEnabled(),
                e.isSensitive(),
                e.getExpiresAt(),
                e.getCreatedAt(),
                e.getUpdatedAt());
    }
}
