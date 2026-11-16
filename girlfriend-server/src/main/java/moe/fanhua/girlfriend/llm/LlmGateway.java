package moe.fanhua.girlfriend.llm;

/**
 * LLM 网关抽象。业务只依赖本接口，不感知具体供应商。
 */
public interface LlmGateway {

    /**
     * 发起一次补全请求。实现方负责超时、重试与用量记录。
     *
     * @throws LlmException 调用失败（超时、上游错误、响应不可用）
     */
    LlmResponse complete(LlmRequest request, Long conversationId);
}
