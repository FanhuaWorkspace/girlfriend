package moe.fanhua.girlfriend.proactive;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "scheduled_task_logs")
public class ScheduledTaskLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "reason", length = 255)
    private String reason;

    @Column(name = "message_id")
    private Long messageId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ScheduledTaskLogEntity() {
    }

    public static ScheduledTaskLogEntity of(Long taskId, Instant scheduledAt, String status,
                                            String reason, Long messageId) {
        ScheduledTaskLogEntity e = new ScheduledTaskLogEntity();
        e.taskId = taskId;
        e.scheduledAt = scheduledAt;
        e.status = status;
        e.reason = reason;
        e.messageId = messageId;
        e.createdAt = Instant.now();
        return e;
    }

    public Long getTaskId() {
        return taskId;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public String getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public Long getMessageId() {
        return messageId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void updateStatus(String status, String reason) {
        this.status = status;
        this.reason = reason;
    }
}
