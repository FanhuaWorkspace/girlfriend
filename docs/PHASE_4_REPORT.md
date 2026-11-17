# Phase 4 Completion Report — 记忆系统

| 项 | 值 |
|---|---|
| 阶段 | Phase 4 |
| 日期 | 2026-11-17 |
| 状态 | **Completed**（等待 APPROVE） |
| 验收口径 | `PROJECT_GIRLFRIEND_ACCEPTANCE.md` Phase 4 十项 |

---

## 1. Status

**Completed**。记忆的抽取、审核、检索、注入、修改、禁用、删除全部实现，并在服务器上用真实对话完成「保存 → 检索 → 修改 → 删除 → 隔离」五步验证；56 个单元测试全绿。

---

## 2. Implemented Features

| 能力 | 实现 |
|---|---|
| 记忆实体 | `MemoryEntity` 映射 `memories` 表：类型/重要性/置信度/状态/启用/敏感/过期时间/版本/软删除 |
| 状态机 | `PENDING → ACTIVE / REJECTED`；`ACTIVE → DISABLED / DELETED`（`enabled` 与 `status` 双字段一致维护） |
| 候选抽取 | `MemoryExtractor`：偏好 / 事实 / 事件 / 关系 / 显式「记住」五类规则；**疑问句不抽取**；敏感内容自动标记 |
| 审核流 | 候选列表、通过（可带编辑后的内容与权重）、拒绝 |
| 敏感保护 | 敏感候选必须 `confirmSensitive=true` 才能批准；**即使批准也永不注入 Prompt** |
| 检索器 | 中文 2-gram 重合度 ×0.60 + 重要性 ×0.25 + 时间衰减（e^(-天/30)）×0.15，取 Top-5 |
| 防御性过滤 | 检索时再次校验 `status=ACTIVE`、`enabled=true`、未过期、非敏感——即使上层查询放宽也不会漏出 |
| 生命周期 | 查看 / 编辑 / 禁用 / 启用 / 删除（软删 + 检索强过滤）/ 导出 |
| Prompt 注入 | `ConversationService` 在组装 Prompt 前调用检索器，结果进入「背景信息」段 |
| 对话后抽取 | 回复落库后异步式（规则、毫秒级）抽取候选；失败不影响回复 |
| 调试接口 | `/memories/search` 直接展示某个 query 会注入哪些记忆 |

---

## 3. Changed Files

```
girlfriend-server/src/main/java/moe/fanhua/girlfriend/memory/
├── MemoryEntity.java          新增
├── MemoryRepository.java      新增
├── MemoryType.java            新增
├── MemoryStatus.java          新增
├── MemoryCandidate.java       新增
├── MemoryExtractor.java       新增
├── MemoryRetriever.java       新增
├── MemoryService.java         新增
├── MemoryView.java            新增
└── MemoryController.java      新增

girlfriend-server/src/main/java/moe/fanhua/girlfriend/conversation/
├── ConversationService.java   记忆注入 + 抽取调用 + 会话归档
├── ConversationEntity.java    archive()
└── DebugChatController.java   reset 参数（验证记忆隔离用）

girlfriend-server/src/main/java/moe/fanhua/girlfriend/llm/
└── PromptBuilder.java         增加「有背景信息就当作记得」的规则

girlfriend-server/src/test/java/.../memory/   新增 27 个测试
```

---

## 4. Technical Decisions

| 决策 | 理由 |
|---|---|
| 候选抽取用**规则**而非再调一次模型 | 每条消息省一次 API 调用；确定性可单测；代价是召回有限，模型抽取列为 P2 |
| **疑问句不抽取** | 「我用什么语言好？」不是陈述，抽了会污染记忆（首版实测踩到） |
| 敏感记忆**永不注入** | 证件号/地址进 Prompt 无收益、有风险；仍可在后台查看与管理 |
| 检索在**应用层打分**而非 SQL | 单用户数据量小（<200 条候选池）；换向量检索时只改 `MemoryRetriever` |
| 删除用**软删 + 双过滤** | 保留审计线索；检索层不信任上层查询，自己再校验一次状态 |
| 调试接口加 `reset` 归档会话 | 否则「删除后不再召回」会被同会话短期上下文掩盖，无法做出干净对照 |

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | **56 passed / 0 failed / 0 skipped**（新增 27 个记忆相关用例） |
| 抽取 | 偏好/事实/事件/显式记住/口语化说法/疑问句排除/敏感标记 |
| 检索 | 命中、删除后不召回、禁用后不召回、敏感不注入、过期不召回、空用户、相关性分数 |
| 服务 | 通过/编辑后通过/敏感需确认/重复批准冲突/拒绝/删除/删除后不可改/禁用再启用 |

### 真实链路验证（服务器 + DeepSeek）

**五步验证：**

| 步骤 | 操作 | 结果 |
|---|---|---|
| 1 保存 | 发送「我比较喜欢用 Java 和 Spring Boot，记住我下周三要交报告」 | 生成候选 `FACT`，importance 0.9 |
| 2 审核 | `POST /candidates/{id}/approve` | `status=ACTIVE` |
| 3 检索 | `GET /memories/search?q=我用什么语言写后端` | 返回该记忆 |
| 4 修改 | `PUT /memories/{id}` 改为「用户偏好 Java 25 与 Spring Boot 4」 | 检索返回新内容 |
| 5 删除 | `DELETE /memories/{id}` 后再检索 | **返回空数组**（隔离生效） |

**干净对照（每次都归档会话，排除短期上下文干扰）：**

| 场景 | 提问 | 回复 |
|---|---|---|
| 无记忆 | 我平时用什么语言写后端来着？ | 嗯……我这边没记到你平时用什么语言写后端诶。 |
| 记忆存在 | 同上 | 嗯……你跟我说过是 Rust 吧。 |
| 删除记忆后 | 同上 | 嗯……我这边没印象你之前说过诶。 |

**禁用/启用：**

```
approved: ACTIVE
search(启用) → ["我平时都用 Swift 写 iOS"]
disable       → status DISABLED, enabled False
search        → []
enable        → status ACTIVE
search        → ["我平时都用 Swift 写 iOS"]
```

**敏感信息：**

```
候选: [{'type': 'FACT', 'sensitive': True, 'content': '记住我的手机号是 13800138000'}]
approve 无确认 → BUSINESS_RULE_VIOLATION: 敏感记忆需要二次确认（confirmSensitive=true）
confirmSensitive=true 批准 → search("我的手机号") → []   （批准也不注入）
```

---

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | **会话摘要尚未实现**（`conversation_summaries` 表已建、读取逻辑已有，但没有写入方） | 超长会话仍靠 20 条窗口裁剪，不会压缩 | Phase 6 补（需要一次额外模型调用，单独评估成本） |
| 2 | 抽取是规则实现，召回有限 | 复杂表达可能漏记 | P2：接模型抽取（可配置开关） |
| 3 | 检索池上限 200 条后线性扫描 | 记忆量大时变慢 | P2：向量检索或 SQL 预过滤 |
| 4 | `memory_relations` 表未使用 | 记忆间关系未建模 | P2 |
| 5 | 调试接口 `reset` 是测试用能力 | 生产已关闭 | 保持关闭，Phase 5 由真实网关替代 |
| 6 | 记忆接口无认证 | 任何人可读写记忆 | Phase 7 加 Spring Security |

---

## 7. Security Considerations

- 敏感记忆（身份证/银行卡/手机号/密码）自动标记，必须二次确认，且**永不进入模型上下文**。
- 删除为软删 + 检索强过滤，API 层无法绕过。
- 记忆接口当前**无认证**（Phase 7 补），生产环境依赖反代与后续鉴权。
- 抽取与检索不打日志正文，只记录条数。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | `main` |
| 提交 | 见本次提交 `feat(phase-4): memory system ...` |
| 工作区 | 干净 |

---

## 9. Acceptance Checklist

- [x] **短期记忆正常** — 最近 20 条 / 6000 字窗口注入
- [x] **长期记忆正常** — `PREFERENCE/FACT` 类型落库并可召回
- [x] **事件记忆正常** — `EVENT` 类型抽取 + 过期时间支持
- [x] **候选记忆提取正常** — 对话后自动生成候选，不阻塞回复
- [x] **用户审核流程正常** — 通过 / 编辑后通过 / 拒绝
- [x] **记忆检索正常** — 关键词 + 时间衰减 + 重要性排序
- [x] **记忆修改正常** — 改内容/权重/类型，立即影响检索结果
- [x] **记忆删除正常** — 软删后检索与接口均不再返回
- [x] **记忆关闭功能正常** — 禁用后不召回，重新启用恢复
- [x] **数据隔离测试通过** — 归档会话后对照实验证明：仅长期记忆影响召回，删除后不再影响

---

## 10. Next Phase Proposal（Phase 5 — QQ 网关）

| # | 任务 |
|---|---|
| 5.1 | `MessagingGateway` SPI + 归一化模型 |
| 5.2 | `MockGateway` + 完整收发模拟测试 |
| 5.3 | OneBot 11 适配（NapCat）：HTTP 上报 + 发送 |
| 5.4 | 事件校验、去重、发送状态回写（`SENT/FAILED`） |
| 5.5 | 合规评估留档 |
| 5.6 | 用 QQ `2142954009` 做真实扫码接入验证（需要你配合扫码） |

**停止点**：Mock 全绿 + 真实接入状态如实记录。

---

## 11. Approval Required

**Phase 4 完成。等待 `APPROVE` 进入 Phase 5。**

线上状态：`https://services.fanhua.moe/gf/api/v1/system/health` → `UP`，`llm=CONFIGURED`，调试接口已关闭。
