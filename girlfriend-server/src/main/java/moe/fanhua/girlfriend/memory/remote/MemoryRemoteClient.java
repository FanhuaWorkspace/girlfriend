package moe.fanhua.girlfriend.memory.remote;

import java.util.List;

/**
 * 远程记忆服务客户端（P5）。实现必须保证失败快速抛出，由调用方回退本地检索。
 */
public interface MemoryRemoteClient {

    /** 语义检索，只返回已审核记忆的正文。scopeId 由服务端注入。 */
    List<String> search(String scopeId, String query, int limit);

    /** 对话文本抽取（异步调用）。 */
    void extract(String scopeId, long ownerId, String conversationId, Long messageId, String text);
}
