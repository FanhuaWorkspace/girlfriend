package moe.fanhua.girlfriend.conversation;

import moe.fanhua.girlfriend.llm.LlmGateway;
import moe.fanhua.girlfriend.llm.LlmMessage;
import moe.fanhua.girlfriend.llm.LlmRequest;
import moe.fanhua.girlfriend.llm.LlmResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 会话摘要：消息量超过阈值时，把较早的对话压缩成摘要，供后续上下文使用。
 * 每次总结会额外消耗一次模型调用，阈值可配置。
 */
@Service
public class SummarizationService {

    private static final Logger log = LoggerFactory.getLogger(SummarizationService.class);

    private final MessageRepository messageRepository;
    private final ConversationSummaryRepository summaryRepository;
    private final LlmGateway llmGateway;

    @Value("${app.summary.min-messages:40}")
    private int minMessages;

    @Value("${app.summary.chunk-size:20}")
    private int chunkSize;

    @Value("${app.summary.max-transcript-messages:60}")
    private int maxTranscriptMessages;

    public SummarizationService(MessageRepository messageRepository,
                                ConversationSummaryRepository summaryRepository,
                                LlmGateway llmGateway) {
        this.messageRepository = messageRepository;
        this.summaryRepository = summaryRepository;
        this.llmGateway = llmGateway;
    }

    public boolean shouldSummarize(long totalMessages, int coveredMessages) {
        return totalMessages >= minMessages && (totalMessages - coveredMessages) >= chunkSize;
    }

    @Transactional
    public void summarizeIfNeeded(Long conversationId) {
        try {
            long total = messageRepository.countByConversationId(conversationId);
            Optional<ConversationSummaryEntity> existing = summaryRepository.findByConversationId(conversationId);
            int covered = existing.map(ConversationSummaryEntity::getCoveredMessageCount).orElse(0);

            if (!shouldSummarize(total, covered)) {
                return;
            }

            List<MessageEntity> recent = new ArrayList<>(messageRepository
                    .findByConversationIdOrderByOccurredAtDescIdDesc(conversationId,
                            PageRequest.of(0, Math.min(maxTranscriptMessages, (int) total))));
            Collections.reverse(recent);

            StringBuilder transcript = new StringBuilder();
            for (MessageEntity m : recent) {
                transcript.append("USER".equals(m.getRole()) ? "用户：" : "角色：")
                        .append(m.getContent()).append('\n');
            }

            List<LlmMessage> prompt = List.of(
                    LlmMessage.system("把下面的对话压缩成不超过 300 字的中文摘要，"
                            + "保留事实、用户偏好、未完成事项与约定；不要编造。只输出摘要正文。"),
                    LlmMessage.user(transcript.toString()));

            LlmResponse response = llmGateway.complete(LlmRequest.of(prompt), conversationId);
            String summary = response.content().strip();
            if (summary.isEmpty()) {
                return;
            }

            ConversationSummaryEntity entity = existing
                    .orElseGet(() -> new ConversationSummaryEntity(conversationId, summary, (int) total, 0));
            entity.update(summary, (int) total, response.totalTokens());
            summaryRepository.save(entity);
            log.info("conversation summarized conversationId={} covered={}", conversationId, total);
        } catch (RuntimeException ex) {
            log.warn("summary skipped conversationId={} error={}", conversationId, ex.getMessage());
        }
    }
}
