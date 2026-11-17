package moe.fanhua.girlfriend.proactive;

import java.time.Instant;

/**
 * 主动任务对外视图。
 */
public record TaskView(
        String publicId,
        String type,
        String cronExpr,
        Instant runAt,
        String timezone,
        String messageTemplate,
        String generationMode,
        String aiPrompt,
        boolean enabled,
        boolean paused,
        Instant nextRunAt,
        Instant lastRunAt) {

    public static TaskView of(ScheduledTaskEntity e) {
        return new TaskView(e.getPublicId(), e.getType().name(), e.getCronExpr(), e.getRunAt(),
                e.getTimezone(), e.getMessageTemplate(), e.getGenerationMode(), e.getAiPrompt(),
                e.isEnabled(), e.isPaused(), e.getNextRunAt(), e.getLastRunAt());
    }
}
