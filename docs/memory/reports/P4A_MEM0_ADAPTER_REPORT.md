# P4-A：Mem0 适配器报告（P4A_MEM0_ADAPTER_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P4（子任务 A）— Mem0 接入 |
| 日期 | 2026-11-18 |
| 结论 | ✅ **Mem0 OSS 已在生产容器内跑通**（本地 ONNX embedding + DeepSeek LLM） |

---

## 1. 目标

P3 发现 Mem0 默认 embedder 是 OpenAI，与"本地 bge-small-zh"冲突。本阶段目标是写一个 `EmbeddingBase` 适配器，让 Mem0 使用本地向量。

---

## 2. 实现

| 文件 | 内容 |
|---|---|
| `girlfriend-memory/app/mem0_adapter.py` | `LocalOnnxEmbedding(EmbeddingBase)` + `EmbedderFactory` 工厂 patch + 单例 `Memory` |
| `girlfriend-memory/app/main.py` | 新增 `/v1/mem0/add`、`/v1/mem0/search`、`/v1/mem0/delete`、`/v1/mem0/status`（均需 Bearer） |
| `deployment/docker-compose.yml` | memory-service 增加 `LLM_API_KEY/LLM_BASE_URL/LLM_MODEL` 透传、`MEMORY_MEM0_ENABLED`、卷改为 `./data/memory:/data` |

### 三处踩坑（都已解决）

| # | 现象 | 原因 | 解决 |
|---|---|---|---|
| 1 | `Unsupported embedding provider: local_onnx` | Mem0 在 **pydantic 层**校验 provider 白名单，早于工厂调用 | 配置里写合法 provider（`openai`），在 `EmbedderFactory.create` 里**强制返回本地实现** |
| 2 | `'dict' object has no attribute 'embedding_dims'` | 自定义类没继承 mem0 的 `EmbeddingBase`，config 仍是 dict | 继承 `EmbeddingBase`，并把 dict 转成 `BaseEmbedderConfig` |
| 3 | `Invalid top_p value` (400) | DeepSeek 要求 `top_p ∈ (0,1]`，mem0 默认值越界 | LLM 配置显式 `top_p: 1.0`、`max_tokens: 2000` |

---

## 3. 实测证据（生产容器，真实 DeepSeek 调用）

### 3.1 状态

```json
{"enabled":true,"collection":"mem0_memories",
 "historyPath":"/data/mem0/history.db","ready":true,"error":null}
```

### 3.2 add（Mem0 自己做了拆分）

输入：`用户叫阿华，最近在学 Rust，想做个命令行工具`

```json
[{"memory":"用户叫阿华","event":"ADD"},
 {"memory":"最近在学 Rust","event":"ADD"},
 {"memory":"想做个命令行工具","event":"ADD"}]
```

### 3.3 search（本地向量的语义检索）

| 查询 | 命中 | 分数 |
|---|---|---|
| 他最近在学什么 | 最近在学 Rust | **0.688** |
| 他喜欢喝什么 | 阿华喜欢喝美式咖啡 | **0.550** |

### 3.4 delete

`POST /v1/mem0/delete {user_id: p4test}` → 200，随后检索为空。

---

## 4. 与文档要求的一个偏差（必须记录）

| 要求 | 实际 | 说明 |
|---|---|---|
| "不得引入未管理的 SQLite" | Mem0 历史库落在 `/data/mem0/history.db`（12 KB） | 位于**受管卷** `deployment/data/memory/mem0/`，随备份一起处理；但仍是一个 SQLite 文件 |

后续处理选项：
- 定期归档/清理历史（简单）；
- 关闭 mem0 history（若版本支持）；
- 自研替代（成本高，不推荐）。

**当前判定：可接受，但需在运维文档登记。**

---

## 5. 资源

| 容器 | 内存 | 上限 |
|---|---|---|
| girlfriend-memory（含模型 + mem0） | 248 MB | 450 MB |
| girlfriend-qdrant | 96 MB | 200 MB |

宿主可用 1.63 GB，Mailu 正常。

---

## 6. 下一步

| 任务 | 说明 |
|---|---|
| 抽取链路 | 会话结束 → 调 Mem0 `add` → 落到 `memory_records` 候选（而不是只存 mem0 内部） |
| 双写一致性 | Mem0 的存储与 `memory_records` 的关系需要明确（当前是两套：`mem0_memories` 与 `memory_v1`） |
| 去重/冲突 | 用 Mem0 的 search 结果做相似度判定 |
| 版本更新 | `PUT /v1/memories/{id}` + 乐观锁 |
| dead 事件告警 | outbox 失败可见化 |

> 注意：目前 **两套向量集合并存**（我们的 `memory_v1` 与 mem0 的 `mem0_memories`）。P4 主体必须二选一作为权威检索路径，否则会出现"两套记忆"。
