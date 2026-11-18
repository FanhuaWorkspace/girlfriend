# 实施计划（implementation-plan）

| 项 | 值 |
|---|---|
| 阶段 | P0 产出（依据 D1–D3 决策更新） |
| 日期 | 2026-11-18 |
| 路线 | **独立 memory-service（FastAPI + Mem0）+ Qdrant + 本地 BGE-M3** |

---

## 0. 目标形态

```
Girlfriend (Java 25, :60001)
   │  REST（内部网络，不暴露公网）
   ▼
memory-service (Python/FastAPI, :8100)   ← 新容器
   ├── Mem0 OSS（抽取/去重/检索编排）
   ├── BGE-M3（本地 embedding，1024 维）
   ├── MySQL 8.4（唯一权威，复用现有实例，新库 girlfriend_memory 还是同库新表 —— 待 P1 定）
   └── Qdrant（向量索引，可从 MySQL 重建）   ← 新容器
```

**不变量**：MySQL 权威、Qdrant 可重建、Girlfriend 只走 REST、不跨库直连、降级可用。

---

## 1. 阶段划分

### P1 — 契约与骨架（不接 Mem0）

| 任务 | 产出 | 验收 |
|---|---|---|
| 库表设计 | `docs/integration/memory-schema.md`（补上缺失的 DATABASE 设计） | 覆盖 versions / evidence / reviews / outbox / scope |
| Flyway 迁移 | `V5__memory_domain.sql`（只加表/列） | 生产库备份后执行成功，旧功能回归 |
| memory-service 骨架 | FastAPI + `/health` + 只读接口（search/get/timeline 返回空实现） | 容器可启动、健康检查 200 |
| Girlfriend 客户端 | `MemoryClient` 接口 + HTTP 实现 + **超时/失败降级** | memory-service 停掉时聊天照常 |
| Compose | 新服务 + Qdrant（`mem_limit`、日志轮转、仅内网） | `docker compose up` 成功 |

**停止点**：Girlfriend 能连上 memory-service 并降级；**不接 Mem0、不做向量**。

### P2 — Mem0 + Qdrant 打通

| 任务 | 说明 |
|---|---|
| Mem0 适配层 | 在 memory-service 内包一层 `Mem0Adapter`，禁用其 SQLite 历史（改用 MySQL 或关闭 history） |
| Qdrant collection | 维度由 embedding 决定；先建 collection 再做写入 |
| 写入链路 | MySQL 写入 → outbox → 向量化 → Qdrant，失败可重放 |
| 重建脚本 | 从 MySQL 全量重建 Qdrant 并校验条数 |

**停止点**：删 Qdrant 数据后能重建且检索一致；断 Qdrant 时回退关键词检索。

### P3 — Embedding 与抽取升级

| 任务 | 说明 |
|---|---|
| BGE-M3 部署 | **需先定形态**（ONNX int8 / 小模型 / 外部 API，见 decision-record §4） |
| 抽取换模型 | memory-service 内用模型抽取，规则兜底 |
| 语义去重 | 相似度阈值 + 人工审核队列 |
| 管理端 | 版本历史 / 证据 / 时间线页面 |

### P4 — 工具层与验收

| 任务 | 说明 |
|---|---|
| 工具接口 | `search_memory` / `propose_memory` / `get_memory` / `get_memory_timeline` / `submit_memory_feedback` / `delete_memory` |
| 工具安全 | 用户/scope/会话由服务端注入，**不信任模型传入** |
| 验收 | 按 `MEMORY_ACCEPTANCE.txt` 逐章对照 |

---

## 2. 内存预算（必须遵守）

| 组件 | 上限建议 | 备注 |
|---|---|---|
| memory-service（Mem0+FastAPI） | 400 MB | 不含模型 |
| Qdrant | 200 MB | 单机小数据量 |
| embedding（BGE-M3 int8） | 800 MB | 若换小模型则 200 MB |
| **合计** | **1.4 GB**（BGE-M3）/ **0.8 GB**（小模型） | 宿主可用 1.88 GB，swap 已用 463 MB |

> P1 阶段只上 memory-service + Qdrant（约 600 MB），embedding 留到 P3 —— 这样能先验证链路、再决定模型。

---

## 3. 主要风险

| 风险 | 影响 | 对策 |
|---|---|---|
| BGE-M3 内存挤压 Mailu | 邮件服务 OOM | P3 前做 24h 压测；优先小模型 |
| Mem0 默认 SQLite 历史 | 违反"无未管理 SQLite" | 配置 MySQL history 或关闭；P2 验证 |
| 双写不一致（MySQL/Qdrant） | 检索到已删记忆 | outbox + 定期对账脚本 |
| 新容器扩大攻击面 | 安全 | 仅内网、无公网端口、非 root、限资源 |
| 2 vCPU 上 embedding 慢 | 回复变慢 | 异步向量化，不阻塞回复 |

---

## 4. 进入 P1 的前置条件

- [x] G1 进程边界：独立服务
- [x] G2 Mem0：使用 sidecar
- [ ] **G3 embedding 形态**：需在 P3 前定（不阻塞 P1）
- [ ] 补写 memory-schema 设计（P1 第一件事）
- [ ] 确认 memory-service 写入哪个库（同实例新库 `girlfriend_memory` 还是新表）—— P1 决策
