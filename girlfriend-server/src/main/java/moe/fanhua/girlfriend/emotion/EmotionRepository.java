package moe.fanhua.girlfriend.emotion;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EmotionRepository extends JpaRepository<EmotionStateEntity, Long> {

    Optional<EmotionStateEntity> findByConversationId(Long conversationId);
}
