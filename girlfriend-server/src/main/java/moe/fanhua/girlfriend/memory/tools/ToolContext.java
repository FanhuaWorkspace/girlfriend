package moe.fanhua.girlfriend.memory.tools;

/**
 * 工具执行上下文。所有身份信息由服务端注入，**绝不读取模型传入的值**。
 */
public record ToolContext(String scopeId, long ownerId, String conversationPublicId, boolean allowDelete) {

    public static ToolContext of(String scopeId, long ownerId, String conversationPublicId) {
        return new ToolContext(scopeId, ownerId, conversationPublicId, false);
    }
}
