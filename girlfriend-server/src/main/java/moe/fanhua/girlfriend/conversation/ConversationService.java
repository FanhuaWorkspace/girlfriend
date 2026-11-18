package moe.fanhua.girlfriend.conversation;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.emotion.Emotion;
import moe.fanhua.girlfriend.emotion.EmotionService;
import moe.fanhua.girlfriend.llm.LlmException;
import moe.fanhua.girlfriend.llm.LlmGateway;
import moe.fanhua.girlfriend.llm.LlmMessage;
import moe.fanhua.girlfriend.llm.LlmRequest;
import moe.fanhua.girlfriend.llm.LlmResponse;
import moe.fanhua.girlfriend.llm.PromptBuilder;
import moe.fanhua.girlfriend.llm.PromptInput;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaEntity;
import moe.fanhua.girlfriend.persona.PersonaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 对话引擎：串行、幂等、上下文窗口、失败降级、持久化。
 */
@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);
    private static final String FALLBACK_REPLY = "（刚刚有点卡，等我一下…）";

    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ConversationSummaryRepository summaryRepository;
    private final PersonaService personaService;
    private final EmotionService emotionService;
    private final PromptBuilder promptBuilder;
    private final LlmGateway llmGateway;
    private final moe.fanhua.girlfriend.memory.MemoryRetriever memoryRetriever;
    private final moe.fanhua.girlfriend.memory.MemoryService memoryService;
    private final org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient> remoteClientProvider;
    private final moe.fanhua.girlfriend.memory.remote.MemoryRemoteProperties remoteProperties;
    private final org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.memory.tools.MemoryTools> toolsProvider;
    private final org.springframework.beans.factory.ObjectProvider<java.util.concurrent.ExecutorService> extractionExecutorProvider;
    private final SummarizationService summarizationService;
    private final TransactionTemplate tx;

    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    @Value("${app.conversation.recent-limit:20}")
    private int recentLimit;

    @Value("${app.conversation.max-context-chars:6000}")
    private int maxContextChars;

    public ConversationService(UserRepository userRepository,
                               ConversationRepository conversationRepository,
                               MessageRepository messageRepository,
                               ConversationSummaryRepository summaryRepository,
                               PersonaService personaService,
                               EmotionService emotionService,
                               PromptBuilder promptBuilder,
                               LlmGateway llmGateway,
                               moe.fanhua.girlfriend.memory.MemoryRetriever memoryRetriever,
                               moe.fanhua.girlfriend.memory.MemoryService memoryService,
                               org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient> remoteClientProvider,
                               moe.fanhua.girlfriend.memory.remote.MemoryRemoteProperties remoteProperties,
                               org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.memory.tools.MemoryTools> toolsProvider,
                               org.springframework.beans.factory.ObjectProvider<java.util.concurrent.ExecutorService> extractionExecutorProvider,
                               SummarizationService summarizationService,
                               TransactionTemplate tx) {
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.summaryRepository = summaryRepository;
        this.personaService = personaService;
        this.emotionService = emotionService;
        this.promptBuilder = promptBuilder;
        this.llmGateway = llmGateway;
        this.memoryRetriever = memoryRetriever;
        this.memoryService = memoryService;
        this.remoteClientProvider = remoteClientProvider;
        this.remoteProperties = remoteProperties;
        this.toolsProvider = toolsProvider;
        this.extractionExecutorProvider = extractionExecutorProvider;
        this.summarizationService = summarizationService;
        this.tx = tx;
    }

    /**
     * 记录一条系统主动发出的助手消息，使其进入对话历史（否则下一轮模型看不到自己说过什么）。
     */
    public void recordAssistantMessage(Long userId, String text, String metadataJson) {
        if (userId == null || text == null || text.isBlank()) {
            return;
        }
        tx.executeWithoutResult(status -> {
            ConversationEntity conversation = conversationRepository
                    .findFirstByUserIdAndStatusOrderByLastMessageAtDesc(userId, "ACTIVE")
                    .orElseGet(() -> conversationRepository.save(new ConversationEntity(
                            newPublicId(), userId, personaService.activeEntity().getId(), "QQ")));
            MessageEntity entity = MessageEntity.assistant(conversation.getId(), text, metadataJson);
            // 主动消息是发送成功后写入的，直接标为已发送
            entity.markSent();
            messageRepository.save(entity);
            conversation.touch(Instant.now());
            conversationRepository.save(conversation);
        });
    }

    /** 归档当前会话，下一条消息会开启新会话（调试/测试用，验证记忆隔离）。 */
    @org.springframework.transaction.annotation.Transactional
    public boolean archiveActive(String channel, String senderId) {
        return userRepository.findByChannelAndExternalId(channel, senderId)
                .flatMap(u -> conversationRepository
                        .findFirstByUserIdAndStatusOrderByLastMessageAtDesc(u.getId(), "ACTIVE"))
                .map(c -> {
                    c.archive();
                    conversationRepository.save(c);
                    return true;
                })
                .orElse(false);
    }

    /**
     * 管理端「清空上下文」：归档该用户所有进行中的会话。
     * 下一条消息会创建新会话，模型不再看到之前的聊天与摘要（长期记忆不受影响）。
     */
    @org.springframework.transaction.annotation.Transactional
    public int archiveAllActive(Long userId) {
        List<ConversationEntity> active = conversationRepository
                .findByUserIdAndStatusOrderByLastMessageAtDesc(userId, "ACTIVE");
        for (ConversationEntity c : active) {
            c.archive();
            conversationRepository.save(c);
        }
        return active.size();
    }

    /** 归档**所有**进行中的会话（管理端全局清空，含历史遗留的机器人自聊会话）。 */
    @org.springframework.transaction.annotation.Transactional
    public int archiveAllActiveEverywhere() {
        List<ConversationEntity> active = conversationRepository.findByStatusOrderByLastMessageAtDesc("ACTIVE");
        for (ConversationEntity c : active) {
            c.archive();
            conversationRepository.save(c);
        }
        return active.size();
    }

    /** 归档指定会话（管理端逐条归档）。 */
    @org.springframework.transaction.annotation.Transactional
    public boolean archiveByPublicId(String publicId) {
        return conversationRepository.findByPublicId(publicId)
                .map(c -> {
                    c.archive();
                    conversationRepository.save(c);
                    return true;
                })
                .orElse(false);
    }

    public ReplyResult handle(InboundMessage message) {        if (message.text() == null || message.text().isBlank()) {
            return new ReplyResult(null, "", false, false, 0, null);
        }
        String lockKey = message.channel() + ":" + message.senderId();
        ReentrantLock lock = locks.computeIfAbsent(lockKey, k -> new ReentrantLock());
        lock.lock();
        try {
            return doHandle(message);
        } finally {
            lock.unlock();
        }
    }

    private ReplyResult doHandle(InboundMessage message) {
        long started = System.currentTimeMillis();

        if (message.externalId() != null
                && messageRepository.existsByChannelAndExternalId(message.channel(), message.externalId())) {
            log.debug("duplicate inbound ignored externalId={}", message.externalId());
            return ReplyResult.duplicateOf(null);
        }

        ConversationEntity conversation = tx.execute(status -> resolveConversation(message));
        if (conversation == null) {
            throw new IllegalStateException("会话创建失败");
        }

        PersonaEntity persona = personaService.activeEntity();
        PersonaConfig config = JsonCodec.read(persona.getConfig(), PersonaConfig.class);

        List<LlmMessage> recent = loadRecent(conversation.getId());
        String summary = summaryRepository.findByConversationId(conversation.getId())
                .map(ConversationSummaryEntity::getSummary)
                .orElse(null);

        Emotion emotion = emotionService.update(conversation.getId(), message.text());
        List<String> memories = new java.util.ArrayList<>(retrieveMemories(conversation, message.text()));
        moe.fanhua.girlfriend.memory.tools.MemoryTools memoryTools = toolsProvider.getIfAvailable();
        if (memoryTools != null) {
            try {
                List<String> toolResults = memoryTools.collect(message.text(),
                        moe.fanhua.girlfriend.memory.tools.ToolContext.of(
                                scopeOf(conversation.getUserId()), conversation.getUserId(), conversation.getPublicId()));
                if (!toolResults.isEmpty()) {
                    memories.addAll(toolResults);
                }
            } catch (RuntimeException ex) {
                log.warn("memory tools failed: {}", ex.getMessage());
            }
        }

        PromptInput promptInput = new PromptInput(
                config, summary, memories, recent, message.text(), emotion, emotionService.isEnabled());
        List<LlmMessage> prompt = promptBuilder.build(promptInput);

        String reply;
        boolean degraded = false;
        String metadata;
        try {
            LlmResponse response = llmGateway.complete(LlmRequest.of(prompt), conversation.getId());
            reply = response.content();
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("model", response.model());
            meta.put("promptTokens", response.promptTokens());
            meta.put("completionTokens", response.completionTokens());
            meta.put("reasoningTokens", response.reasoningTokens());
            meta.put("latencyMs", response.latencyMs());
            meta.put("emotion", emotion.name());
            meta.put("degraded", false);
            metadata = JsonCodec.write(meta);
        } catch (LlmException ex) {
            degraded = true;
            reply = FALLBACK_REPLY;
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("degraded", true);
            meta.put("errorCode", ex.errorCode());
            metadata = JsonCodec.write(meta);
            log.warn("conversation degraded conversationId={} code={}", conversation.getId(), ex.errorCode());
        }

        // 入库时把分条标记还原成换行，上下文里读起来自然
        String finalReply = reply == null ? null : reply.replace("|||", "\n");
        String finalMetadata = metadata;
        Long assistantMessageId = tx.execute(status -> {
            MessageEntity saved = messageRepository.save(
                    MessageEntity.assistant(conversation.getId(), finalReply, finalMetadata));
            conversation.touch(Instant.now());
            conversationRepository.save(conversation);
            return saved.getId();
        });

        // 候选记忆抽取：远程服务开启时异步抽取（一次模型调用，不能阻塞回复），否则用本地规则
        moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient remoteClient = remoteClientProvider.getIfAvailable();
        if (remoteClient != null && remoteProperties.isExtractEnabled()) {
            String scope = scopeOf(conversation.getUserId());
            Long userId = conversation.getUserId();
            String conversationPublicId = conversation.getPublicId();
            String text = message.text();
            Runnable extraction = () -> extractWithRetry(remoteClient, scope, userId, conversationPublicId, text);
            java.util.concurrent.ExecutorService pool = extractionExecutorProvider.getIfAvailable();
            if (pool != null) {
                pool.submit(extraction);
            } else {
                java.util.concurrent.CompletableFuture.runAsync(extraction);
            }
        } else {
            try {
                memoryService.extractAndSave(conversation.getUserId(), conversation.getId(),
                        message.text(), message.externalId());
            } catch (RuntimeException ex) {
                log.warn("memory extraction failed conversationId={} error={}", conversation.getId(), ex.getMessage());
            }
        }

        // 会话摘要：异步执行，失败不影响回复（会额外消耗一次模型调用）
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                summarizationService.summarizeIfNeeded(conversation.getId());
            } catch (RuntimeException ex) {
                log.warn("summary failed conversationId={} error={}", conversation.getId(), ex.getMessage());
            }
        });

        long latency = System.currentTimeMillis() - started;
        return new ReplyResult(conversation.getPublicId(), reply, degraded, false, latency, assistantMessageId);
    }

    /** 远程抽取失败重试一次；仍失败只记日志，不影响对话。 */
    private void extractWithRetry(moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient client, String scope,
                                  Long userId, String conversationPublicId, String text) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                client.extract(scope, userId, conversationPublicId, null, text);
                return;
            } catch (RuntimeException ex) {
                if (attempt == 2) {
                    log.warn("remote memory extraction failed conversationId={} error={}",
                            conversationPublicId, ex.getMessage());
                }
            }
        }
    }

    /**
     * 记忆检索：远程服务开启且返回结果时用语义检索，否则（含异常/空结果）回退本地规则检索。
     */
    private List<String> retrieveMemories(ConversationEntity conversation, String text) {
        moe.fanhua.girlfriend.memory.remote.MemoryRemoteClient remote = remoteClientProvider.getIfAvailable();
        if (remote != null) {
            try {
                List<String> remoteMemories = remote.search(scopeOf(conversation.getUserId()), text, 5);
                if (remoteMemories != null && !remoteMemories.isEmpty()) {
                    return remoteMemories;
                }
            } catch (RuntimeException ex) {
                log.warn("remote memory search failed, fallback to local: {}", ex.getMessage());
            }
        }
        return memoryRetriever.retrieve(conversation.getUserId(), text, 5);
    }

    private String scopeOf(Long userId) {
        return userRepository.findById(userId)
                .map(UserEntity::getPublicId)
                .orElse(String.valueOf(userId));
    }

    private ConversationEntity resolveConversation(InboundMessage message) {
        UserEntity user = userRepository.findByChannelAndExternalId(message.channel(), message.senderId())
                .orElseGet(() -> userRepository.save(new UserEntity(
                        newPublicId(), message.channel(), message.senderId(), message.senderName())));

        ConversationEntity conversation = conversationRepository
                .findFirstByUserIdAndStatusOrderByLastMessageAtDesc(user.getId(), "ACTIVE")
                .orElseGet(() -> {
                    PersonaEntity persona = personaService.activeEntity();
                    return conversationRepository.save(new ConversationEntity(
                            newPublicId(), user.getId(), persona.getId(), message.channel()));
                });

        messageRepository.save(MessageEntity.user(
                conversation.getId(), message.text(), message.externalId(), message.channel(),
                message.occurredAt() == null ? Instant.now() : message.occurredAt()));
        conversation.touch(Instant.now());
        conversationRepository.save(conversation);
        return conversation;
    }

    private List<LlmMessage> loadRecent(Long conversationId) {
        List<MessageEntity> latest = messageRepository.findByConversationIdOrderByOccurredAtDescIdDesc(
                conversationId, PageRequest.of(0, Math.max(1, recentLimit)));
        List<MessageEntity> ordered = new ArrayList<>(latest);
        Collections.reverse(ordered);

        List<LlmMessage> result = new ArrayList<>();
        int chars = 0;
        for (int i = ordered.size() - 1; i >= 0; i--) {
            MessageEntity m = ordered.get(i);
            if ("USER".equals(m.getRole()) && m.getSendStatus() == null) {
                continue;
            }
            chars += m.getContent().length();
            if (chars > maxContextChars) {
                break;
            }
            result.add(0, "USER".equals(m.getRole())
                    ? LlmMessage.user(m.getContent())
                    : LlmMessage.assistant(m.getContent()));
        }
        return result;
    }

    private String newPublicId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
}






