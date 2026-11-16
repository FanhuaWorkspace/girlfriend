package moe.fanhua.girlfriend.llm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "llm_usage_logs")
public class LlmUsageLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_id", nullable = false)
    private Long providerId;

    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens;

    @Column(name = "completion_tokens", nullable = false)
    private int completionTokens;

    @Column(name = "total_tokens", insertable = false, updatable = false)
    private Integer totalTokens;

    @Column(name = "latency_ms", nullable = false)
    private int latencyMs;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LlmUsageLogEntity() {
    }

    public static LlmUsageLogEntity success(Long providerId, Long conversationId, int prompt, int completion, int latencyMs) {
        LlmUsageLogEntity e = new LlmUsageLogEntity();
        e.providerId = providerId;
        e.conversationId = conversationId;
        e.promptTokens = prompt;
        e.completionTokens = completion;
        e.latencyMs = latencyMs;
        e.status = "SUCCESS";
        e.createdAt = Instant.now();
        return e;
    }

    public static LlmUsageLogEntity failure(Long providerId, Long conversationId, int latencyMs, String errorCode) {
        LlmUsageLogEntity e = new LlmUsageLogEntity();
        e.providerId = providerId;
        e.conversationId = conversationId;
        e.promptTokens = 0;
        e.completionTokens = 0;
        e.latencyMs = latencyMs;
        e.status = "FAILED";
        e.errorCode = errorCode;
        e.createdAt = Instant.now();
        return e;
    }

    public Long getId() {
        return id;
    }

    public Long getProviderId() {
        return providerId;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public String getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
