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

    /** 读取单条记忆（原始 JSON）。 */
    String getMemoryJson(String scopeId, String publicId);

    /** 读取记忆时间线（原始 JSON）。 */
    String getTimelineJson(String scopeId, String publicId);

    /** 删除记忆（软删）。调用方必须已确认授权。 */
    void delete(String scopeId, String publicId);

    /** 管理端：按状态列出记忆（原始 JSON）。 */
    String listMemories(String scopeId, String status, int limit);

    /** 管理端：统计数据（原始 JSON）。 */
    String stats();

    /** 管理端：死信列表（原始 JSON）。 */
    String deadEvents(int limit);

    /** 管理端：重试所有死信。 */
    void retryDead();

    /** 管理端：审核通过。 */
    void approve(String scopeId, String publicId, String reason);

    /** 管理端：审核拒绝。 */
    void reject(String scopeId, String publicId, String reason);

    /** 管理端：清空该 scope 下所有记忆。 */
    String purgeAll(String scopeId, String confirm);

    /** 管理端：更新记忆内容（乐观锁）。返回原始 JSON。 */
    String updateMemory(String scopeId, String publicId, String content, int expectedVersion, String reason);
}



