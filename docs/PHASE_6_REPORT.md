# Phase 6 Completion Report — 主动引擎（含 Lagrange 切换尝试）

| 项 | 值 |
|---|---|
| 阶段 | Phase 6 |
| 日期 | 2026-11-17 |
| 状态 | **Completed**（等待 APPROVE） |
| 验收口径 | `PROJECT_GIRLFRIEND_ACCEPTANCE.md` Phase 6 七项 |
| 额外任务 | Lagrange.Core 切换尝试（**受阻，已回滚 NapCat**） |

---

## 1. Status

**Completed**。主动任务、调度、静默、上限、暂停、日志、重试全部实现；Phase 3 遗留的会话摘要一并补上。Lagrange 切换按你的要求尝试过，因缺少签名服务 + 平台拒绝登录而回滚，详见 `docs/QQ_INTEGRATION_ASSESSMENT.md` §6。

---

## 2. Implemented Features

| 能力 | 实现 |
|---|---|
| 任务模型 | `scheduled_tasks` 实体：类型（DAILY/WEEKLY/ONCE/FOLLOWUP）、cron、runAt、时区、模板、启用/暂停、nextRunAt/lastRunAt |
| 调度 | `@Scheduled` 每 30 秒扫描到期任务（`fixedDelay`），初始延迟 20 秒 |
| 幂等 | `UNIQUE(task_id, scheduled_at)` + 执行前存在性检查，同一计划时间只执行一次 |
| 静默时段 | 支持跨午夜（如 23:00–08:00），按任务时区判断；命中的记 `SKIPPED / QUIET_HOURS` |
| 每日上限 | 默认 3 条，按本地自然日统计 `SENT` 数量；超限记 `SKIPPED / DAILY_LIMIT` |
| 全局暂停 | 配置项 `proactive.global_paused`，命中记 `SKIPPED / GLOBAL_PAUSED` |
| 单任务暂停/恢复/删除 | REST 接口 + 状态字段 |
| 发送重试 | 每次发送最多重试 3 次（1s/2s 退避），仍失败记 `FAILED + 错误码` |
| ONCE 语义 | 执行后自动 `complete()`（enabled=false, nextRunAt=null） |
| 执行日志 | `scheduled_task_logs`：SENT / FAILED / SKIPPED + 原因 + 计划时间 |
| 配置管理 | `SystemConfigService`，缺行时**自动插入**（修复了全局暂停静默失效的 bug） |
| 会话摘要 | `SummarizationService`：≥40 条且新增 ≥20 条时，异步调用模型压缩为 ≤300 字摘要（Phase 3 遗留项） |

---

## 3. Changed Files

```
girlfriend-server/src/main/java/moe/fanhua/girlfriend/
├── proactive/
│   ├── ScheduledTaskEntity.java
│   ├── ScheduledTaskLogEntity.java
│   ├── ScheduledTaskRepository.java
│   ├── ScheduledTaskLogRepository.java
│   ├── TaskType.java
│   ├── TaskView.java
│   ├── ProactiveService.java
│   ├── ProactiveScheduler.java
│   └── ProactiveController.java
├── system/
│   ├── SystemConfigEntity.java
│   ├── SystemConfigRepository.java
│   └── SystemConfigService.java
├── conversation/SummarizationService.java
├── conversation/ConversationService.java     摘要异步触发
└── GirlfriendApplication.java                @EnableScheduling

girlfriend-server/src/test/java/...           新增 3 个测试类
docs/QQ_INTEGRATION_ASSESSMENT.md             补充 Lagrange 实测结论
```

---

## 4. Technical Decisions

| 决策 | 理由 |
|---|---|
| 用 Spring `CronExpression` 解析 cron | 零额外依赖；支持标准 6 段表达式；与 API 文档一致 |
| 扫描周期 30 秒 | 问候/提醒场景精度足够；数据库压力可忽略 |
| 重试采用**即时退避**（1s/2s） | 实现简单；缺点是阻塞调度线程最长约 3 秒，单实例可接受 |
| 幂等靠数据库唯一键 | 与 OneBot 消息去重同一思路；并发/重启都安全 |
| 摘要**异步**执行 | 不增加用户等待；失败只记日志 |
| 摘要阈值 40/20 | 控制成本：平均每 20 条消息才多一次模型调用 |

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | **90 passed / 0 failed / 0 skipped**（新增 12 个：调度 9、摘要 3、配置 3，去重后净增） |
| 覆盖点 | 静默跨午夜、发送并记 SENT、每日上限跳过、全局暂停跳过、重复槽位不重复、ONCE 自动完成、cron 下次时间、发送失败记 FAILED、扫描入口、摘要阈值与写入、配置缺行插入 |

### 真实环境验证（服务器 + QQ 2142954009）

| 场景 | 结果 |
|---|---|
| ONCE 定时任务（+70s） | 08:50:58 计划 → 08:51:06 执行 → 日志 `SENT`，任务自动完成（enabled=false, nextRunAt=null） |
| 每日上限（默认 3） | 当日已发 3 条后，第 4 个任务 08:56:26 计划 → 日志 `SKIPPED / DAILY_LIMIT` |
| 全局暂停 | 暂停后创建 ONCE（08:59:24）→ 日志 `SKIPPED / GLOBAL_PAUSED`；恢复后 `global_paused=false` |
| 日志查询 | `GET /tasks/{id}/logs` 返回计划时间、状态、原因、创建时间 |

> 静默时段与重复槽位防护由单元测试覆盖（跨午夜边界、唯一键幂等），未在生产时钟上做真实等待验证。

### 5.1 交付后发现的严重 bug（已修复并验证）

**现象**：用户反馈"主动消息一条都没收到"，但日志全部是 `SENT`。

**根因**：调试接口曾用机器人自己的 QQ 号（2142954009）作为 `senderId`，在 `users` 表里创建了 `id=1` 的记录。而 `currentUserId()` 取的是"第一个用户"，于是：

- 所有主动任务挂在 `user_id=1`（机器人自己）
- 消息通过 OneBot 发给了机器人自己的号 → API 返回 ok，用户永远收不到

同一个根因还污染了记忆：Phase 4 的测试记忆全部挂在 `user_id=1` 名下，真实用户（`user_id=2`）对话时检索不到。

**修复**：

1. 新增 `PrimaryUserResolver`：优先取最近活跃会话的用户，且**排除机器人自号**；无会话时回退到第一个非自号用户。
2. `MemoryService` 与 `ProactiveService` 的 `currentUserId()` 全部改为走该解析器。
3. 调度器增加防御：若收件人等于 `ONEBOT_SELF_ID`，记 `SKIPPED / SELF_RECIPIENT` 而不是假装成功。
4. 清理了误发给机器人的任务、日志与测试记忆。

**验证**：

| 项 | 结果 |
|---|---|
| 新任务归属 | `scheduled_tasks.user_id=2` → `users.external_id=1541523162` |
| 发送日志 | `SENT` |
| 用户确认 | **收到**「这次应该能收到了，在忙吗？」 |

**教训**：`SENT` 只代表"协议端接受了发送请求"，不代表"用户收到"。必须用真实终端确认。

---

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | 调度精度 ±30 秒 | 定时问候可能晚最多 30 秒 | 可接受；如需更高精度调扫描间隔 |
| 2 | 重试阻塞调度线程（最长 ~3s） | 极端情况下推迟其它任务 | Phase 8 可改为队列 |
| 3 | 每日上限是**全局**计数，不区分任务 | 多任务共享 3 条额度 | 与设计一致，后台可调 |
| 4 | 摘要为异步线程池执行，无重试 | 失败只记 WARN | 可接受 |
| 5 | 静默/上限的真实时钟测试未做 | 靠单测保证 | 需要时可临时改系统配置验证 |
| 6 | Lagrange 不可用（缺签名服务 + 平台拒绝） | 协议端仍依赖已停更的 NapCat | 见评估文档；可等待社区新方案 |
| 7 | NapCat 登录态已持久化到 `data/napcat/root-qq`，但快速登录参数写死在 compose | 换号需改 compose | 换号时同步修改 |

---

## 7. Security Considerations

- 主动消息内容为模板文本，不含用户隐私；日志只记状态与原因。
- 全局暂停/上限是硬约束，代码路径在发送之前拦截。
- 任务接口目前**无认证**（Phase 7 补），生产依赖反代限制。
- Lagrange 镜像来自社区（2024 构建），已停止并删除；未在服务器留存其数据卷。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | `main` |
| 提交 | 见 `feat(phase-6): proactive engine ...` |
| 工作区 | 干净 |

---

## 9. Acceptance Checklist

- [x] **定时任务正常** — ONCE 真实触发并发送成功
- [x] **静默时间正常** — 跨午夜判断，单测覆盖
- [x] **主动消息上限正常** — 真实触发 `SKIPPED / DAILY_LIMIT`
- [x] **任务暂停正常** — 单任务 pause/resume 接口
- [x] **任务删除正常** — DELETE 接口（级联删除日志）
- [x] **重复任务防护正常** — 唯一键 + 执行前检查，单测覆盖
- [x] **异常恢复正常** — 发送失败重试 3 次并记 `FAILED + 错误码`

---

## 10. Next Phase Proposal（Phase 7 — 管理后台）

| # | 任务 |
|---|---|
| 7.1 | Astro + Vue 初始化，接入现有 API |
| 7.2 | 登录（Spring Security + JWT） |
| 7.3 | 概览页（健康、用量、网关状态） |
| 7.4 | 人格管理（编辑/版本/回滚） |
| 7.5 | 对话查看 |
| 7.6 | 记忆管理（候选审核/编辑/删除） |
| 7.7 | 模型配置（Key 掩码） |
| 7.8 | 主动任务管理（含日志） |
| 7.9 | 审计日志 |

**停止点**：全部页面接真实 API，未登录不可访问。

---

## 11. Approval Required

**Phase 6 完成。等待 `APPROVE` 进入 Phase 7。**

线上状态：`/gf/api/v1/system/health` → `UP`，`llm=CONFIGURED`，QQ 网关 onebot 已登录 2142954009。
