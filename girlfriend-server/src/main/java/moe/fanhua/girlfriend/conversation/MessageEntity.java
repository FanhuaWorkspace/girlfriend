package moe.fanhua.girlfriend.conversation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "messages")
public class MessageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "role", nullable = false, length = 32)
    private String role;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    @Column(name = "external_id", length = 128)
    private String externalId;

    @Column(name = "channel", length = 32)
    private String channel;

    @Column(name = "send_status", nullable = false, length = 32)
    private String sendStatus;

    @Column(name = "metadata", columnDefinition = "json")
    private String metadata;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MessageEntity() {
    }

    public static MessageEntity user(Long conversationId, String content, String externalId, String channel,
                                     Instant occurredAt) {
        MessageEntity e = new MessageEntity();
        e.conversationId = conversationId;
        e.role = "USER";
        e.content = content;
        e.externalId = externalId;
        e.channel = channel;
        e.sendStatus = "RECEIVED";
        e.occurredAt = occurredAt;
        e.createdAt = Instant.now();
        return e;
    }

    public static MessageEntity assistant(Long conversationId, String content, String metadata) {
        MessageEntity e = new MessageEntity();
        e.conversationId = conversationId;
        e.role = "ASSISTANT";
        e.content = content;
        e.sendStatus = "PENDING";
        e.metadata = metadata;
        e.occurredAt = Instant.now();
        e.createdAt = e.occurredAt;
        return e;
    }

    public Long getId() {
        return id;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public String getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public String getSendStatus() {
        return sendStatus;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void markSent() {
        this.sendStatus = "SENT";
    }

    public void markFailed() {
        this.sendStatus = "FAILED";
    }
}
