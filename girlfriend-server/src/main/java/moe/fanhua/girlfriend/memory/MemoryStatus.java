package moe.fanhua.girlfriend.memory;

/**
 * 记忆状态机：PENDING → ACTIVE / REJECTED；ACTIVE → DISABLED / DELETED。
 */
public enum MemoryStatus {
    PENDING,
    ACTIVE,
    REJECTED,
    DISABLED,
    DELETED
}
