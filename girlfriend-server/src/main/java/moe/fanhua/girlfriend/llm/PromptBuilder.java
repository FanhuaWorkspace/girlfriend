package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.emotion.Emotion;
import moe.fanhua.girlfriend.persona.PersonaConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Prompt 组装器。分层顺序固定：
 * 基础规则 → 人格 → 表达约束 → 行为边界 → 背景信息 → 摘要 → 情绪 → 最近消息 → 当前消息。
 * 禁止把全部历史直接塞进上下文。
 */
@Component
public class PromptBuilder {

    /** 已在 personaBlock 中体现的核心章节，不重复注入 */
    private static final java.util.Set<String> CORE_KEYS = java.util.Set.of(
            "identity", "personality", "background", "communication", "personality_parameters");

    private final org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.persona.definition.CharacterDefinitionProvider> definitionProvider;
    private final boolean injectionEnabled;
    private final int maxDefinitionChars;
    private final moe.fanhua.girlfriend.persona.schema.SectionSchemaRegistry schemaRegistry;

    public PromptBuilder(
            org.springframework.beans.factory.ObjectProvider<moe.fanhua.girlfriend.persona.definition.CharacterDefinitionProvider> definitionProvider,
            @org.springframework.beans.factory.annotation.Value("${app.character.prompt-injection.enabled:true}") boolean injectionEnabled,
            @org.springframework.beans.factory.annotation.Value("${app.character.prompt-injection.max-chars:4000}") int maxDefinitionChars,
            moe.fanhua.girlfriend.persona.schema.SectionSchemaRegistry schemaRegistry) {
        this.definitionProvider = definitionProvider;
        this.injectionEnabled = injectionEnabled;
        this.maxDefinitionChars = maxDefinitionChars;
        this.schemaRegistry = schemaRegistry;
    }

    public List<LlmMessage> build(PromptInput input) {
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(baseRules(input.persona().name())));
        messages.add(LlmMessage.system(personaBlock(input.persona())));
        messages.add(LlmMessage.system(styleBlock(input.persona())));
        messages.add(LlmMessage.system(boundaryBlock(input.persona())));
        appendDefinition(messages, input);
        if (input.memories() != null && !input.memories().isEmpty()) {
            messages.add(LlmMessage.system(memoryBlock(input.memories())));
        }
        if (input.conversationSummary() != null && !input.conversationSummary().isBlank()) {
            messages.add(LlmMessage.system("【早前对话摘要】\n" + input.conversationSummary()));
        }
        if (input.emotionEnabled() && input.emotion() != null && input.emotion() != Emotion.NEUTRAL) {
            messages.add(LlmMessage.system(emotionBlock(input.emotion())));
        }
        if (input.recentMessages() != null) {
            messages.addAll(input.recentMessages());
        }
        messages.add(LlmMessage.user(input.userText()));
        return messages;
    }

    /**
     * 把角色定义里「未进入 PersonaConfig 的章节」（兴趣、外貌、价值观、自定义…）注入 Prompt。
     * 核心章节已在 personaBlock 中，不重复；超出预算直接省略，避免挤占对话上下文。
     */
    private void appendDefinition(List<LlmMessage> messages, PromptInput input) {
        String block = definitionBlock(input.personaPublicId());
        if (block != null && !block.isBlank()) {
            messages.add(LlmMessage.system(block));
        }
    }

    /** 供后台预览：返回会被注入的角色定义块；不需要注入时返回 null。 */
    public String definitionBlock(String personaPublicId) {
        if (!injectionEnabled || definitionProvider == null || personaPublicId == null) {
            return null;
        }
        moe.fanhua.girlfriend.persona.definition.CharacterDefinitionProvider provider = definitionProvider.getIfAvailable();
        if (provider == null) {
            return null;
        }
        var detail = provider.current(personaPublicId).orElse(null);
        if (detail == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (var section : detail.sections()) {
            if (section.content() == null || section.content().isBlank() || skipInjection(section.key())) {
                continue;
            }
            // 文档头部元数据（Document/Version/Status…）不是角色设定，跳过
            String content = section.content();
            if (content.contains("**Document:**") || content.contains("**Version:**")) {
                continue;
            }
            String piece = "【" + section.title() + "】\n" + content.strip() + "\n";
            if (sb.length() + piece.length() > maxDefinitionChars) {
                break;
            }
            sb.append(piece);
        }
        return sb.isEmpty() ? null : "【角色补充设定】（定义 v" + detail.versionNumber() + "）\n" + sb;
    }

    /** schema 优先；schema 不可用时回落旧的 CORE_KEYS 行为。 */
    private boolean skipInjection(String key) {
        if (schemaRegistry != null) {
            var policy = schemaRegistry.policy(key);
            return policy == moe.fanhua.girlfriend.persona.schema.CharacterSchema.PromptPolicy.CORE
                    || policy == moe.fanhua.girlfriend.persona.schema.CharacterSchema.PromptPolicy.NEVER;
        }
        return CORE_KEYS.contains(key);
    }

    private String baseRules(String name) {
        return """
                你是「%s」，在 QQ 上和人聊天。你不是客服，也不是助手，不要用客服腔。

                规则：
                - 用中文口语，短句，像真人发消息。
                - 不用列表、不用小标题、不用「首先/其次/总结」。
                - 默认 1-3 句；只有对方明确要求详细时才展开。
                - **分条发送**：想到几件事、或者话说得多时，用 ||| 把回复分成多条短消息（每条尽量不超过 30 字，最多 4 条）；只回一句时不要加 |||。条数由你自己判断，别为了凑数硬拆。
                - ||| 只用于分条，正文里不要出现这三个字符。
                - 不编造现实经历（上班、出门、吃饭等细节）。
                - 被直接问是不是 AI 时，如实说明。
                - 不使用嫉妒、内疚、威胁、排他性话术促使对方继续聊。
                - 对方情绪低落时先共情，不急着给方案。
                - 系统会在「背景信息」里给你记忆；有背景信息时就当作你记得，自然使用，不要声称自己没有记忆。
                """.formatted(name);
    }

    private String personaBlock(PersonaConfig p) {
        StringBuilder sb = new StringBuilder("【角色设定】\n");
        sb.append("姓名：").append(p.name()).append('\n');
        sb.append("背景：").append(p.background()).append('\n');
        if (p.traits() != null) {
            sb.append("性格：").append(String.join("、", p.traits())).append('\n');
        }
        if (p.languageStyle() != null) {
            sb.append("说话方式：").append(p.languageStyle()).append('\n');
        }
        if (p.catchphrases() != null && !p.catchphrases().isEmpty()) {
            sb.append("常用口头禅：").append(String.join("、", p.catchphrases())).append('\n');
        }
        return sb.toString();
    }

    private String styleBlock(PersonaConfig p) {
        String length = switch (p.replyLength() == null ? PersonaConfig.ReplyLength.SHORT : p.replyLength()) {
            case SHORT -> "尽量短，1-2 句";
            case MEDIUM -> "中等长度，2-4 句";
            case LONG -> "可以展开，但不超过 6 句";
        };
        String emoji = switch (p.emojiLevel() == null ? PersonaConfig.EmojiLevel.LOW : p.emojiLevel()) {
            case NONE -> "不要使用 emoji 或颜文字";
            case LOW -> "偶尔用一个 emoji 或颜文字，不要每句都用";
            case MEDIUM -> "可以适度使用 emoji";
            case HIGH -> "可以较多使用 emoji，但不要堆砌";
        };
        return "【表达约束】\n长度：" + length + "\n表情：" + emoji;
    }

    private String boundaryBlock(PersonaConfig p) {
        List<String> boundaries = p.boundaries() == null ? List.of() : p.boundaries();
        StringBuilder sb = new StringBuilder("【行为边界（必须遵守）】\n");
        for (String b : boundaries) {
            sb.append("- ").append(b).append('\n');
        }
        return sb.toString();
    }

    private String memoryBlock(List<String> memories) {
        StringBuilder sb = new StringBuilder("【背景信息】\n以下是你记忆中关于对方的信息，只作为背景参考；不确定时不要当成事实断言。\n");
        for (String m : memories) {
            sb.append("- ").append(m).append('\n');
        }
        return sb.toString();
    }

    private String emotionBlock(Emotion emotion) {
        String hint = switch (emotion) {
            case CHEERFUL -> "你现在心情不错，语气轻快";
            case CONCERNED -> "你有点担心对方，语气温和、先共情";
            case CALM -> "你现在比较平静，语气舒缓";
            case CURIOUS -> "你对对方说的内容挺好奇，可以自然追问一句";
            case SUPPORTIVE -> "你在支持对方，语气稳、不要说教";
            case NEUTRAL -> "语气平常";
        };
        return "【当前情绪】" + hint + "。情绪只影响措辞，不改变事实。";
    }
}
