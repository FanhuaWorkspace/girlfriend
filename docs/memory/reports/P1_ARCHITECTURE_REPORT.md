# P1 架构决策报告（P1_ARCHITECTURE_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P1 — Architecture（定稿集成决策） |
| 日期 | 2026-11-18 |
| 依据 | `memory/MEMORY_MAIN.txt`（481 行）、`MEMORY_DATABASE.txt`（465 行）、`MEMORY_ARCHITECTURE.txt`、`MEMORY_INTERGRATION.txt`、`MEMORY_ACCEPTANCE.txt` |
| 前置 | P0 报告 `docs/integration/*.md` |
| 状态 | 完成，等待 P2（Database）批准 |

---

## 1. 两份文档的审阅结论

### 1.1 MEMORY_MAIN.txt（重写后）

| 项 | 结论 |
|---|---|
| 完整性 | ✅ 481 行，不再截断；阶段表（P0–P8 + FINAL）、测试要求、失败处理、资源约束、交付物格式都齐了 |
| 关键变化 | §5 不再假设"直接 import Mem0"，改为允许"本地适配进程"，但明确 **"不要自动创建公网可访问的独立 Memory API 服务"** |
| 待修正 | ① 文件头 `Architecture: Embedded Memory Module` 与 §5 允许独立进程的表述仍不一致；② §2 引用 `docs/memory/*.md`，实际文件在 `memory/*.txt`（五个文件）；③ 文件名 `INTERGRATION` 拼写错误 |

### 1.2 MEMORY_DATABASE.txt（重写后）

| 项 | 结论 |
|---|---|
| 完整性 | ✅ 465 行，是**真正的库表设计**：7 张核心表 + 5 张可选表、状态机、版本策略、事务、索引、迁移要求、保留策略、验收标准 |
| 表清单 | `memory_records` / `memory_versions` / `memory_evidence` / `memory_reviews` / `memory_feedback` / `memory_outbox` / `memory_deletion_jobs`（可选：entities / relations / tags / index_state / audit_logs） |
| 待澄清 | ① §1 说"不要不必要地新建第二个库/schema"，但独立服务必然要自己的数据库连接——需明确是"同实例同库"还是"同实例新库"；② 未给具体 SQL 类型/DDL（P2 补）；③ 状态值（`pending_review/approved/...`）与现有 `memories` 表（`PENDING/ACTIVE/...`）不同，需映射方案；④ 未定义 `memory_scopes` 表，但 `scope_id` 到处出现 |

---

## 2. P1 决策（定稿）

| ID | 决策 | 理由 |
|---|---|---|
| **A1** | memory-service 作为**内部服务**，只监听 Docker 内网 `memory-service:8100`，**不映射宿主端口、不经 nginx 暴露** | 满足 MAIN §5「不要公网可访问的独立 Memory API」；外部只能通过 Girlfriend 的管理端访问 |
| **A2** | **同一个 MySQL 实例、同一个库 `girlfriend`**，新表统一 `memory_` 前缀 | DATABASE §1 明确"不要不必要地新建第二个库"；运维简单（备份/恢复一套） |
| **A3** | memory-service 使用**独立数据库账号**，仅授予 `girlfriend.memory_*` 表的 SELECT/INSERT/UPDATE/DELETE（表级授权），**不给 DDL** | 最小权限；迁移仍由 Girlfriend 的 Flyway 执行 |
| **A4** | **Flyway 是唯一迁移执行者**（Girlfriend 应用启动时跑），memory-service 只读写数据 | DATABASE §10「使用已有的迁移框架」；避免 Python 侧再造一套 Alembic |
| **A5** | Embedding 用 **bge-small-zh-v1.5（512 维）**，跑在 memory-service 内（ONNX/sentence-transformers），模型版本写入 `memory_index_state` | 你的选择；512 维内存占用可控（~150 MB），CPU 可承受 |
| **A6** | Mem0 OSS 作为 memory-service 的**内部适配层**，禁用其 SQLite 历史（改用 MySQL 或关闭 history） | 满足「不得引入未管理的 SQLite」；P3 需实测 Mem0 版本能力 |
| **A7** | Qdrant 独立容器，**无公网端口**，collection 名 `memory_v1`，向量维度 512，payload 按 DATABASE §8 | 可重建、可回滚；维度变更即换 collection |
| **A8** | Girlfriend 通过 `MemoryClient` 接口访问（HTTP），**超时 800ms、失败即降级到现有关键词检索** | MAIN §10 失败处理；现有 `MemoryRetriever` 保留为 fallback |
| **A9** | 现有 `memories` 表**保留不动**，作为 legacy；新数据写 `memory_records`。P5 迁移期双读（新优先、旧兜底），P7 再决定是否下线 | 不破坏现有功能与数据 |
| **A10** | 新旧状态值映射：`PENDING→pending_review`、`ACTIVE→approved`、`REJECTED→rejected`、`DISABLED→archived`、`DELETED→deleted` | 保证管理端语义一致 |

---

## 3. 目标形态（定稿）

```
Girlfriend (Java 25, :60001, 仅 127.0.0.1)
   │  MemoryClient（内部 HTTP + 共享令牌，800ms 超时）
   ▼
memory-service (Python/FastAPI, :8100, 仅 Docker 内网)     ← 新容器，mem_limit 400m
   ├── Mem0Adapter（禁用 SQLite 历史）
   ├── bge-small-zh-v1.5（512 维，内存推理）
   ├── MySQL 8.4（同实例同库，表级最小权限）              ← 复用现有容器
   └── Qdrant（memory_v1，512 维）                        ← 新容器，mem_limit 200m
```

**不变量**：MySQL 权威、Qdrant 可重建、Girlfriend 只走 REST、不跨库直连、memory 不可用时聊天不中断。

---

## 4. 接口契约（Girlfriend ↔ memory-service）

| 方法 | 路径 | 用途 | 超时 |
|---|---|---|---|
| GET | `/health` | 健康检查（含 Qdrant/DB/模型状态） | 1s |
| POST | `/v1/memories/search` | 语义检索（只返回 approved） | 800ms |
| POST | `/v1/memories/propose` | 提交候选（默认 `pending_review`） | 2s |
| GET | `/v1/memories/{id}` | 读取单条（含版本与证据） | 800ms |
| PUT | `/v1/memories/{id}` | 提交更新候选（带 expectedVersion） | 2s |
| GET | `/v1/memories/{id}/timeline` | 版本/审核时间线 | 800ms |
| POST | `/v1/memories/{id}/feedback` | 反馈 | 2s |
| POST | `/v1/memories/{id}/approve` | 审核通过（仅管理端触发） | 2s |
| POST | `/v1/memories/{id}/reject` | 审核拒绝 | 2s |
| DELETE | `/v1/memories/{id}` | 删除任务（幂等、可重试） | 2s |

**鉴权**：`Authorization: Bearer <MEMORY_SERVICE_TOKEN>`（环境变量，不入 Git）。
**身份注入**：`X-Scope-Id` / `X-Owner-Id` 由 Girlfriend 服务端填入，**不接受模型传入**。
**响应包装**：沿用现有 `{code,message,data,traceId}`。

---

## 5. 数据映射（关键字段）

| memory-service | Girlfriend 现有 |
|---|---|
| `scope_id` | `users.public_id`（当前单用户 = 该用户） |
| `owner_id` | `users.id` |
| `memory_evidence.conversation_id` | `conversations.public_id` |
| `memory_evidence.message_id` | `messages.id` |
| `source_type` | `conversation` / `manual` / `import` |
| `category` | 复用现有 `MemoryType`（PREFERENCE/EVENT/FACT/RELATIONSHIP）→ 存大写 |

---

## 6. 资源预算（定稿）

| 组件 | 上限 | 说明 |
|---|---|---|
| memory-service（含 bge-small-zh） | 450 MB | Python + ONNX/ST + 模型 |
| Qdrant | 200 MB | 小数据量 |
| **新增合计** | **≈650 MB** | 宿主可用 1.88 GB，留 1.2 GB 余量给 Mailu 波动 |

现有三容器不变（app 768 / mysql 800 / napcat 512）。

---

## 7. 风险与对策

| 风险 | 对策 |
|---|---|
| Mem0 版本能力与预期不符（尤其 history/SQLite） | P3 先做最小 PoC（add/search/delete 各一次）再集成；不通过则改为自研适配层 |
| Qdrant 与 MySQL 不一致 | outbox + 每日对账脚本；Qdrant 可全量重建 |
| 双服务部署复杂度上升 | 单一 Compose 项目；health 检查串起来；文档更新 DEPLOYMENT/OPERATIONS |
| 512 维模型语义质量不如 BGE-M3 | 先用现有 50 条真实消息做召回对比，不达标再议 |
| 服务间鉴权令牌泄露 | 令牌仅存 `.env`，容器内环境变量，不写日志 |

---

## 8. 与四份文档的偏差（已记录，不隐瞒）

| 文档要求 | 本决策 | 原因 |
|---|---|---|
| "Embedded Memory Module"（MAIN 头 / ARCHITECTURE §1） | 独立内部服务 | 你的 G1 决策；MAIN §5 已允许"本地适配进程" |
| `memories` 表未在 DATABASE 中出现 | 保留为 legacy，不删除 | 不破坏现有功能（MERGE 禁止删功能） |
| 表名 `memory_records` | 采用 | 与现有 `memories` 区分，便于双读过渡 |
| `docs/memory/` 路径 | 实际文件在 `memory/` 根目录 | 按实际文件审计，未擅自搬动 |

---

## 9. 下一阶段（P2 — Database）计划

1. 写 `docs/integration/memory-schema.md`（把 DATABASE 的表格落成具体 DDL：类型、索引、外键、字符集）。
2. Flyway `V5__memory_domain.sql`：只加表，不改旧表（`memory_records` / `versions` / `evidence` / `reviews` / `feedback` / `outbox` / `deletion_jobs` / `index_state`）。
3. 建独立 DB 账号 + 表级授权（SQL 脚本，不自动执行）。
4. 在**临时库** `girlfriend_migrate_test` 上演练迁移 + 回滚，记录耗时。
5. 迁移报告 `docs/memory/reports/P2_DATABASE_REPORT.md`。

**停止点**：迁移在临时库验证通过，等批准后再上生产库。

---

## 10. 结论

P1（架构定稿）完成：进程边界、存储位置、迁移归属、Mem0 形态、Embedding 选型、接口契约、资源预算、降级策略全部确定，10 项决策落档。

**准备进入 P2（数据库）。**
