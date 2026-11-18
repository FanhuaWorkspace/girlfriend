# P3 Mem0 + Qdrant 阶段报告（P3_MEM0_QDRANT_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P3 — Mem0 + Qdrant |
| 日期 | 2026-11-18 |
| 状态 | 完成（Mem0 兼容性有阻塞结论），等待 P4 批准 |
| 生产影响 | app 重启一次（Flyway 应用 V5）；新增 2 个容器；业务数据未变（messages 59 / users 2） |

---

## 1. 交付物

| 文件/组件 | 说明 |
|---|---|
| `girlfriend-memory/` | FastAPI 服务：`/health`、检索、读取、时间线、候选、审核、反馈、删除、Mem0 PoC |
| `girlfriend-memory/app/embedding.py` | 本地 ONNX 推理（onnxruntime + tokenizers，CLS 池化 + L2 归一化） |
| `girlfriend-memory/app/outbox.py` | MySQL→Qdrant 异步同步，指数退避，10 次失败置 `dead` |
| `girlfriend-memory/app/reindex.py` | 从 MySQL 全量重建 Qdrant 并写 `memory_index_state` |
| `deployment/docker-compose.yml` | 新增 `qdrant`（200m）与 `memory-service`（450m），profile `memory`，均无宿主端口 |
| `scripts/memory-grants.sql` | 已执行：`memory_service` 账号，32 项表级授权（8 表 × CRUD） |

---

## 2. 关键实测证据

### 2.1 服务健康

```json
{"status":"UP","components":{"mysql":"UP","qdrant":"UP",
 "embedding":{"model":"BAAI/bge-small-zh-v1.5","dims":512,"loaded":true}},
 "collection":"memory_v1","points":0,"outboxPending":0}
```

### 2.2 端到端冒烟（propose → approve → outbox → 语义检索 → 删除）

| 步骤 | 结果 |
|---|---|
| 提交候选 | `200 pending_review` |
| 审核通过 | `200 approved` |
| 首次检索 | `count 0`（outbox 尚未消费） |
| 二次检索（10s 后） | **命中 1 条，score 0.4958** |
| 时间线 | 返回 record + version + review |
| 软删除 | `200 deleted` |
| 删除后检索 | `count 0`（Qdrant 已同步删除） |

### 2.3 索引重建

```
python -m app.reindex -> {'ok': 1, 'failed': 0, 'points': 1}
```

### 2.4 资源占用（模型已加载）

| 容器 | 内存 | 上限 |
|---|---|---|
| girlfriend-memory | 66–215 MB | 450 MB |
| girlfriend-qdrant | 92 MB | 200 MB |
| girlfriend-app | 233 MB | 768 MB |
| girlfriend-mysql | 236 MB | 800 MB |
| girlfriend-napcat | 185 MB | 512 MB |

宿主：3.8 GB 总量，可用 1.8 GB；Mailu 全部 healthy；`services.fanhua.moe`、`fanhua.moe` 均 200。

> 观察窗口：约 **40 分钟**（非 24 小时）。24 小时观察需要持续运行，已在下一阶段计划中保留。

---

## 3. 三个必须记录的发现

### F1 — fastembed 的模型源被阻断（已解决）

- 现象：`https://storage.googleapis.com/qdrant-fastembed/...` 返回 **403**，fastembed 无法下载模型。
- 处置：改从 `hf-mirror.com` 下载 `Xenova/bge-small-zh-v1.5` 的 ONNX（91 MB）+ tokenizer，落到容器卷；服务改为 **onnxruntime 直推**，不再依赖 fastembed 的下载源。
- 结果：512 维、首调用 0.69 s（含加载），后续 ~50–100 ms。

### F2 — Mem0 OSS 无法直接使用本地 embedding（**阻塞**）

- 实测：`/v1/poc/mem0` →
  `OpenAIError: The api_key client option must be set ... OPENAI_API_KEY`
- 原因：Mem0 默认 embedder 是 OpenAI；要接本地模型必须实现 `EmbeddingBase` 适配器（或接 OpenAI 兼容 embedding API）。
- 影响：**Mem0 目前只能作为"待接入"组件**，P3 的检索/写入链路走的是我们自己的实现（已证明可用）。
- 选项：
  - **A**：写 Mem0 自定义 embedder 适配器（包一层我们的 ONNX），P4 完成；
  - **B**：Mem0 只用其抽取/管理，embedding 走外部 API（与"本地 BGE"决策冲突）；
  - **C**：不用 Mem0，P4 自研抽取 + 去重（工作量中等，但无额外运行时）。

### F3 — 两个环境细节（已解决）

- MySQL 8.4 默认 `caching_sha2_password`，pymysql 必须装 `cryptography`，否则连不上。
- outbox 事件在模型下载失败期间重试满 10 次变 `dead`；修复后需手工重置（已清理），后续可加入"dead 事件告警"。

---

## 4. 已知问题

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | Mem0 未真正接入 | 文档要求的 Mem0 能力缺失 | P4 决策 A/B/C |
| 2 | 模型文件 91 MB 在容器卷，不入 Git | 重建环境需重新下载 | 已 scp 回本机 `.models/` 备用 |
| 3 | 无 dead 事件告警 | 同步失败需人工查 | P4 加日志/后台提示 |
| 4 | 检索未接回 Girlfriend | 聊天尚未使用新服务 | P5 |
| 5 | 索引未做 EXPLAIN | 查询计划未验证 | P4/P5 |
| 6 | 软删记录留在表里 | 少量垃圾行 | 定时清理（P7） |

---

## 5. 安全

- 两个新容器**均无宿主端口**，仅 Docker 内网。
- memory-service 以 uid 10002 非 root 运行，`MEMORY_SERVICE_TOKEN` 校验（未配置则拒绝服务）。
- 数据库账号仅 8 张 `memory_*` 表 CRUD，无 DDL、无业务表访问。
- 日志不含记忆正文与密钥。

---

## 6. 下一阶段（P4 — Memory Core）建议

| 任务 | 说明 |
|---|---|
| Mem0 决策落地 | 先尝试选项 A（自定义 embedder 适配器），失败则退 C |
| 抽取链路 | 会话结束后异步抽取 → `propose` → 候选队列 |
| 去重与冲突 | 语义相似度阈值 + 冲突标记 |
| 版本更新 | `PUT /v1/memories/{id}` + 乐观锁 + 新版本 |
| dead 事件处理 | 告警 + 一键重放 |
| 集成测试 | 覆盖抽取/去重/版本/审核/删除 |

---

## 7. 结论

P3 完成：memory-service + Qdrant 已部署并跑通完整链路（写入→同步→语义检索→删除同步），资源占用远低于预算（新增约 160–215 MB）。

**Mem0 存在明确阻塞（需要 embedding 适配器），P4 第一件事就是解决它。**

