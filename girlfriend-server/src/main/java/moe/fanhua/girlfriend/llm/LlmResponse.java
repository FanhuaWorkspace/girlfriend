package moe.fanhua.girlfriend.llm;

/**
 * 模型调用结果。reasoningTokens 单列：只用于用量统计，不进入对话历史。
 */
public record LlmResponse(
        String content,
        String model,
        int promptTokens,
        int completionTokens,
        int reasoningTokens,
        long latencyMs) {

    public int totalTokens() {
        return promptTokens + completionTokens;
    }
}
