package moe.fanhua.girlfriend.memory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "memories")
public class MemoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26)
    private String publicId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(name = "type", nullable = false, length = 32)
    private String type;

    @Column(name = "content", nullable = false, length = 1000)
    private String content;

    @Column(name = "importance", nullable = false)
    private BigDecimal importance;

    @Column(name = "confidence", nullable = false)
    private BigDecimal confidence;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "is_sensitive", nullable = false)
    private boolean sensitive;

    @Column(name = "source_message_ids", columnDefinition = "json")
    private String sourceMessageIds;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected MemoryEntity() {
    }

    public static MemoryEntity candidate(String publicId, Long userId, Long conversationId, MemoryType type,
                                         String content, double importance, double confidence,
                                         boolean sensitive, String sourceMessageIds) {
        MemoryEntity e = new MemoryEntity();
        e.publicId = publicId;
        e.userId = userId;
        e.conversationId = conversationId;
        e.type = type.name();
        e.content = content;
        e.importance = BigDecimal.valueOf(importance);
        e.confidence = BigDecimal.valueOf(confidence);
        e.status = MemoryStatus.PENDING.name();
        e.enabled = true;
        e.sensitive = sensitive;
        e.sourceMessageIds = sourceMessageIds;
        e.version = 0;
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

    public Long getConversationId() {
        return conversationId;
    }

    public String getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public BigDecimal getImportance() {
        return importance;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public String getStatus() {
        return status;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isSensitive() {
        return sensitive;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void approve(String newContent, Double newImportance) {
        if (newContent != null && !newContent.isBlank()) {
            this.content = newContent;
        }
        if (newImportance != null) {
            this.importance = BigDecimal.valueOf(newImportance);
        }
        this.status = MemoryStatus.ACTIVE.name();
        this.updatedAt = Instant.now();
        this.version += 1;
    }

    public void reject() {
        this.status = MemoryStatus.REJECTED.name();
        this.updatedAt = Instant.now();
        this.version += 1;
    }

    public void update(String newContent, Double newImportance, MemoryType newType) {
        if (newContent != null && !newContent.isBlank()) {
            this.content = newContent;
        }
        if (newImportance != null) {
            this.importance = BigDecimal.valueOf(newImportance);
        }
        if (newType != null) {
            this.type = newType.name();
        }
        this.updatedAt = Instant.now();
        this.version += 1;
    }

    public void disable() {
        this.enabled = false;
        this.status = MemoryStatus.DISABLED.name();
        this.updatedAt = Instant.now();
        this.version += 1;
    }

    public void enable() {
        this.enabled = true;
        this.status = MemoryStatus.ACTIVE.name();
        this.updatedAt = Instant.now();
        this.version += 1;
    }

    /** 逻辑删除；检索层必须过滤 DELETED，且 deleted_at 非空。 */
    public void delete() {
        this.status = MemoryStatus.DELETED.name();
        this.enabled = false;
        this.deletedAt = Instant.now();
        this.updatedAt = this.deletedAt;
        this.version += 1;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
        this.updatedAt = Instant.now();
    }
}
