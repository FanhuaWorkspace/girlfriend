# P4 记忆核心报告（P4_MEMORY_CORE_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P4 — Memory Core |
| 日期 | 2026-11-18 |
| 状态 | 完成，等待 P5（对话集成）批准 |
| 架构决策 | **MySQL 权威；Mem0 只做抽取；向量只保留 `memory_v1` 一套** |

---

## 1. 交付物

| 文件 | 内容 |
|---|---|
| `girlfriend-memory/app/core.py` | 去重阈值判定、乐观锁版本校验、内容规范化与过滤（纯函数，可测） |
| `girlfriend-memory/app/extract.py` | 抽取链路：Mem0 抽事实 → 精确+语义去重 → 写 `memory_records` 候选 + 证据 + pending 向量 |
| `girlfriend-memory/app/main.py` | 新增 `POST /v1/memories/extract`、`PUT /v1/memories/{id}`、`POST /v1/outbox/retry-dead`；`/health` 增加 `outboxDead` |
| `girlfriend-memory/app/qdrant_store.py` | 检索支持 `status` 过滤（默认 approved；去重时不过滤） |
| `girlfriend-memory/tests/test_core.py` | 14 个断言（阈值、版本冲突、规范化、过滤） |

---

## 2. 关键设计

### 2.1 单一权威、单一向量

| 数据 | 位置 | 说明 |
|---|---|---|
| 记忆正文/状态/版本 | **MySQL `memory_records`** | 唯一权威 |
| 证据/审核/反馈 | `memory_evidence` / `memory_reviews` / `memory_feedback` | 可追溯 |
| 向量 | **`memory_v1`** | 唯一检索路径 |
| Mem0 自己的集合 | `mem0_memories` | 仅抽取期间临时使用，**每次抽取后 `delete_all` 清空** |

这样避免了 P3 结束时"两套记忆"的分叉。

### 2.2 去重策略（两级）

1. **精确匹配**：同 scope 下按规范化内容查 `pending_review`/`approved`，命中即 `DUPLICATE`。
2. **语义匹配**：候选也会写入向量（status=`pending_review`），因此下一轮能比到未审核的候选；阈值：
   - `≥ 0.92` → DUPLICATE（丢弃）
   - `0.80–0.92` → POSSIBLE_CONFLICT（入库，供人工判断）
   - `< 0.80` → NEW

### 2.3 版本更新

`PUT /v1/memories/{id}` 要求 `expected_version`：
- 不匹配 → **409**，消息含 `expected/current`
- 匹配 → 写入新版本行（`change_type=update`）、记录回到 `pending_review`

---

## 3. 生产验证证据

| 场景 | 结果 |
|---|---|
| 抽取「我在学 Rust，喜欢喝美式咖啡」 | `extracted 2 / stored 2 / dups 0` |
| 再次抽取同样内容 | `extracted 2 / stored 1 / **dups 1**` |
| 版本更新 expected=1 | `200 {"version":2}` |
| 过期更新 expected=1（当前 2） | **`409 version conflict: expected 1, current 2`** |
| 未审核时检索 | `count 0`（pending 不进上下文） |
| 审核通过后检索 | `count 1`，score 0.512 |
| 清理后 | records 0，`memory_v1` points 0 |

单元测试：**14 passed**（本地 pytest）。

---

## 4. 已知问题

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | 去重只命中 1/2 | 措辞差异导致相似度略低于阈值（0.92） | P5 用真实数据调阈值，或引入冲突提示 |
| 2 | 抽取耗时 ~3–5 s（一次 LLM 调用） | 不能同步阻塞回复 | P5 改为回复后异步抽取 |
| 3 | Mem0 历史仍在 SQLite（12 KB，受管卷） | 轻微偏离文档 | 定期归档；运维文档登记 |
| 4 | `dead` 事件仅能通过接口重试 | 无 UI 可见 | P7 管理端补 |
| 5 | 冲突（POSSIBLE_CONFLICT）尚无处理流程 | 只会入库 | P7 审核界面标记 |

---

## 5. 下一阶段（P5 — Conversation Integration）

| 任务 | 说明 |
|---|---|
| 检索注入 | Girlfriend 回复前调 `/v1/memories/search`，800ms 超时，失败回退现有关键词检索 |
| 异步抽取 | 回复发出后异步调 `/v1/memories/extract`，不阻塞对话 |
| 配置开关 | `memory.enabled`、`memory.remote.url`、阈值等进 `system_configs` |
| 灰度 | 先只对当前用户开启，观察一周 |
| 回归 | 现有 116 个 Java 测试 + 新增集成测试 |

---

## 6. 结论

P4 完成：抽取、去重、版本、审核、单向量权威链路全部跑通并有生产证据。

**准备进入 P5：把这条链路接回 Girlfriend 的对话流程。**
