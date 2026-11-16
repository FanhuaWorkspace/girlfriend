# Project Girlfriend — 软件需求规格说明书（SRS）

| 项 | 值 |
|---|---|
| 版本 | 1.0.0 |
| 日期 | 2026-11-16 |
| 阶段 | Phase 1 |
| 状态 | 待审批 |
| 上游 | `docs/PRD.md`（FR-* 编号沿用） |
| 下游 | `docs/ARCHITECTURE.md`、`docs/DATABASE.md`、`docs/API.md` |

---

## 1. 范围

本文件把 PRD 的功能需求转化为**可实现、可测试**的规格：输入、处理、输出、状态、异常、约束。

**系统边界：**

```
┌──────────────┐        ┌──────────────────────────────┐
│ QQ 客户端     │◀──────▶│ NapCat (OneBot 11)           │
└──────────────┘        └──────────────┬───────────────┘
                                       │ HTTP/WS
                        ┌──────────────▼───────────────┐
                        │ Project Girlfriend Server    │
                        │  gateway / conversation /    │
                        │  persona / memory / emotion /│
                        │  proactive / llm / admin     │
                        └───────┬───────────┬──────────┘
                                │           │
                          MySQL 8      OpenAI 兼容 LLM API
```

**不在系统内**：QQ 协议实现本身、LLM 模型本身、邮件系统、宿主机其他服务。

---

## 2. 参与者

| 参与者 | 说明 | 权限 |
|---|---|---|
| 用户（Owner） | 唯一终端用户，通过 QQ 与角色对话 | 对话、确认记忆、设置提醒 |
| 管理员 | 同一自然人，通过后台管理 | 全部配置与数据管理 |
| QQ 协议端 | NapCat，外部进程 | 通过 OneBot 协议收/发消息 |
| LLM 提供方 | 外部 HTTP API | 无状态调用 |

> v1 中"用户"与"管理员"是同一人，但权限模型分离，为未来多用户留位。

---

## 3. 术语

| 术语 | 定义 |
|---|---|
| 归一化消息 | 内部统一的 `InboundMessage`，与 QQ 协议解耦 |
| 会话（Conversation） | 与一个用户、一个人格的连续消息流 |
| 候选记忆 | 从对话抽取、等待审核的记忆草稿 |
| 记忆条目 | 已确认、可被检索的记忆 |
| 情绪态 | 六态枚举，影响措辞不影响事实 |
| 主动任务 | 定时/一次性/跟进类发送计划 |
| 幂等键 | 用于去重的稳定标识（如 QQ message_id） |
| 上下文窗口 | 注入 Prompt 的最近消息集合 |

---

## 4. 用例

### UC-01 接收并回复消息（P0）

**参与者**：用户、QQ 协议端、系统

**前置**：网关已连接；人格已启用；LLM Provider 可用。

**主流程**：
1. 网关收到 OneBot 事件 → 校验事件类型为私聊消息。
2. 归一化为 `InboundMessage{externalId, userId, text, timestamp}`。
3. 幂等检查：`externalId` 已处理过 → 直接结束（不重复回复）。
4. 解析/创建用户与会话；加载人格。
5. 加载最近 20 条消息 + 会话摘要（若存在）。
6. 检索相关记忆（Top-K，默认 K=5）。
7. Prompt Builder 组装：System + Persona + Safety + 摘要 + 记忆 + 最近消息 + 当前消息。
8. 调用 LLM（超时 30s）。
9. 校验响应（非空、长度 ≤ 2000 字、无异常控制字符）。
10. 落库：用户消息 + 助手消息（同一事务）。
11. 通过网关发送回复；记录发送状态。
12. 异步触发记忆候选抽取（不阻塞回复）。

**异常分支**：

| 分支 | 处理 |
|---|---|
| 事件类型不支持 | 记录 debug 日志，忽略，不回复 |
| 幂等命中 | 直接返回，不产生副作用 |
| LLM 超时/5xx | 重试 1 次（退避 1s）；仍失败 → 人格化兜底话术 + 标记 `degraded` |
| 响应校验失败 | 丢弃并重试 1 次；仍失败 → 兜底话术 |
| 落库失败 | 不发送回复；记录错误；返回 5xx 给网关（让其重投） |
| 发送失败 | 消息状态置 `FAILED`，进入重试队列（最多 3 次） |

**后置**：用户消息与回复均已持久化；发送状态可查。

---

### UC-02 记忆候选审核（P0）

**前置**：对话已产生；抽取任务已运行。

**主流程（后台审核）**：
1. 系统从对话抽取候选：`{type, content, importance, confidence, sourceMessageIds}`。
2. 候选状态 `PENDING`，进入待审列表。
3. 管理员在后台查看 → 通过 / 编辑后通过 / 拒绝。
4. 通过 → 写入 `memories`，状态 `ACTIVE`，建立与来源消息的关联。
5. 拒绝 → 状态 `REJECTED`，不参与检索。

**规则**：
- 置信度 < 阈值（默认 0.6）的候选不展示提醒，仅存待审。
- 类型为 `SENSITIVE`（证件号、密码、银行卡、精确住址）→ 默认拒绝，需二次确认才可保存。
- 同一语义重复候选 → 合并到已有记忆（更新 `updated_at` 与 `confidence`），不新增。

---

### UC-03 记忆检索与注入（P0）

**触发**：每次对话构建 Prompt 前。

**规则**：
1. 过滤：`status = ACTIVE` 且 `enabled = true` 且未过期。
2. 召回：关键词/向量相似度（v1 采用关键词 + 时间衰减；向量为 P2）。
3. 排序：`score = relevance × importance × timeDecay`。
4. 取 Top-5，总注入 token 上限 800。
5. 注入格式：`[记忆] 类型 | 内容 | 时间`，明确标注为"背景信息"而非"事实断言"。

**删除语义**：条目被删除（`DELETED`）后，检索**必须**不再返回，且需要清理其索引/缓存。

---

### UC-04 设置主动任务（P0）

**主流程**：
1. 管理员在后台创建任务：类型（DAILY/WEEKLY/ONCE）、时间、消息模板、是否启用。
2. 校验：时间格式、时区（Asia/Shanghai）、模板长度 ≤ 500。
3. 任务状态 `ACTIVE`；计算 `next_run_at`（UTC）。

**执行**：
1. 调度器到点触发 → 检查全局暂停、静默时段、当日已发数。
2. 若被静默/超限 → 记录 `SKIPPED`（原因），`ONCE` 类型顺延一次后作废。
3. 生成消息内容（模板 + 可选人格润色）。
4. 通过网关发送 → 记录 `SENT` / `FAILED`。
5. 失败 → 重试 ≤ 3 次，退避 1/5/15 分钟。
6. 计算下一次 `next_run_at`；`ONCE` 任务置 `COMPLETED`。

**幂等**：同一任务同一 `scheduled_at` 只允许一次发送（唯一约束）。

---

### UC-05 管理后台登录（P0）

1. 提交用户名 + 密码。
2. 服务端校验（BCrypt/Argon2 哈希）。
3. 成功 → 签发短期 JWT（或服务端 Session），写入审计。
4. 失败 → 统一错误文案，连续 5 次失败锁定 15 分钟。

---

### UC-06 修改人格（P0）

1. 加载当前人格配置。
2. 编辑字段（名称、背景、性格、风格、长度、表情度、主动性、边界）。
3. 校验：必填项、枚举范围、单字段长度上限。
4. 保存 → 生成新版本号（`persona_versions`），旧版本保留。
5. 可选：回滚到历史版本。
6. 下一次对话立即生效（无需重启）。

---

## 5. 功能规格

### 5.1 消息模型

```json
{
  "externalId": "string, 幂等键",
  "channel": "QQ",
  "conversationType": "PRIVATE",
  "senderId": "string",
  "senderName": "string",
  "text": "string, ≤ 4000",
  "attachments": [],
  "occurredAt": "ISO-8601 UTC"
}
```

规则：
- `text` 为空且无附件 → 丢弃。
- 超长文本截断到 4000 字符并记录告警。
- 所有时间转 UTC 存储。

### 5.2 对话流水线约束

| 约束 | 规格 |
|---|---|
| 顺序 | 同一 `conversation_id` 串行；不同会话可并行 |
| 并发控制 | 会话级锁（DB 行锁或进程内队列），超时 60s |
| 重复回复防护 | 以 `inbound_message_id` 为幂等键发送 |
| 上下文预算 | 最近消息 ≤ 20 条且 ≤ 3000 token；摘要 ≤ 500 token |
| 超时 | LLM 30s；整体请求 60s |
| 降级 | 见 §7 矩阵 |

### 5.3 人格字段规格

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| name | string | 是 | 1–32 字 |
| background | text | 是 | ≤ 2000 字 |
| traits | string[] | 是 | 3–8 项 |
| languageStyle | string | 是 | ≤ 500 字 |
| catchphrases | string[] | 否 | ≤ 10 项 |
| replyLength | enum | 是 | SHORT / MEDIUM / LONG，默认 SHORT |
| emojiLevel | enum | 是 | NONE / LOW / MEDIUM / HIGH，默认 LOW |
| proactiveness | enum | 是 | PASSIVE / NORMAL / ACTIVE，默认 NORMAL |
| boundaries | string[] | 是 | 至少 1 条（禁止行为） |
| version | int | 是 | 自增 |

### 5.4 记忆状态机

```
            ┌──────────┐
抽取 ──────▶│ PENDING  │
            └────┬─────┘
        通过 ┌───┴───┐ 拒绝
             ▼       ▼
        ┌────────┐ ┌──────────┐
        │ ACTIVE │ │ REJECTED │
        └───┬────┘ └──────────┘
   禁用     │     删除
            ▼       ▼
      ┌─────────┐ ┌─────────┐
      │ DISABLED│ │ DELETED │
      └─────────┘ └─────────┘
```

- `DISABLED`：保留但检索过滤。
- `DELETED`：逻辑删除 + 检索强制过滤 + 索引清理；不可再被召回。
- 状态流转必须写审计。

### 5.5 情绪状态机

```
Neutral ⇄ Cheerful
Neutral ⇄ Concerned
Neutral ⇄ Calm
Neutral ⇄ Curious
Neutral ⇄ Supportive
```

- 每轮对话根据语境更新；连续 6 小时无交互 → 衰减回 `Neutral`。
- 情绪只影响**措辞与语气**，不得改变事实陈述。
- 用户关闭情绪后，Prompt 不注入情绪段。

### 5.6 主动任务状态机

```
ACTIVE ──暂停──▶ PAUSED ──恢复──▶ ACTIVE
  │                                  │
  ├──删除──▶ DELETED                 │
  └──ONCE 发送完成──▶ COMPLETED ◀────┘
```

### 5.7 后台功能规格

- 全部列表接口支持分页（默认 20，最大 100）与排序。
- 敏感字段（API Key）只返回掩码（`sk-****abcd`）。
- 所有写操作记录审计：`actor, action, target_type, target_id, before?, after?, result, ip?`。

---

## 6. 接口需求

| 项 | 要求 |
|---|---|
| 前缀 | `/gf/api/v1/` |
| 格式 | JSON，UTF-8 |
| 响应结构 | `{code, message, data, traceId}` |
| 错误码 | 统一业务码（见 `API.md`） |
| 认证 | 管理端 Bearer Token；网关侧使用共享密钥 |
| 文档 | OpenAPI 3.1 |
| 限流 | 管理端 60 req/min；网关回调 300 req/min |
| 版本 | URL 版本号，破坏性变更升 v2 |

---

## 7. 错误处理与降级矩阵

| 场景 | 用户可见行为 | 系统行为 |
|---|---|---|
| LLM 超时 | 收到人格化兜底（"等我一下，刚有点卡…"） | 记 `llm_timeout`，重试 1 次 |
| LLM 5xx | 同上 | 记 `llm_error`，告警计数 |
| LLM Key 无效 | 同上 | 后台红点提示，暂停主动任务 |
| DB 不可用 | 无回复 | 不 ACK 网关事件，等待重投 |
| 网关断线 | 无回复（用户感知为离线） | 指数退避重连，后台状态变红 |
| 发送失败 | 无感知 | 重试 3 次，失败入死信，后台可见 |
| 记忆检索失败 | 正常回复（无记忆） | 记 warn，不阻断主流程 |

**原则**：记忆/情绪/统计等非核心链路的失败**不得**阻断回复发送。

---

## 8. 并发与幂等规则

| 对象 | 幂等键 | 冲突处理 |
|---|---|---|
| 入站消息 | `channel + external_id` | 唯一索引，重复直接跳过 |
| 出站消息 | `inbound_message_id` | 一行一回复，重复发送前查状态 |
| 主动任务执行 | `task_id + scheduled_at` | 唯一索引，重复触发跳过 |
| 记忆候选 | `source_message_id + hash(content)` | 重复则合并 |

---

## 9. 非功能规格（可测试化）

| ID | 指标 | 测试方法 |
|---|---|---|
| NFR-1 | 回复 P95 ≤ 8s（Mock LLM 延迟 800ms） | 压测脚本 100 次串行 |
| NFR-2 | 常驻内存 app ≤ 768 MB | `docker stats` 观察 24h |
| NFR-3 | 7 天无崩溃 | 长跑 + 日志检查 |
| NFR-4 | 备份可恢复 | 恢复演练脚本 |
| NFR-5 | 日志无明文 Key | 日志扫描正则 |
| NFR-6 | 新增 Provider 不改业务代码 | 代码评审 + 新增一个 Mock Provider 验证 |
| NFR-9 | 幂等 | 重复投递 10 次，回复仅 1 条 |

---

## 10. 验收追溯矩阵

| ACCEPTANCE 阶段项 | 覆盖的 FR/UC |
|---|---|
| Phase 2：Maven 构建、Boot 启动、MySQL 连接、迁移、Compose、配置、日志、异常、测试 | FR-H1–H4/H8、NFR-4/8 |
| Phase 3：LLM Gateway、模型配置、Key 安全、Persona、Prompt、Conversation、多轮、持久化、异常、测试 | FR-B1–B6、FR-C1–C6、FR-E1–E5、UC-01/06 |
| Phase 4：短期/长期/事件记忆、候选提取、审核、检索、修改、删除、关闭、隔离 | FR-D1–D11、UC-02/03 |
| Phase 5：Gateway Interface、Mock、标准化、去重、发送状态、合规评估、真实接入或明确阻断 | FR-A1–A3、UC-01 |
| Phase 6：定时、静默、上限、暂停、删除、重复防护、异常恢复 | FR-F1–F9、UC-04 |
| Phase 7：登录、权限、概览、人格、对话、记忆、模型、任务、审计、API 集成 | FR-G1–G10、UC-05 |
| Phase 8：集成测试、安全、性能、镜像、部署文档、备份、恢复、日志监控、QQ 状态、已知问题、Git 干净、授权 | FR-H5–H7、NFR 全量 |

---

## 11. 约束与假设

1. **JDK 25 为硬约束**；任何依赖不兼容则替换依赖。
2. **MySQL 8 运行在 Docker 中**，与 app 同 Compose 项目。
3. **端口 60001** 为 app 监听端口，绑定 `127.0.0.1`，由 nginx `/gf/` 反代。
4. **context-path = `/gf`**，所有 API 均在 `/gf/api/v1/` 下。
5. QQ 接入为**非官方**，需在文档与后台明确风险提示。
6. 服务器与邮件系统共享，应用必须设置内存上限。
