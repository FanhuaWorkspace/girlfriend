package moe.fanhua.girlfriend.conversation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends JpaRepository<ConversationEntity, Long> {

    Optional<ConversationEntity> findByPublicId(String publicId);

    List<ConversationEntity> findByUserIdAndStatusOrderByLastMessageAtDesc(Long userId, String status);

    Optional<ConversationEntity> findFirstByUserIdAndStatusOrderByLastMessageAtDesc(Long userId, String status);

    java.util.List<ConversationEntity> findByStatusOrderByLastMessageAtDesc(String status);
}
