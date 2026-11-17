package moe.fanhua.girlfriend.proactive;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "scheduled_tasks")
public class ScheduledTaskEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26)
    private String publicId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "type", nullable = false, length = 32)
    private String type;

    @Column(name = "cron_expr", length = 128)
    private String cronExpr;

    @Column(name = "run_at")
    private Instant runAt;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @Column(name = "message_template", nullable = false, columnDefinition = "text")
    private String messageTemplate;

    @Column(name = "generation_mode", nullable = false, length = 16)
    private String generationMode = "TEMPLATE";

    @Column(name = "ai_prompt", length = 255)
    private String aiPrompt;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "paused", nullable = false)
    private boolean paused;

    @Column(name = "next_run_at")
    private Instant nextRunAt;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ScheduledTaskEntity() {
    }

    public static ScheduledTaskEntity create(String publicId, Long userId, TaskType type, String cronExpr,
                                             Instant runAt, String timezone, String template, Instant nextRunAt) {
        return create(publicId, userId, type, cronExpr, runAt, timezone, template, "TEMPLATE", null, nextRunAt);
    }

    public static ScheduledTaskEntity create(String publicId, Long userId, TaskType type, String cronExpr,
                                             Instant runAt, String timezone, String template,
                                             String generationMode, String aiPrompt, Instant nextRunAt) {
        ScheduledTaskEntity e = new ScheduledTaskEntity();
        e.publicId = publicId;
        e.userId = userId;
        e.type = type.name();
        e.cronExpr = cronExpr;
        e.runAt = runAt;
        e.timezone = timezone;
        e.messageTemplate = template;
        e.generationMode = generationMode == null || generationMode.isBlank() ? "TEMPLATE" : generationMode;
        e.aiPrompt = aiPrompt;
        e.enabled = true;
        e.paused = false;
        e.nextRunAt = nextRunAt;
        e.createdAt = Instant.now();
        e.updatedAt = e.createdAt;
        return e;
    }

    public Long getId() {
        return id;
    }

    public String getPublicId() {
        return publicId;
    }

    public Long getUserId() {
        return userId;
    }

    public TaskType getType() {
        return TaskType.valueOf(type);
    }

    public String getCronExpr() {
        return cronExpr;
    }

    public Instant getRunAt() {
        return runAt;
    }

    public String getTimezone() {
        return timezone;
    }

    public String getMessageTemplate() {
        return messageTemplate;
    }

    public String getGenerationMode() {
        return generationMode;
    }

    public String getAiPrompt() {
        return aiPrompt;
    }

    public boolean isAiGenerated() {
        return "AI".equals(generationMode);
    }

    public void setGenerationMode(String generationMode) {
        this.generationMode = generationMode;
        this.updatedAt = Instant.now();
    }

    public void setAiPrompt(String aiPrompt) {
        this.aiPrompt = aiPrompt;
        this.updatedAt = Instant.now();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isPaused() {
        return paused;
    }

    public Instant getNextRunAt() {
        return nextRunAt;
    }

    public Instant getLastRunAt() {
        return lastRunAt;
    }

    public void setNextRunAt(Instant nextRunAt) {
        this.nextRunAt = nextRunAt;
        this.updatedAt = Instant.now();
    }

    public void markRun(Instant at) {
        this.lastRunAt = at;
        this.updatedAt = at;
    }

    public void setTemplate(String template) {
        this.messageTemplate = template;
        this.updatedAt = Instant.now();
    }

    public void setCronExpr(String cronExpr) {
        this.cronExpr = cronExpr;
        this.updatedAt = Instant.now();
    }

    public void pause() {
        this.paused = true;
        this.updatedAt = Instant.now();
    }

    public void resume() {
        this.paused = false;
        this.updatedAt = Instant.now();
    }

    public void disable() {
        this.enabled = false;
        this.updatedAt = Instant.now();
    }

    public void enableTask() {
        this.enabled = true;
        this.updatedAt = Instant.now();
    }

    public void complete() {
        this.enabled = false;
        this.nextRunAt = null;
        this.updatedAt = Instant.now();
    }
}
