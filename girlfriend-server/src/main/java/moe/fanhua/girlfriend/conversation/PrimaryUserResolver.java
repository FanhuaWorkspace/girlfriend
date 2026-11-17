package moe.fanhua.girlfriend.conversation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 解析"真正的用户"。
 *
 * 背景：调试接口曾用机器人自己的 QQ 号当 senderId，导致 users 表里出现了一条
 * external_id = 机器人自号 的记录。所有"当前用户"的查询都必须排除它，
 * 否则主动消息会发给机器人自己、记忆也会挂错人。
 *
 * 规则：优先取最近活跃会话的 user_id；若它就是机器人自己则回退到下一个候选。
 */
@Service
public class PrimaryUserResolver {

    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final String selfId;

    public PrimaryUserResolver(UserRepository userRepository,
                               ConversationRepository conversationRepository,
                               @Value("${app.gateway.onebot.self-id:}") String selfId) {
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.selfId = selfId == null ? "" : selfId.trim();
    }

    @Transactional(readOnly = true)
    public Optional<Long> resolve() {
        List<ConversationEntity> conversations = conversationRepository
                .findByStatusOrderByLastMessageAtDesc("ACTIVE");
        for (ConversationEntity conversation : conversations) {
            Long userId = conversation.getUserId();
            if (userId == null) {
                continue;
            }
            boolean self = userRepository.findById(userId)
                    .map(u -> isSelf(u.getExternalId()))
                    .orElse(false);
            if (!self) {
                return Optional.of(userId);
            }
        }
        // 没有会话时，退化为"第一个非机器人自号的用户"
        return userRepository.findAll().stream()
                .filter(u -> !isSelf(u.getExternalId()))
                .map(UserEntity::getId)
                .filter(Objects::nonNull)
                .findFirst();
    }

    public boolean isSelf(String externalId) {
        return !selfId.isEmpty() && selfId.equals(externalId);
    }
}
