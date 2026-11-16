package moe.fanhua.girlfriend.emotion;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "emotion_states")
public class EmotionStateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "emotion", nullable = false, length = 32)
    private String emotion = "NEUTRAL";

    @Column(name = "intensity", nullable = false)
    private BigDecimal intensity = BigDecimal.valueOf(0.5);

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected EmotionStateEntity() {
    }

    public EmotionStateEntity(Long conversationId) {
        this.conversationId = conversationId;
        this.updatedAt = Instant.now();
    }

    public String getEmotion() {
        return emotion;
    }

    public void update(Emotion emotion, double intensity) {
        this.emotion = emotion.name();
        this.intensity = BigDecimal.valueOf(intensity);
        this.updatedAt = Instant.now();
    }
}
