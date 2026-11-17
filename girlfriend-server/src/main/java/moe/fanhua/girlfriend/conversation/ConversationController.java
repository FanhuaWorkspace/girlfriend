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

    public ConversationController(ConversationRepository conversationRepository,
                                  MessageRepository messageRepository) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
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
