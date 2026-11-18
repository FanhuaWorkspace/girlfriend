package moe.fanhua.girlfriend.gateway;

import moe.fanhua.girlfriend.conversation.ConversationService;
import moe.fanhua.girlfriend.conversation.InboundMessage;
import moe.fanhua.girlfriend.conversation.MessageRepository;
import moe.fanhua.girlfriend.conversation.ReplyResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 网关编排：收消息 → 对话引擎 → 发送 → 回写发送状态。
 * 业务核心不依赖网关，网关只依赖对话引擎的接口。
 */
@Service
public class GatewayOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(GatewayOrchestrator.class);

    private final ConversationService conversationService;
    private final MessagingGateway gateway;
    private final HumanTyping humanTyping;
    private final MessageRepository messageRepository;

    public GatewayOrchestrator(ConversationService conversationService,
                               MessagingGateway gateway,
                               HumanTyping humanTyping,
                               MessageRepository messageRepository) {
        this.conversationService = conversationService;
        this.gateway = gateway;
        this.humanTyping = humanTyping;
        this.messageRepository = messageRepository;
    }

    public ReplyResult handle(InboundMessage message) {
        ReplyResult result = conversationService.handle(message);
        if (result.duplicate() || result.reply() == null || result.reply().isBlank()) {
            return result;
        }
        // 长回复拆成多条短消息，条数与内容由模型决定；每条独立模拟打字节奏
        java.util.List<String> segments = ChatMessageSplitter.split(result.reply());
        boolean allSent = true;
        String firstError = null;
        long typingBudget = humanTyping.totalBudgetMillis();
        long typingStarted = System.currentTimeMillis();
        for (int i = 0; i < segments.size(); i++) {
            String segment = segments.get(i);
            long remaining = typingBudget - (System.currentTimeMillis() - typingStarted);
            humanTyping.simulate(gateway, message, segment, i == 0, remaining);
            SendResult one = gateway.send(new OutboundMessage(message.channel(), message.senderId(), segment));
            if (!one.success()) {
                allSent = false;
                if (firstError == null) {
                    firstError = one.errorCode();
                }
            }
        }
        SendResult sendResult = allSent ? SendResult.ok() : SendResult.failed(firstError, "部分消息发送失败");
        if (result.assistantMessageId() != null) {
            messageRepository.findById(result.assistantMessageId()).ifPresent(entity -> {
                if (sendResult.success()) {
                    entity.markSent();
                } else {
                    entity.markFailed();
                }
                messageRepository.save(entity);
            });
        }
        if (!sendResult.success()) {
            log.warn("gateway send failed conversationId={} code={}",
                    result.conversationPublicId(), sendResult.errorCode());
        }
        return result;
    }
}



