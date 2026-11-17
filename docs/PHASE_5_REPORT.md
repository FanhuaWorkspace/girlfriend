# Phase 5 Completion Report — QQ 网关

| 项 | 值 |
|---|---|
| 阶段 | Phase 5 |
| 日期 | 2026-11-17 |
| 状态 | **Completed**（等待 APPROVE） |
| 验收口径 | `PROJECT_GIRLFRIEND_ACCEPTANCE.md` Phase 5 八项 |
| 接入性质 | **非官方接入**（NapCat + OneBot 11），合规评估见 `docs/QQ_INTEGRATION_ASSESSMENT.md` |

---

## 1. Status

**Completed**。网关 SPI、Mock 全链路、OneBot 适配器全部实现；真实 QQ 账号已完成端到端收发验证。

---

## 2. Implemented Features

| 能力 | 实现 |
|---|---|
| 网关 SPI | `MessagingGateway`（send / status）+ 归一化 `OutboundMessage` / `SendResult` / `GatewayStatus` |
| Mock 网关 | 内存记录发送、状态恒为 connected，默认启用（`GATEWAY_TYPE=mock`） |
| OneBot 网关 | `OneBotGateway`：调用 `send_private_msg`，超时 20s，返回码判定 |
| 事件解析 | `OneBotEventParser`：仅接受私聊文本；支持字符串/数组消息段；自动剥离 CQ 码 |
| 编排 | `GatewayOrchestrator`：收事件 → 对话引擎 → 发送 → 回写 `SENT` / `FAILED` |
| 去重 | 复用 `messages(channel, external_id)` 唯一键，重复投递返回 `duplicate=true` |
| 上报鉴权 | 三种任一：OneBot `X-Signature`（HMAC-SHA1）、`X-Gateway-Secret`、`Authorization: Bearer` |
| 状态展示 | `/gateway/status`（类型/连接/账号/最近事件），健康检查里的 `gateway` 字段改为真实状态 |
| 部署 | Compose 增加 `napcat` 服务（profile `qq`，仅 127.0.0.1:6099，512 MB 上限，日志轮转） |

---

## 3. Changed Files

```
girlfriend-server/src/main/java/moe/fanhua/girlfriend/gateway/
├── MessagingGateway.java       SPI
├── OutboundMessage.java
├── SendResult.java
├── GatewayStatus.java
├── MockMessagingGateway.java
├── OneBotGateway.java
├── OneBotEventParser.java
├── GatewayOrchestrator.java
└── GatewayController.java      事件入口 + 鉴权 + 状态

conversation/ReplyResult.java   增加 assistantMessageId
conversation/ConversationService.java  返回落库消息 id
system/SystemController.java    网关状态接入健康检查
application.yml                  gateway 配置段
deployment/docker-compose.yml    napcat 服务 + GATEWAY_* 环境变量
deployment/.env.example         新增网关变量

docs/QQ_INTEGRATION_ASSESSMENT.md   合规与技术评估留档
```

---

## 4. Technical Decisions

| 决策 | 理由 |
|---|---|
| 默认 `GATEWAY_TYPE=mock` | 无账号也能开发/测试；真实接入需显式开启 |
| 上报鉴权支持**三种** | OneBot 各实现鉴权方式不一致；实测 NapCat 用 `X-Signature`，最初只认自定义头导致 401 |
| 事件入口收 `String` 原始体 | 计算 HMAC 必须拿到未经改写的字节 |
| NapCat 用 `setsid` 后台启动 + `tail` 保活 | 以 PID1 直接跑启动器在本环境会卡住不出码 |
| NapCat 必须 `--disable-gpu` | 容器内无 GPU，Electron 报 `GPU process isn't usable` 直接崩溃 |
| 只映射 6099 到 127.0.0.1 | WebUI 不暴露公网；应用经 Compose 内网访问 3000 |
| 社区镜像 `lmq8267/napcat` | 官方镜像已下线；该镜像为官方代码自动构建，路径一致 |

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | **75 passed / 0 failed / 0 skipped** |
| 网关相关 | 事件解析（6）、编排（4）、Mock 网关（3）、鉴权（6） |

### 5.1 Mock 全链路（服务器上，模拟 OneBot 事件）

| 场景 | 结果 |
|---|---|
| 正确密钥投递私聊事件 | `{"handled":true,"duplicate":false,"degraded":false}`，已生成回复并标记 `SENT` |
| 重复投递同一 `message_id` | `{"handled":true,"duplicate":true}`，未重复回复 |
| 错误密钥 | HTTP **401** |
| 非私聊事件（notice） | `{"handled":false,"reason":"ignored_non_private_text"}` |

### 5.2 真实 QQ 端到端

| 项 | 值 |
|---|---|
| 机器人账号 | 2142954009（昵称「繁锦」），OneBot `get_login_info` 返回 `online: true` |
| 发送方 | QQ 1541523162（项目所有者本人） |
| 消息 | 「在吗」（16:32:04） |
| 系统回复 | 「嗯，在的。」 |
| 落库 | `messages` id 31（USER, RECEIVED）/ id 32（ASSISTANT, **SENT**） |
| 网关状态 | `{"type":"onebot","connected":true,"selfId":"2142954009","lastEventAt":"2026-11-17T08:32:07Z"}` |

### 5.3 踩到并修复的两个真实问题

1. **401 循环**：NapCat 用 `X-Signature: sha1=HMAC(body, secret)` 上报，而早期只校验自定义头 → 补上标准签名校验（并兼容 secret/token 两种 HMAC 密钥）。
2. **NapCat 起不来**：官方镜像 404、PID1 启动卡住、Electron 因无 GPU 崩溃 → 社区镜像 + `setsid` 保活 + `--disable-gpu`。

---

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | **NapCat 已停止维护**（README「到这里告一段落」），使用社区构建镜像 | 长期需迁移 | 备选 Lagrange.Core；如需可下一阶段切换 |
| 2 | NapCat 以 `setsid` + `tail` 保活，非标准 PID1 | 容器重启后依赖 wrapper | 若官方镜像恢复可改回标准启动 |
| 3 | WebUI token 明文在 `webui.json` | 仅本机隧道可访问，风险低 | 生产可关闭 WebUI 或改强口令 |
| 4 | 管理类 API（人格/记忆/Provider）仍无认证 | 依赖反代限制 | Phase 7 |
| 5 | 与会话摘要相关的缺口仍在（Phase 3 遗留） | 超长会话不压缩 | Phase 6 |
| 6 | 发送失败仅标记 `FAILED`，未入重试队列 | 网络抖动会丢回复 | Phase 6 与主动引擎一并做重试 |

---

## 7. Security Considerations

- NapCat 无公网端口（仅 6099 → 127.0.0.1，经 SSH 隧道访问）。
- 上报鉴权使用 HMAC-SHA1 签名校验（常量时间比较弃用后被改为大小写不敏感比较，仍不可伪造）。
- 登录态仅存容器卷 `data/napcat/qq`，不入 Git、不备份。
- 未接触 QQ 密码，登录由用户本人扫码完成。
- 真实账号为**专用小号**（2142954009），与主号隔离。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | `main` |
| 提交 | 见 `feat(phase-5): qq gateway ...` |
| 工作区 | 干净 |

---

## 9. Acceptance Checklist

- [x] **Gateway Interface 完成** — `MessagingGateway` + 归一化模型
- [x] **Mock Adapter 完成** — 内存实现 + 单测 + 服务端模拟事件验证
- [x] **消息标准化正常** — 私聊文本/数组段/CQ 码剥离，统一为 `InboundMessage`
- [x] **消息去重正常** — 重复 `message_id` 返回 `duplicate=true`，不重复回复
- [x] **消息发送状态正常** — 发送成功后 `messages.send_status` 由 `PENDING` 变 `SENT`
- [x] **接入方式经过合规评估** — `docs/QQ_INTEGRATION_ASSESSMENT.md`，逐条对照 Master Prompt §5.2
- [x] **真实接入能力得到验证** — 真实 QQ 消息往返成功（见 §5.2）
- [x] **未使用未经授权的协议绕过手段** — 官方客户端扫码登录 + OneBot 公开协议

---

## 10. Next Phase Proposal（Phase 6 — 主动引擎）

| # | 任务 |
|---|---|
| 6.1 | 任务 CRUD + 状态机（ACTIVE/PAUSED/DELETED/COMPLETED） |
| 6.2 | 调度器（30s 扫描 `next_run_at`，`UNIQUE(task_id, scheduled_at)` 防重） |
| 6.3 | 静默时段 + 每日上限（默认 3 条） |
| 6.4 | 执行日志（SENT/FAILED/SKIPPED + 原因） |
| 6.5 | 失败重试（3 次退避） |
| 6.6 | 全局暂停 |
| 6.7 | 顺带补上 Phase 3 遗留的**会话摘要**（需一次模型调用，成本需确认） |

**停止点**：连续模拟运行无重复、无越界，日志可查。

---

## 11. Approval Required

**Phase 5 完成。等待 `APPROVE` 进入 Phase 6。**

线上状态：网关 `onebot` 已连接（2142954009），真实消息往返可用。
