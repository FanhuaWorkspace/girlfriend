package moe.fanhua.girlfriend.conversation;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.emotion.Emotion;
import moe.fanhua.girlfriend.emotion.EmotionService;
import moe.fanhua.girlfriend.llm.LlmException;
import moe.fanhua.girlfriend.llm.LlmGateway;
import moe.fanhua.girlfriend.llm.LlmMessage;
import moe.fanhua.girlfriend.llm.LlmResponse;
import moe.fanhua.girlfriend.llm.PromptBuilder;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConversationServiceTest {

    private UserRepository userRepository;
    private ConversationRepository conversationRepository;
    private MessageRepository messageRepository;
    private ConversationSummaryRepository summaryRepository;
    private PersonaService personaService;
    private EmotionService emotionService;
    private PromptBuilder promptBuilder;
    private LlmGateway llmGateway;
    private moe.fanhua.girlfriend.memory.MemoryRetriever memoryRetriever;
    private moe.fanhua.girlfriend.memory.MemoryService memoryService;
    private SummarizationService summarizationService;
    private TransactionTemplate tx;
    private ConversationService service;

    private ConversationEntity conversation;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        userRepository = mock(UserRepository.class);
        conversationRepository = mock(ConversationRepository.class);
        messageRepository = mock(MessageRepository.class);
        summaryRepository = mock(ConversationSummaryRepository.class);
        personaService = mock(PersonaService.class);
        emotionService = mock(EmotionService.class);
        promptBuilder = mock(PromptBuilder.class);
        llmGateway = mock(LlmGateway.class);
        memoryRetriever = mock(moe.fanhua.girlfriend.memory.MemoryRetriever.class);
        memoryService = mock(moe.fanhua.girlfriend.memory.MemoryService.class);
        summarizationService = mock(SummarizationService.class);
        tx = mock(TransactionTemplate.class);

        doAnswer(inv -> {
            var callback = (org.springframework.transaction.support.TransactionCallback<?>) inv.getArgument(0);
            return callback.doInTransaction(null);
        }).when(tx).execute(any());

        doAnswer(inv -> {
            var consumer = (java.util.function.Consumer<org.springframework.transaction.TransactionStatus>)
                    inv.getArgument(0);
            consumer.accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());

        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient> remoteProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(remoteProvider.getIfAvailable()).thenReturn(null);

        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.memory.tools.MemoryTools> toolsProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(toolsProvider.getIfAvailable()).thenReturn(null);

        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<java.util.concurrent.ExecutorService> executorProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(executorProvider.getIfAvailable()).thenReturn(null);

        service = new ConversationService(userRepository, conversationRepository, messageRepository,
                summaryRepository, personaService, emotionService, promptBuilder, llmGateway,
                memoryRetriever, memoryService, remoteProvider,
                new moe.fanhua.girlfriend.memory.remote.MemoryRemoteProperties(), toolsProvider, executorProvider,
                summarizationService, tx);
        ReflectionTestUtils.setField(service, "recentLimit", 20);
        ReflectionTestUtils.setField(service, "maxContextChars", 6000);

        UserEntity user = mock(UserEntity.class);
        when(user.getId()).thenReturn(1L);
        when(userRepository.findByChannelAndExternalId(anyString(), anyString())).thenReturn(Optional.of(user));

        conversation = mock(ConversationEntity.class);
        when(conversation.getId()).thenReturn(10L);
        when(conversation.getPublicId()).thenReturn("conv-public-id");
        when(conversationRepository.findFirstByUserIdAndStatusOrderByLastMessageAtDesc(anyLong(), anyString()))
                .thenReturn(Optional.of(conversation));
        when(conversationRepository.save(any())).thenReturn(conversation);

        PersonaEntity persona = mock(PersonaEntity.class);
        when(persona.getId()).thenReturn(2L);
        when(persona.getConfig()).thenReturn(JsonCodec.write(new PersonaConfig(
                "小满", "温和的聊天对象", List.of("温和", "好奇", "有边界感"), "口语化",
                List.of(), PersonaConfig.ReplyLength.SHORT, PersonaConfig.EmojiLevel.LOW,
                PersonaConfig.Proactiveness.NORMAL, List.of("不假装有现实身体"))));
        when(personaService.activeEntity()).thenReturn(persona);

        when(emotionService.update(anyLong(), anyString())).thenReturn(Emotion.NEUTRAL);
        when(emotionService.isEnabled()).thenReturn(true);
        when(promptBuilder.build(any())).thenReturn(List.of(LlmMessage.user("hi")));
        when(messageRepository.findByConversationIdOrderByOccurredAtDescIdDesc(anyLong(), any()))
                .thenReturn(List.of());
        when(summaryRepository.findByConversationId(anyLong())).thenReturn(Optional.empty());
        when(memoryRetriever.retrieve(any(), anyString(), anyInt())).thenReturn(List.of());

        MessageEntity savedMessage = mock(MessageEntity.class);
        when(savedMessage.getId()).thenReturn(99L);
        when(messageRepository.save(any())).thenReturn(savedMessage);
    }

    @Test
    void happyPathSavesUserAndAssistantMessages() {
        when(messageRepository.existsByChannelAndExternalId(anyString(), anyString())).thenReturn(false);
        when(llmGateway.complete(any(), any()))
                .thenReturn(new LlmResponse("在的，怎么啦", "deepseek-flash", 100, 20, 0, 900));

        ReplyResult result = service.handle(InboundMessage.qq("m-1", "2142954009", "fan", "在吗"));

        assertThat(result.duplicate()).isFalse();
        assertThat(result.degraded()).isFalse();
        assertThat(result.reply()).isEqualTo("在的，怎么啦");
        assertThat(result.conversationPublicId()).isEqualTo("conv-public-id");
        verify(messageRepository, times(2)).save(any());
    }

    @Test
    void duplicateMessageIsIgnoredWithoutCallingLlm() {
        when(messageRepository.existsByChannelAndExternalId("QQ", "m-1")).thenReturn(true);

        ReplyResult result = service.handle(InboundMessage.qq("m-1", "2142954009", "fan", "在吗"));

        assertThat(result.duplicate()).isTrue();
        verifyNoInteractions(llmGateway);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void llmFailureFallsBackButStillPersistsReply() {
        when(messageRepository.existsByChannelAndExternalId(anyString(), anyString())).thenReturn(false);
        when(llmGateway.complete(any(), any())).thenThrow(new LlmException("TIMEOUT", "timeout"));

        ReplyResult result = service.handle(InboundMessage.qq("m-2", "2142954009", "fan", "在吗"));

        assertThat(result.degraded()).isTrue();
        assertThat(result.reply()).isNotBlank();
        verify(messageRepository, times(2)).save(any());
    }

    @Test
    void blankMessageIsIgnored() {
        ReplyResult result = service.handle(InboundMessage.qq("m-3", "2142954009", "fan", "   "));

        assertThat(result.reply()).isEmpty();
        verifyNoInteractions(llmGateway);
    }
}


