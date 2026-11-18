package moe.fanhua.girlfriend.conversation;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import moe.fanhua.girlfriend.common.api.ErrorCode;
import moe.fanhua.girlfriend.common.exception.BusinessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 管理后台：对话查看。
 */
@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ConversationService conversationService;
    private final PrimaryUserResolver primaryUserResolver;

    public ConversationController(ConversationRepository conversationRepository,
                                  MessageRepository messageRepository,
                                  ConversationService conversationService,
                                  PrimaryUserResolver primaryUserResolver) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.conversationService = conversationService;
        this.primaryUserResolver = primaryUserResolver;
    }

    /**
     * 一键清空上下文：归档**所有**进行中的会话（含机器人自己的历史会话），下一条消息开新会话。
     * 只影响会话上下文，不删除聊天记录，也不清除长期记忆。
     */
    @org.springframework.web.bind.annotation.PostMapping("/reset")
    public ApiResponse<java.util.Map<String, Object>> reset() {
        int archived = conversationService.archiveAllActiveEverywhere();
        return ApiResponse.ok(java.util.Map.of("archived", archived));
    }

    /** 归档单条会话。 */
    @org.springframework.web.bind.annotation.PostMapping("/{publicId}/archive")
    public ApiResponse<java.util.Map<String, Object>> archive(@PathVariable String publicId) {
        boolean archived = conversationService.archiveByPublicId(publicId);
        if (!archived) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会话不存在");
        }
        return ApiResponse.ok(java.util.Map.of("archived", true));
    }

    public record ConversationView(String publicId, Long userId, String status,
                                   Instant lastMessageAt, long messageCount) {
    }

    public record MessageView(String role, String content, String sendStatus, Instant occurredAt) {
    }

    @GetMapping
    public ApiResponse<List<ConversationView>> list() {
        List<ConversationView> result = new ArrayList<>();
        for (ConversationEntity c : conversationRepository.findByStatusOrderByLastMessageAtDesc("ACTIVE")) {
            result.add(new ConversationView(c.getPublicId(), c.getUserId(), c.getStatus(),
                    c.getLastMessageAt(), messageRepository.countByConversationId(c.getId())));
        }
        return ApiResponse.ok(result);
    }

    @GetMapping("/{publicId}/messages")
    public ApiResponse<List<MessageView>> messages(@PathVariable String publicId,
                                                   @RequestParam(defaultValue = "50") int limit) {
        ConversationEntity conversation = conversationRepository.findByPublicId(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "会话不存在"));
        int size = Math.min(Math.max(limit, 1), 200);
        List<MessageEntity> latest = new ArrayList<>(messageRepository
                .findByConversationIdOrderByOccurredAtDescIdDesc(conversation.getId(), PageRequest.of(0, size)));
        Collections.reverse(latest);
        List<MessageView> views = latest.stream()
                .map(m -> new MessageView(m.getRole(), m.getContent(), m.getSendStatus(), m.getOccurredAt()))
                .toList();
        return ApiResponse.ok(views);
    }
}
