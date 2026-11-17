package moe.fanhua.girlfriend.memory;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 记忆检索：关键词重合 + 重要性 + 时间衰减。
 *
 * 过滤规则（必须）：status=ACTIVE、enabled=true、未过期、非敏感。
 * 敏感记忆即使被批准也不自动注入 Prompt，避免证件号/地址进入模型上下文。
 */
@Component
public class MemoryRetriever {

    private final MemoryRepository repository;

    public MemoryRetriever(MemoryRepository repository) {
        this.repository = repository;
    }

    public List<String> retrieve(Long userId, String query, int topK) {
        if (userId == null) {
            return List.of();
        }
        Instant now = Instant.now();
        List<MemoryEntity> pool = repository
                .findTop200ByUserIdAndStatusAndEnabledTrueOrderByUpdatedAtDesc(userId, MemoryStatus.ACTIVE.name());

        record Scored(MemoryEntity memory, double score) {
        }

        List<Scored> scored = new ArrayList<>();
        for (MemoryEntity m : pool) {
            // 防御性过滤：即使上层查询放宽，删除/禁用/敏感/过期的记忆也绝不进入 Prompt
            if (!MemoryStatus.ACTIVE.name().equals(m.getStatus()) || !m.isEnabled()) {
                continue;
            }
            if (m.isSensitive()) {
                continue;
            }
            if (m.getExpiresAt() != null && m.getExpiresAt().isBefore(now)) {
                continue;
            }
            double keyword = keywordScore(query, m.getContent());
            if (keyword <= 0 && scored.size() > topK) {
                continue;
            }
            double importance = m.getImportance().doubleValue();
            double recency = recency(m.getUpdatedAt(), now);
            double score = keyword * 0.60 + importance * 0.25 + recency * 0.15;
            if (keyword > 0 || importance >= 0.8) {
                scored.add(new Scored(m, score));
            }
        }

        return scored.stream()
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(Math.max(1, topK))
                .map(s -> s.memory().getContent())
                .toList();
    }

    /** 中文场景用 2-gram 重合度近似相关性。 */
    double keywordScore(String query, String content) {
        if (query == null || query.isBlank() || content == null) {
            return 0;
        }
        Set<String> q = shingles(query);
        if (q.isEmpty()) {
            return 0;
        }
        Set<String> c = shingles(content);
        long hit = q.stream().filter(c::contains).count();
        return (double) hit / q.size();
    }

    private Set<String> shingles(String text) {
        String cleaned = text.replaceAll("[\\s\\p{Punct}，。！？、；：“”‘’（）]", "");
        Set<String> set = new LinkedHashSet<>();
        if (cleaned.length() < 2) {
            if (!cleaned.isEmpty()) {
                set.add(cleaned);
            }
            return set;
        }
        for (int i = 0; i < cleaned.length() - 1; i++) {
            set.add(cleaned.substring(i, i + 2));
        }
        return set;
    }

    private double recency(Instant updatedAt, Instant now) {
        if (updatedAt == null) {
            return 0;
        }
        long days = Duration.between(updatedAt, now).toDays();
        return Math.exp(-Math.max(0, days) / 30.0);
    }
}
