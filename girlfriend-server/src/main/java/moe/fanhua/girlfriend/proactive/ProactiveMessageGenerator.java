package moe.fanhua.girlfriend.proactive;

import moe.fanhua.girlfriend.common.json.JsonCodec;
import moe.fanhua.girlfriend.conversation.ConversationEntity;
import moe.fanhua.girlfriend.conversation.ConversationRepository;
import moe.fanhua.girlfriend.conversation.MessageEntity;
import moe.fanhua.girlfriend.conversation.MessageRepository;
import moe.fanhua.girlfriend.llm.LlmGateway;
import moe.fanhua.girlfriend.llm.LlmMessage;
import moe.fanhua.girlfriend.llm.LlmRequest;
import moe.fanhua.girlfriend.llm.LlmResponse;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import moe.fanhua.girlfriend.persona.PersonaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 主动消息的 AI 生成器：结合人格 + 最近对话上下文 + 提示语，让模型写一条自然的消息。
 * 生成失败返回 null，由调用方回退到固定模板（主动消息宁可发模板，也不能不发）。
 */
@Service
public class ProactiveMessageGenerator {

    private static final Logger log = LoggerFactory.getLogger(ProactiveMessageGenerator.class);
    private static final int RECENT_MESSAGES = 10;
    private static final int MAX_LENGTH = 300;

    private final PersonaService personaService;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final LlmGateway llmGateway;

    public ProactiveMessageGenerator(PersonaService personaService,
                                     ConversationRepository conversationRepository,
                                     MessageRepository messageRepository,
                                     LlmGateway llmGateway) {
        this.personaService = personaService;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.llmGateway = llmGateway;
    }

    /**
     * @param userId 收件用户
     * @param hint   任务提示语（可为空）
     * @return 生成的消息文本；失败返回 null
     */
    public String generate(Long userId, String hint) {
        try {
            PersonaConfig persona = JsonCodec.read(personaService.activeEntity().getConfig(), PersonaConfig.class);
            String context = recentContext(userId);

            StringBuilder system = new StringBuilder();
            system.append("你是「").append(persona.name()).append("」，现在要主动给对方发一条消息。\n")
                    .append("角色背景：").append(persona.background()).append('\n');
            if (persona.languageStyle() != null) {
                system.append("说话方式：").append(persona.languageStyle()).append('\n');
            }
            system.append("""
                    规则：
                    - 只输出要发送的消息正文，不要解释、不要加引号。
                    - 1-2 句，口语化，不超过 60 字。
                    - 可以提到你们之前聊过的事，但不要编造用户没说过的事实。
                    - 不要提"提醒""任务""系统"这类字眼。
                    - 不使用嫉妒、内疚、威胁式话术。
                    """);

            StringBuilder user = new StringBuilder();
            if (context != null && !context.isBlank()) {
                user.append("最近的对话：\n").append(context).append('\n');
            }
            if (hint != null && !hint.isBlank()) {
                user.append("这次想表达的意思：").append(hint).append('\n');
            }
            if (user.isEmpty()) {
                user.append("没什么特别的事，自然地打个招呼。\n");
            }

            List<LlmMessage> prompt = List.of(
                    LlmMessage.system(system.toString()),
                    LlmMessage.user(user.toString()));

            LlmResponse response = llmGateway.complete(LlmRequest.of(prompt, 200), null);
            String text = response.content().strip();
            if (text.isEmpty()) {
                return null;
            }
            text = text.replaceAll("^[\"'“”‘’]+|[\"'“”‘’]+$", "").strip();
            return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) : text;
        } catch (RuntimeException ex) {
            log.warn("proactive generation failed: {}", ex.getMessage());
            return null;
        }
    }

    private String recentContext(Long userId) {
        ConversationEntity conversation = conversationRepository
                .findFirstByUserIdAndStatusOrderByLastMessageAtDesc(userId, "ACTIVE")
                .orElse(null);
        if (conversation == null) {
            return null;
        }
        List<MessageEntity> latest = new ArrayList<>(messageRepository
                .findByConversationIdOrderByOccurredAtDescIdDesc(conversation.getId(), PageRequest.of(0, RECENT_MESSAGES)));
        Collections.reverse(latest);
        StringBuilder sb = new StringBuilder();
        for (MessageEntity m : latest) {
            sb.append("USER".equals(m.getRole()) ? "对方：" : "你：")
                    .append(m.getContent()).append('\n');
        }
        return sb.toString();
    }
}
