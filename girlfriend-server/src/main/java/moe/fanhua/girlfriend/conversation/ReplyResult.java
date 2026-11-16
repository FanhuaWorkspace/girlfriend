package moe.fanhua.girlfriend.conversation;

/**
 * 一次对话处理的结果。
 *
 * @param duplicate 命中幂等键（重复投递），未产生新回复
 */
public record ReplyResult(
        String conversationPublicId,
        String reply,
        boolean degraded,
        boolean duplicate,
        long latencyMs) {

    public static ReplyResult duplicateOf(String conversationPublicId) {
        return new ReplyResult(conversationPublicId, "", false, true, 0);
    }
}
