# P2 数据库阶段报告（P2_DATABASE_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P2 — Database |
| 日期 | 2026-11-18 |
| 状态 | 完成，等待 P3（Mem0 + Qdrant）批准 |
| 生产库 | **未修改**（演练在临时库进行并已删除） |

---

## 1. 交付物

| 文件 | 内容 |
|---|---|
| `girlfriend-server/src/main/resources/db/migration/V5__memory_domain.sql` | 8 张 `memory_*` 新表（只 `CREATE TABLE`，不改旧表） |
| `docs/integration/memory-schema.md` | 具体设计：字段、索引、外键、状态机、与现有库的兼容、有意的偏离 |
| `scripts/memory-grants.sql` | `memory_service` 独立账号 + 8 张表的表级 CRUD 授权（无 DDL），**未执行** |

---

## 2. 迁移演练（服务器临时库）

| 项 | 结果 |
|---|---|
| 临时库 | `girlfriend_migrate_test`（演练后已 DROP） |
| 执行耗时 | **327 ms** |
| 建表数 | **8**（records / versions / evidence / reviews / feedback / outbox / deletion_jobs / index_state） |
| 外键 | **4**（versions / evidence / reviews / feedback → `memory_records.id`，`ON DELETE CASCADE`） |
| 索引抽查 | `memory_records`：`PRIMARY`、`uk_memory_records_public`、`idx_memory_records_scope_owner(scope_id,owner_id,status)`、`idx_memory_records_scope_category(scope_id,category,status)`、`idx_memory_records_updated` |
| 生产库前后对比 | 表数 **17 → 17**、`messages` **59 → 59**（完全未变） |
| 打包验证 | `jar tf` 确认 `BOOT-INF/classes/db/migration/V5__memory_domain.sql` 已在产物内 |

---

## 3. 设计要点（与文档的偏离已记录）

| 项 | 文档 | 实际 | 理由 |
|---|---|---|---|
| 主键 | `BIGINT / UUID` 二选一 | BIGINT 自增 + `public_id CHAR(26)` | 与全项目一致 |
| `owner_id` | VARCHAR | `BIGINT UNSIGNED`（= `users.id`） | 需要 JOIN |
| `message_id` | VARCHAR | `BIGINT UNSIGNED`（= `messages.id`） | 与现有表对齐 |
| 乐观锁 | 要求但无字段 | 新增 `lock_version INT` | 实现"预期版本校验" |
| `memory_index_state` | 可选 | 纳入 P2 | 记录 embedding 模型/维度，重建索引必需 |
| 现有 `memories` 表 | 未提 | 保留为 legacy，不删 | 不破坏现有功能（A9） |

---

## 4. 已知问题

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | V5 尚未在生产执行 | 新表不存在于生产库 | 部署时由 Flyway 自动执行（需你授权部署） |
| 2 | `memory-grants.sql` 未执行 | `memory_service` 账号不存在 | P3 部署 memory-service 前执行 |
| 3 | 索引未做 `EXPLAIN` 实测 | 查询计划未验证 | P3/P4 有真实数据后补 |
| 4 | 新旧状态值并存 | 可能混淆 | 应用层映射（A10），P5 双读时统一 |
| 5 | `memory_scopes` 表未建 | scope 依赖 `users.public_id` | 单用户阶段够用；多用户时再建 |

---

## 5. 安全考虑

- 迁移只加表，不改不改列，不存在破坏性 DDL。
- 授权脚本给 memory-service 的权限**仅限 8 张表的 CRUD**，无 DDL、无业务表访问。
- 迁移文件随应用启动执行，生产执行前仍会走备份（现有 systemd timer 每日 03:00 备份）。

---

## 6. 下一阶段（P3 — Mem0 + Qdrant）计划

| 任务 | 说明 |
|---|---|
| memory-service 骨架 | FastAPI + `/health` + 配置装载（DB/令牌/模型路径） |
| Mem0 兼容性 PoC | 选定版本，实测 add/search/delete，确认 history 不用 SQLite |
| Qdrant 容器 | `memory_v1` collection，512 维，无公网端口，mem_limit 200m |
| outbox 消费者 | 从 `memory_outbox` 取事件 → 生成向量 → 写 Qdrant |
| 重建脚本 | 从 MySQL 全量重建 Qdrant 并校验条数 |
| 资源验证 | 启动后观察 24h，确认 Mailu 不受影响 |

**停止点**：Qdrant 可重建、可降级，且内存占用在预算内。

---

## 7. 结论

P2 完成：库表设计与迁移落地、临时库演练通过、生产库零变更。

**准备进入 P3（Mem0 + Qdrant）。**
