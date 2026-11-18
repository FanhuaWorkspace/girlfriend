# Project Memory 库表设计（memory-schema）

| 项 | 值 |
|---|---|
| 阶段 | P2 — Database |
| 日期 | 2026-11-18 |
| 迁移文件 | `girlfriend-server/src/main/resources/db/migration/V5__memory_domain.sql` |
| 依据 | `memory/MEMORY_DATABASE.txt`（465 行）+ P1 决策 A1–A10 |
| 原则 | **只加表**，不改任何现有表 |

---

## 1. 八张表

| 表 | 作用 | 关键约束 |
|---|---|---|
| `memory_records` | 记忆当前状态（权威） | `public_id` 唯一；`(scope_id, owner_id, status)` 索引；`lock_version` 乐观锁 |
| `memory_versions` | 不可变版本历史 | `UNIQUE(memory_id, version_number)`；FK 级联 |
| `memory_evidence` | 来源证据（最小摘录） | `(conversation_id, message_id)` 索引 |
| `memory_reviews` | 审核决定（只追加） | `(memory_id, created_at)` |
| `memory_feedback` | 用户/系统反馈 | `(memory_id, status)` |
| `memory_outbox` | MySQL→Qdrant 异步同步 | `UNIQUE(event_id)`；`(status, next_retry_at)` |
| `memory_deletion_jobs` | 删除流程（MySQL/Qdrant/Mem0 三阶段） | `(status, created_at)` |
| `memory_index_state` | embedding 模型/维度/重建时间 | `UNIQUE(collection_name)` |

---

## 2. 与现有库的兼容

| 项 | 处理 |
|---|---|
| 现有 `memories` 表 | **保留不动**（legacy），新数据写 `memory_records`；P5 双读过渡 |
| 主键风格 | 沿用现有 `BIGINT UNSIGNED AUTO_INCREMENT` + `public_id CHAR(26)` |
| 时间 | `DATETIME(3)`，UTC（与现有表一致） |
| 状态值 | 用新规范 `pending_review/approved/rejected/superseded/archived/deleted`，与旧 `PENDING/ACTIVE/...` 按 A10 映射 |
| 字符集 | `utf8mb4_0900_ai_ci`（与现有表一致） |
| 外键 | 子表 → `memory_records(id)` `ON DELETE CASCADE`（物理删除极少发生） |

---

## 3. 有意的偏离（与 MEMORY_DATABASE.txt 不同之处）

| 文档写法 | 实际 | 理由 |
|---|---|---|
| `id BIGINT / UUID` 二选一 | BIGINT 自增 + `public_id` ULID | 与全项目现有约定一致（内部 JOIN 快、对外防枚举） |
| `owner_id VARCHAR` | `BIGINT UNSIGNED`（= `users.id`） | 需要与 `users` 做 JOIN；`scope_id` 用 `CHAR(26)`（= `users.public_id`） |
| `message_id VARCHAR` | `BIGINT UNSIGNED`（= `messages.id`） | 现有 `messages.id` 是 BIGINT，避免字符串比较 |
| 无 `lock_version` | 增加 `lock_version INT` | 实现乐观锁（文档 §6 要求"乐观锁 + 预期版本校验"，但没给列） |
| 无 `memory_index_state` 的强制要求 | 纳入 P2 | 没有它就记不住 embedding 模型/维度，重建索引时无法校验 |

---

## 4. 索引与查询模式

| 查询 | 使用的索引 |
|---|---|
| 按用户列记忆 | `idx_memory_records_scope_owner (scope_id, owner_id, status)` |
| 按类别过滤 | `idx_memory_records_scope_category (scope_id, category, status)` |
| 最近更新 | `idx_memory_records_updated (updated_at)` |
| 版本回溯 | `uk_memory_versions (memory_id, version_number)` |
| 证据反查 | `idx_memory_evidence_source (conversation_id, message_id)` |
| 待同步事件 | `idx_memory_outbox_due (status, next_retry_at)` |

> P2 只做静态设计；**EXPLAIN 实测**放在 P3（有真实数据后）进行，届时补进本节。

---

## 5. 状态机（应用层校验，DB 不加约束）

```
pending_review ──approve──► approved ──update──► superseded
      │                        │
      └──reject──► rejected    ├──archive──► archived ──delete──► deleted
                               └──delete───► deleted
```

规则：
- 拒绝的候选不可被"静默激活"，只能作为新候选重提。
- `approved` 才能进入普通检索。
- 删除是软删（`deleted_at` + status），物理删除另行授权。

---

## 6. 迁移与授权

| 项 | 做法 |
|---|---|
| 迁移执行者 | **Flyway**（Girlfriend 应用启动时），`V5__memory_domain.sql` 只含 `CREATE TABLE` |
| 回滚 | 向下兼容：删表即可回滚，不涉及旧表；演练时验证 |
| 业务账号 | `scripts/memory-grants.sql` 创建 `memory_service`，**仅 8 张表**的 CRUD，无 DDL |
| 备份 | 沿用现有 `scripts/backup.sh`（整库 dump，自动覆盖新表） |

---

## 7. P2 验收对应

| 验收项（DATABASE §12） | P2 覆盖 |
|---|---|
| 迁移成功 | ✅ 临时库演练 |
| 现有数据不变 | ✅ 只加表 |
| 所有权/scope 约束 | ✅ 列与索引就绪（应用层校验在 P4） |
| 版本历史 | ✅ 表与唯一键就绪 |
| 审核可审计 | ✅ `memory_reviews` 只追加 |
| outbox 可靠 | ✅ 唯一事件 + 重试字段 |
| 删除可重试 | ✅ 三阶段完成标记 |
| 索引合理 | ⏳ EXPLAIN 留到 P3 |
