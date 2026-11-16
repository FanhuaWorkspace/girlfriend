# Phase 3 Completion Report — AI 核心

| 项 | 值 |
|---|---|
| 阶段 | Phase 3 |
| 日期 | 2026-11-16 |
| 状态 | **Completed**（等待 APPROVE） |
| 验收口径 | `PROJECT_GIRLFRIEND_ACCEPTANCE.md` Phase 3 十项 |

---

## 1. Status

**Completed**。LLM 网关、人格引擎、Prompt 组装、对话引擎、消息持久化、情绪六态全部实现并在服务器上用真实 DeepSeek 验证通过；29 个单元测试全绿。

---

## 2. Implemented Features

| 能力 | 实现 |
|---|---|
| LLM 网关 | `LlmGateway` 接口 + `OpenAiCompatibleClient`（RestClient，连接 10s / 读 30s 超时，可配重试） |
| 供应商管理 | `llm_providers` CRUD；启动时从环境变量播种默认 Provider |
| 密钥安全 | AES-256-GCM 加密入库；对外只返回 `sk-****`；主密钥来自 `APP_ENCRYPTION_KEY` |
| 用量统计 | 每次调用写 `llm_usage_logs`（prompt/completion/total/latency/status/error_code） |
| 人格引擎 | `PersonaService`：加载 / 校验 / 更新即升版本 / 回滚 / 版本列表 |
| 人格校验 | 字段级规则（名称长度、traits 3–8、boundaries 非空、枚举必填） |
| Prompt 组装 | `PromptBuilder`：基础规则 → 人格 → 表达约束 → 边界 → 记忆 → 摘要 → 情绪 → 最近消息 → 当前消息 |
| 对话引擎 | `ConversationService`：会话级串行锁、消息幂等、上下文窗口（20 条 / 6000 字）、失败降级 |
| 消息持久化 | `users` / `conversations` / `messages` / `conversation_summaries` 实体与仓储 |
| 情绪引擎 | 六态关键词推断 + 状态落库 + 可全局关闭（`EMOTION_ENABLED`） |
| 链路追踪 | 每个请求 traceId 贯穿日志与响应 |
| REST 接口 | 人格、Provider、调试对话（验证期临时开放，现已关闭） |

---

## 3. Changed Files

```
girlfriend-server/src/main/java/moe/fanhua/girlfriend/
├── crypto/AesGcmCipher.java
├── common/json/JsonCodec.java
├── config/CryptoConfig.java
├── llm/{LlmGateway,LlmRequest,LlmResponse,LlmMessage,LlmException,OpenAiCompatibleClient,
│        LlmProviderEntity,LlmProviderRepository,LlmProviderService,LlmProviderView,
│        LlmUsageLogEntity,LlmUsageLogRepository,PromptBuilder,PromptInput,LlmProviderController}.java
├── persona/{PersonaEntity,PersonaVersionEntity,PersonaRepository,PersonaVersionRepository,
│            PersonaConfig,PersonaService,PersonaView,PersonaController}.java
├── conversation/{ConversationEntity,MessageEntity,ConversationSummaryEntity,UserEntity,
│                 *Repository,InboundMessage,ReplyResult,ConversationService,DebugChatController}.java
├── emotion/{Emotion,EmotionStateEntity,EmotionRepository,EmotionService}.java
└── system/SystemController.java                        （健康检查现在反映 LLM 配置状态）

girlfriend-server/src/main/resources/application.yml     （LLM/加密/对话/情绪配置项）
girlfriend-server/src/test/java/...                      （29 个测试）
deployment/{docker-compose.yml,.env.example}             （新增 LLM 与加密环境变量）
```

---

## 4. Technical Decisions

| 决策 | 理由 |
|---|---|
| 用 **Jackson 3**（`tools.jackson`）做 JSON | Boot 4 默认线；仓库里 Jackson 2/3 并存，直接用 3 避免版本歧义 |
| Provider 启动播种 | 首次部署无需手工建 Provider，环境变量即配置；后台仍可 CRUD 覆盖 |
| 对话用 **TransactionTemplate 分两段** | 外部 LLM 调用不放在事务里，避免长事务占用连接 |
| 会话串行用 **进程内 ReentrantLock** | 单实例部署；Phase 6 若需多实例再加 DB 行锁 |
| 情绪用**关键词规则**而非再调模型 | 省一次调用与费用、结果可预测、可单测 |
| 上下文裁剪按**字符数**（6000）| v1 不做精确 tokenizer；中文近似 1 字≈1 token，保守取值 |
| 幂等键 `(channel, external_id)` | 与数据库唯一索引一致，重复投递直接返回 `duplicate=true` |
| reasoning 字段单独统计 | DeepSeek 返回独立 `reasoning_content`，不写入对话历史，只计 token |

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | **29 passed / 0 failed / 0 skipped** |
| 覆盖 | AES 加解密（5）、人格校验（5）、Prompt 分层（5）、情绪推断（7）、对话引擎（4）、错误码（3） |
| 构建 | `mvn package` BUILD SUCCESS |

**真实调用验证（服务器上，DeepSeek `deepseek-flash`）：**

1. 第一轮：
   - 输入：「在吗，我今天有点累，项目又出问题了」
   - 回复：「在的。听起来今天挺不容易的……先歇会儿也行，想说说项目出啥问题了吗？」
   - 延迟 3676 ms，用量 443 tokens
2. 第二轮（同一会话，验证上下文）：
   - 输入：「你觉得我该先修哪个」
   - 回复：「嗯……我还不知道具体是啥情况呢。是几个问题堆一起了，还是一个大问题卡住了？」
   - 延迟 1652 ms，用量 399 tokens
3. 重复投递同一条 `messageId` → `duplicate=true`，未产生新回复、未调用模型
4. 数据库：4 条消息（2 USER + 2 ASSISTANT）、1 会话、1 用户、情绪 `NEUTRAL 0.60`
5. 人格更新 → 版本 1 → 2，版本列表 `[2,1]`；非法配置（traits 只有 1 项）被拒：`VALIDATION_FAILED: traits 需要 3-8 项`
6. Provider 接口返回 `apiKeyMasked: "sk-****"`，明文 Key 不出现在任何响应中
7. 健康检查：`{"status":"UP","components":{"database":"UP","llm":"CONFIGURED","gateway":"DISCONNECTED"}}`

**资源占用：** app 223 MB / 768 MB，mysql 487 MB / 800 MB。

---

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | 调试接口 `/debug/chat` 验证后已关闭（`APP_DEBUG_ENABLED=false`） | 无公开聊天入口 | Phase 5 由 OneBot 网关替代 |
| 2 | 助手消息 `send_status=PENDING` | 尚未真正"发送" | Phase 5 网关发送成功后置 `SENT` |
| 3 | Prompt 中记忆段恒为空 | 无长期记忆 | Phase 4 接入 `MemoryRetriever` |
| 4 | 无数据库集成测试（单测用 Mock） | 回归风险 | Phase 4 用真实库跑关键路径 |
| 5 | 本机到服务器 **IPv4 SSH 握手超时**，已改用 IPv6 别名 `girlfriend` | 脚本需用别名 | 已写入 `~/.ssh/config`，`scripts/deploy.ps1` 待同步 |
| 6 | Mockito 自附加告警 | 测试噪音 | 后续升级 mockito agent 配置 |
| 7 | 上下文按字符裁剪，非精确 token | 预算略粗 | v1 可接受 |

---

## 7. Security Considerations

- API Key 用 AES-256-GCM 加密存储，主密钥仅存在于服务器 `.env`（600 权限），未入 Git。
- Provider 接口永远返回掩码，不能取回明文。
- 调试对话接口默认关闭，生产 `.env` 已置 `APP_DEBUG_ENABLED=false`。
- 日志不含消息正文与 Key；错误响应不返回堆栈。
- 用户消息与回复中的换行/控制字符未做日志注入处理（当前不写正文到日志）。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | `main` |
| 提交 | `b96ad5c feat(phase-3): llm gateway, persona engine, prompt builder and conversation engine` |
| 工作区 | 干净 |

---

## 9. Acceptance Checklist

- [x] **LLM Gateway 正常** — 真实调用返回内容，超时/重试/用量均已实现
- [x] **模型配置可管理** — Provider CRUD + 启动播种
- [x] **API Key 安全存储** — AES-256-GCM，接口只回掩码
- [x] **Persona Engine 正常** — 加载/更新/版本/回滚/校验
- [x] **Prompt Builder 正常** — 分层组装，单测断言顺序与内容
- [x] **Conversation Engine 正常** — 串行、幂等、上下文窗口、降级
- [x] **多轮对话正常** — 第二轮能接住上文
- [x] **对话持久化正常** — 4 条消息正确落库
- [x] **异常处理正常** — 模型失败返回兜底话术并标记 `degraded`（单测覆盖）
- [x] **自动化测试通过** — 29/29

---

## 10. Next Phase Proposal（Phase 4 — 记忆系统）

| # | 任务 |
|---|---|
| 4.1 | `MemoryRetriever`：关键词 + 时间衰减 + 重要性排序 |
| 4.2 | 候选记忆抽取（异步，不阻塞回复） |
| 4.3 | 审核流：通过 / 编辑 / 拒绝 |
| 4.4 | 长期/事件/关系记忆 CRUD + 导出 |
| 4.5 | 删除/禁用真实影响检索（含索引清理） |
| 4.6 | 敏感信息拒存 |
| 4.7 | 把记忆注入 Prompt（Phase 3 已预留接口点） |

**验收停止点**：记忆「保存 → 检索 → 修改 → 删除 → 隔离」五步实测通过。

---

## 11. Approval Required

**Phase 3 完成。等待 `APPROVE` 进入 Phase 4。**

线上状态：`https://services.fanhua.moe/gf/api/v1/system/health` → `UP`，`llm=CONFIGURED`。
