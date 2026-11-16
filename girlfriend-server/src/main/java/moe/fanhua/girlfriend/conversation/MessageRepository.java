package moe.fanhua.girlfriend.conversation;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MessageRepository extends JpaRepository<MessageEntity, Long> {

    List<MessageEntity> findByConversationIdOrderByOccurredAtDescIdDesc(Long conversationId, Pageable pageable);

    long countByConversationId(Long conversationId);

    boolean existsByChannelAndExternalId(String channel, String externalId);
}
