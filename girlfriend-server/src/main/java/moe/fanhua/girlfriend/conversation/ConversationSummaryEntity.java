package moe.fanhua.girlfriend.conversation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "conversation_summaries")
public class ConversationSummaryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "summary", nullable = false, columnDefinition = "text")
    private String summary;

    @Column(name = "covered_message_count", nullable = false)
    private int coveredMessageCount;

    @Column(name = "token_count", nullable = false)
    private int tokenCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ConversationSummaryEntity() {
    }

    public ConversationSummaryEntity(Long conversationId, String summary, int coveredMessageCount, int tokenCount) {
        this.conversationId = conversationId;
        this.summary = summary;
        this.coveredMessageCount = coveredMessageCount;
        this.tokenCount = tokenCount;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public String getSummary() {
        return summary;
    }

    public int getCoveredMessageCount() {
        return coveredMessageCount;
    }

    public void update(String summary, int coveredMessageCount, int tokenCount) {
        this.summary = summary;
        this.coveredMessageCount = coveredMessageCount;
        this.tokenCount = tokenCount;
        this.updatedAt = Instant.now();
    }
}
