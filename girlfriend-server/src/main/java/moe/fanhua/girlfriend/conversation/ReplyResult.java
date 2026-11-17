package moe.fanhua.girlfriend.conversation;

/**
 * 一次对话处理的结果。
 *
 * @param duplicate 命中幂等键（重复投递），未产生新回复
 * @param assistantMessageId 落库后的助手消息 id（供网关回写发送状态），无回复时为 null
 */
public record ReplyResult(
        String conversationPublicId,
        String reply,
        boolean degraded,
        boolean duplicate,
        long latencyMs,
        Long assistantMessageId) {

    public static ReplyResult duplicateOf(String conversationPublicId) {
        return new ReplyResult(conversationPublicId, "", false, true, 0, null);
    }
}
