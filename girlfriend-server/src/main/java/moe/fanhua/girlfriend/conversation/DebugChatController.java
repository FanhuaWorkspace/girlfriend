package moe.fanhua.girlfriend.conversation;

import moe.fanhua.girlfriend.common.api.ApiResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 调试接口：在没有 QQ 网关的情况下验证对话链路。
 * 仅当 app.debug.enabled=true 时注册（生产应关闭）。
 */
@RestController
@RequestMapping("/api/v1/debug")
@ConditionalOnProperty(name = "app.debug.enabled", havingValue = "true")
public class DebugChatController {

    private final ConversationService conversationService;

    public DebugChatController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    public record ChatRequest(String text, String senderId, String messageId, Boolean reset) {
    }

    @PostMapping("/chat")
    public ApiResponse<ReplyResult> chat(@RequestBody ChatRequest request) {
        String sender = request.senderId() == null || request.senderId().isBlank()
                ? "debug-user" : request.senderId();
        String messageId = request.messageId() == null || request.messageId().isBlank()
                ? null : request.messageId();
        if (Boolean.TRUE.equals(request.reset())) {
            conversationService.archiveActive(InboundMessage.CHANNEL_QQ, sender);
        }
        InboundMessage message = new InboundMessage(
                InboundMessage.CHANNEL_QQ, messageId, sender, "debug", request.text(), java.time.Instant.now());
        return ApiResponse.ok(conversationService.handle(message));
    }
}
