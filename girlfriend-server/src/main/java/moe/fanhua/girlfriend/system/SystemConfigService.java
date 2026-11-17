package moe.fanhua.girlfriend.system;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.Optional;

/**
 * 系统配置读写，带默认值。配置项在 Flyway V2 中已种下。
 */
@Service
public class SystemConfigService {

    public static final String PROACTIVE_DAILY_LIMIT = "proactive.daily_limit";
    public static final String PROACTIVE_QUIET_START = "proactive.quiet_start";
    public static final String PROACTIVE_QUIET_END = "proactive.quiet_end";
    public static final String PROACTIVE_GLOBAL_PAUSED = "proactive.global_paused";
    public static final String EMOTION_ENABLED = "emotion.enabled";

    private final SystemConfigRepository repository;

    public SystemConfigService(SystemConfigRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public String get(String key, String defaultValue) {
        return repository.findByConfigKey(key)
                .map(SystemConfigEntity::getConfigValue)
                .filter(v -> !v.isBlank())
                .orElse(defaultValue);
    }

    @Transactional
    public void put(String key, String value) {
        Optional<SystemConfigEntity> existing = repository.findByConfigKey(key);
        if (existing.isPresent()) {
            SystemConfigEntity entity = existing.get();
            entity.setConfigValue(value);
            repository.save(entity);
        } else {
            // 配置项可能未在种子数据里，必须支持插入，否则像 global_paused 这类新增开关会静默失效
            repository.save(SystemConfigEntity.create(key, value, "STRING"));
        }
    }

    public int dailyLimit() {
        try {
            return Integer.parseInt(get(PROACTIVE_DAILY_LIMIT, "3"));
        } catch (NumberFormatException ex) {
            return 3;
        }
    }

    public boolean globalPaused() {
        return Boolean.parseBoolean(get(PROACTIVE_GLOBAL_PAUSED, "false"));
    }

    public LocalTime quietStart() {
        return parseTime(get(PROACTIVE_QUIET_START, "23:00"), LocalTime.of(23, 0));
    }

    public LocalTime quietEnd() {
        return parseTime(get(PROACTIVE_QUIET_END, "08:00"), LocalTime.of(8, 0));
    }

    private LocalTime parseTime(String value, LocalTime fallback) {
        try {
            return LocalTime.parse(value);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }
}
