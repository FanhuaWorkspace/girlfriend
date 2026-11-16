package moe.fanhua.girlfriend.llm;

import java.util.List;

/**
 * 一次模型调用的请求。model 为空时使用 Provider 默认模型。
 */
public record LlmRequest(String model, List<LlmMessage> messages, Integer maxTokens, Double temperature) {

    public static LlmRequest of(List<LlmMessage> messages) {
        return new LlmRequest(null, messages, null, null);
    }

    public static LlmRequest of(List<LlmMessage> messages, Integer maxTokens) {
        return new LlmRequest(null, messages, maxTokens, null);
    }
}
