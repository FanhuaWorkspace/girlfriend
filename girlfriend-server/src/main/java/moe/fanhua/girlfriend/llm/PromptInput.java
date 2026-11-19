package moe.fanhua.girlfriend.llm;

import moe.fanhua.girlfriend.emotion.Emotion;
import moe.fanhua.girlfriend.persona.PersonaConfig;

import java.util.List;

/**
 * Prompt 组装所需的全部输入。
 */
public record PromptInput(
        PersonaConfig persona,
        String conversationSummary,
        List<String> memories,
        List<LlmMessage> recentMessages,
        String userText,
        Emotion emotion,
        boolean emotionEnabled,
        String personaPublicId) {
}
