# Project Girlfriend 现状审计（project-girlfriend-audit）

| 项 | 值 |
|---|---|
| 阶段 | P0 |
| 日期 | 2026-11-18 |
| 版本 | `1.0.0`（线上运行中） |
| 依据 | 实际代码 + Flyway 迁移 + 线上健康接口 |

---

## 1. 技术栈实际版本

| 项 | 文档假设 | **实际** |
|---|---|---|
| Java | 21 | **25**（Zulu 25.0.4 / 服务器 openjdk-25） |
| Spring Boot | 3.x 系 | **4.1.2** |
| 构建 | Maven | Maven 3.9.16 |
| 数据库 | MySQL 8.4 | MySQL 8.4（Docker，容器内网） |
| 迁移 | — | **Flyway V1–V4** |
| 持久层 | — | Spring Data JPA / Hibernate 7 |
| 前端 | — | Astro + Vue 3（打进 jar，`/gf/admin/`） |
| 协议端 | — | NapCat + OneBot 11（Docker） |
| 部署 | — | Docker Compose（app / mysql / napcat） |

---

## 2. 包结构与职责（`moe.fanhua.girlfriend`）

| 包 | 职责 | 与 Memory 的关系 |
|---|---|---|
| `gateway` | OneBot 事件解析/发送/签名校验/去重 | 记忆证据来源（消息入库） |
| `conversation` | 对话编排、上下文、摘要、主用户解析 | **调用** `MemoryRetriever` 注入记忆 |
| `llm` | OpenAI 兼容客户端、Provider 管理、Prompt 组装、用量 | 抽取/生成可用 |
| `persona` | 人格配置与版本 | 抽取时提供人格语境 |
| `memory` | **现有记忆子系统**（见 §3） | 待扩展 |
| `emotion` | 六态情绪 | 无关 |
| `proactive` | 主动任务调度、AI 生成、限额 | 无关（但可复用 LLM） |
| `security` | JWT、登录、改密 | 管理端鉴权 |
| `audit` | 审计日志 + 写操作拦截器 | 可作为 Review Record 的一部分 |
| `system` | 健康检查、系统配置 | 降级开关可放这里 |
| `common` / `crypto` / `web` / `config` | 基础设施 | — |

---

## 3. 现有记忆子系统（重点）

| 组件 | 实现 | 与目标差距 |
|---|---|---|
| `MemoryEntity` | `memories` 表：type/content/importance/confidence/status/enabled/is_sensitive/expires_at/version/source_message_ids | 缺 scope、证据表、软链时间线 |
| `MemoryExtractor` | **正则规则**（偏好/事实/事件/关系/显式记住；疑问句排除；敏感识别） | 目标是模型/Mem0 抽取 |
| `MemoryRetriever` | 中文 2-gram 重合 ×0.60 + 重要性 ×0.25 + 时间衰减 ×0.15，Top-5，池上限 200 | 目标是 Qdrant 语义检索 |
| `MemoryService` | 候选审核（approve/reject/edit）、禁用/启用、软删、导出 | 缺版本表与时间线 |
| `MemoryController` | `/api/v1/memories`、`/candidates`、`/search` | 可复用 |
| 注入 | `ConversationService` 组 Prompt 前检索，结果进「背景信息」段 | 已满足"检索前注入" |
| 敏感策略 | 敏感记忆必须二次确认，且**永不注入** | 目标文档未要求，属额外安全约束 |

**已实测的行为**：删除后检索返回空；禁用后不召回；重启后仍生效。

---

## 4. 数据库现状

| 表 | 用途 |
|---|---|
| `users` / `conversations` / `messages` / `conversation_summaries` | 会话 |
| `memories` / `memory_relations` | 记忆（`memory_relations` 建了但**未使用**） |
| `personas` / `persona_versions` | 人格 |
| `emotion_states` | 情绪 |
| `scheduled_tasks` / `scheduled_task_logs` | 主动任务 |
| `llm_providers` / `llm_usage_logs` | 模型与用量 |
| `system_configs` | 系统配置 |
| `audit_logs` | 审计 |
| `admin_users` | 后台账号 |

缺（目标要求）：`memory_versions`、`memory_evidence`、`memory_reviews`、`memory_outbox`、`memory_scopes`。

---

## 5. 运行时与资源

| 项 | 实测 |
|---|---|
| 容器 | app 768 MB 上限（实测 ~234 MB）、mysql 800 MB（~311 MB）、napcat 512 MB（~208 MB） |
| 宿主 | 3.8 GB RAM，还需容纳 Mailu（~1.2 GB）；磁盘 33 GB（清理后可用 11 GB） |
| 延迟 | 健康接口 14–33 ms；消息端到端 1.6–3.7 s |
| 测试 | **116 个单元测试**通过 |

---

## 6. 与目标集成相关的关键事实

1. **没有工具调用**：`llm` 包只有 chat completions，没有 function calling 的任何实现。
2. **没有向量/embedding**：代码中搜不到 `qdrant`、`mem0`、`embedding`。
3. **单一真实用户**：`users` 表 2 行，其中 1 行是机器人自号（已排除）。
4. **LLM 供应商**：DeepSeek（`deepseek-flash`），**未提供 embedding 接口**。
5. **降级能力已有**：记忆检索异常不影响回复。

---

## 7. 可复用 / 需修改 / 需新增

**可直接复用**：消息落库、Prompt 组装、LLM 客户端、审核状态机、管理端记忆页、审计。
**需修改**：`memories` 表（加 scope/status 扩展）、`MemoryService`（加版本与证据）、`ConversationService`（改为面向接口的检索）。
**需新增**：版本表、证据表、审核记录、outbox、embedding 抽象、Qdrant adapter（或替代）、tool-calling 层（若本期做工具）。
