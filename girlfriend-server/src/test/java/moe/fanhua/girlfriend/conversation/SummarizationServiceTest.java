package moe.fanhua.girlfriend.conversation;

import moe.fanhua.girlfriend.llm.LlmGateway;
import moe.fanhua.girlfriend.llm.LlmResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SummarizationServiceTest {

    private MessageRepository messageRepository;
    private ConversationSummaryRepository summaryRepository;
    private LlmGateway llmGateway;
    private SummarizationService service;

    @BeforeEach
    void setUp() {
        messageRepository = mock(MessageRepository.class);
        summaryRepository = mock(ConversationSummaryRepository.class);
        llmGateway = mock(LlmGateway.class);

        service = new SummarizationService(messageRepository, summaryRepository, llmGateway);
        ReflectionTestUtils.setField(service, "minMessages", 40);
        ReflectionTestUtils.setField(service, "chunkSize", 20);
        ReflectionTestUtils.setField(service, "maxTranscriptMessages", 60);
    }

    @Test
    void thresholdLogic() {
        assertThat(service.shouldSummarize(20, 0)).isFalse();
        assertThat(service.shouldSummarize(40, 0)).isTrue();
        assertThat(service.shouldSummarize(60, 45)).isFalse();
        assertThat(service.shouldSummarize(60, 35)).isTrue();
    }

    @Test
    void summarizesAndPersists() {
        when(messageRepository.countByConversationId(1L)).thenReturn(45L);
        when(summaryRepository.findByConversationId(1L)).thenReturn(Optional.empty());

        MessageEntity m1 = message(1L, "USER", "我用 Java");
        MessageEntity m2 = message(1L, "ASSISTANT", "记下了");
        when(messageRepository.findByConversationIdOrderByOccurredAtDescIdDesc(anyLong(), any()))
                .thenReturn(List.of(m2, m1));
        when(llmGateway.complete(any(), any())).thenReturn(
                new LlmResponse("用户在用 Java 做后端。", "deepseek-flash", 100, 30, 0, 800));
        when(summaryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.summarizeIfNeeded(1L);

        verify(llmGateway).complete(any(), any());
        verify(summaryRepository).save(any());
    }

    @Test
    void skipsWhenBelowThreshold() {
        when(messageRepository.countByConversationId(1L)).thenReturn(10L);
        when(summaryRepository.findByConversationId(1L)).thenReturn(Optional.empty());

        service.summarizeIfNeeded(1L);

        org.mockito.Mockito.verifyNoInteractions(llmGateway);
    }

    private MessageEntity message(Long conversationId, String role, String content) {
        MessageEntity m = mock(MessageEntity.class);
        when(m.getRole()).thenReturn(role);
        when(m.getContent()).thenReturn(content);
        return m;
    }
}
