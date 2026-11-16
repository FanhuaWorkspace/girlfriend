package moe.fanhua.girlfriend.conversation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ConversationSummaryRepository extends JpaRepository<ConversationSummaryEntity, Long> {

    Optional<ConversationSummaryEntity> findByConversationId(Long conversationId);
}
