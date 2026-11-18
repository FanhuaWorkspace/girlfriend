package moe.fanhua.girlfriend.gateway;

import moe.fanhua.girlfriend.conversation.ConversationService;
import moe.fanhua.girlfriend.conversation.InboundMessage;
import moe.fanhua.girlfriend.conversation.MessageEntity;
import moe.fanhua.girlfriend.conversation.MessageRepository;
import moe.fanhua.girlfriend.conversation.ReplyResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GatewayOrchestratorTest {

    private ConversationService conversationService;
    private MessagingGateway gateway;
    private MessageRepository messageRepository;
    private GatewayOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        conversationService = mock(ConversationService.class);
        gateway = mock(MessagingGateway.class);
        messageRepository = mock(MessageRepository.class);
        orchestrator = new GatewayOrchestrator(conversationService, gateway,
                new HumanTyping(false, 0, 0, 0, 0, 0, false, 0), messageRepository);
    }

    private InboundMessage message() {
        return InboundMessage.qq("m-1", "2142954009", "fan", "在吗");
    }

    @Test
    void sendsReplyAndMarksMessageSent() {
        MessageEntity entity = mock(MessageEntity.class);
        when(conversationService.handle(any())).thenReturn(
                new ReplyResult("conv-1", "在的", false, false, 100, 42L));
        when(gateway.send(any())).thenReturn(SendResult.ok());
        when(messageRepository.findById(42L)).thenReturn(Optional.of(entity));

        orchestrator.handle(message());

        verify(gateway).send(new OutboundMessage("QQ", "2142954009", "在的"));
        verify(entity).markSent();
        verify(messageRepository).save(entity);
    }

    @Test
    void marksMessageFailedWhenSendFails() {
        MessageEntity entity = mock(MessageEntity.class);
        when(conversationService.handle(any())).thenReturn(
                new ReplyResult("conv-1", "在的", false, false, 100, 42L));
        when(gateway.send(any())).thenReturn(SendResult.failed("SEND_FAILED", "boom"));
        when(messageRepository.findById(42L)).thenReturn(Optional.of(entity));

        orchestrator.handle(message());

        verify(entity).markFailed();
    }

    @Test
    void duplicateDoesNotSend() {
        when(conversationService.handle(any())).thenReturn(ReplyResult.duplicateOf(null));

        orchestrator.handle(message());

        verifyNoInteractions(gateway);
    }

    @Test
    void blankReplyDoesNotSend() {
        when(conversationService.handle(any())).thenReturn(
                new ReplyResult("conv-1", "  ", false, false, 10, null));

        orchestrator.handle(message());

        verify(gateway, never()).send(any());
    }
}

