# Project Girlfriend — API 设计（API）

| 项 | 值 |
|---|---|
| 版本 | 1.0.0（v1） |
| 日期 | 2026-11-16 |
| Base URL | `https://services.fanhua.moe/gf/api/v1` |
| 本地地址 | `http://127.0.0.1:60001/gf/api/v1` |
| 规范 | OpenAPI 3.1（Phase 2 由 springdoc 生成） |
| 认证 | 管理端 `Authorization: Bearer <JWT>`；网关回调 `X-Gateway-Secret` |

---

## 1. 通用约定

### 1.1 响应结构

成功：

```json
{
  "code": "OK",
  "message": "success",
  "data": { },
  "traceId": "01J9Z8K3M4N5P6Q7R8S9T0"
}
```

失败：

```json
{
  "code": "MEMORY_NOT_FOUND",
  "message": "记忆不存在或已删除",
  "data": null,
  "traceId": "01J9Z8K3M4N5P6Q7R8S9T0"
}
```

### 1.2 分页

请求：`?page=1&size=20&sort=createdAt,desc`
响应 `data`：

```json
{
  "items": [],
  "page": 1,
  "size": 20,
  "total": 137,
  "totalPages": 7
}
```

约束：`size` 默认 20，最大 100；`page` 从 1 开始。

### 1.3 错误码

| HTTP | code | 含义 |
|---|---|---|
| 400 | `VALIDATION_FAILED` | 参数校验失败（`data.errors[]` 给字段级原因） |
| 401 | `UNAUTHORIZED` | 未登录/Token 失效 |
| 403 | `FORBIDDEN` | 无权限 |
| 404 | `NOT_FOUND` | 资源不存在 |
| 409 | `CONFLICT` | 状态冲突（如任务已暂停不可执行） |
| 422 | `BUSINESS_RULE_VIOLATION` | 业务规则不满足（如超出主动消息上限） |
| 429 | `RATE_LIMITED` | 触发限流 |
| 500 | `INTERNAL_ERROR` | 未预期错误（不暴露堆栈） |
| 502 | `UPSTREAM_ERROR` | LLM/网关上游失败 |
| 503 | `SERVICE_UNAVAILABLE` | 依赖不可用（DB/网关） |

### 1.4 其它约定

- 所有时间为 ISO-8601 UTC：`2026-11-16T08:00:00.000Z`。
- 所有 ID 使用 `public_id`（ULID），不暴露自增主键。
- 写操作支持 `Idempotency-Key` 头（可选），重复请求返回首次结果。
- 限流：管理端 60 req/min/IP；网关回调 300 req/min/IP。
- 内容类型：`application/json; charset=utf-8`。

---

## 2. 认证

### POST `/auth/login`

```json
{ "username": "admin", "password": "********" }
```

响应：

```json
{
  "code": "OK",
  "data": {
    "accessToken": "eyJhbGciOi...",
    "expiresIn": 7200,
    "tokenType": "Bearer"
  }
}
```

规则：连续 5 次失败锁定 15 分钟；错误统一返回 `UNAUTHORIZED`，不区分"用户不存在/密码错误"。

### POST `/auth/logout`

失效当前 Token（服务端黑名单或短 TTL）。

### GET `/auth/me`

返回当前管理员信息。

---

## 3. 系统

### GET `/system/health`

无需认证（仅内网/nginx 白名单可访问）。

```json
{
  "code": "OK",
  "data": {
    "status": "UP",
    "components": {
      "database": "UP",
      "llm": "UP",
      "gateway": "CONNECTED"
    },
    "version": "1.0.0",
    "uptimeSeconds": 86400
  }
}
```

### GET `/system/config` / PUT `/system/config`

```json
{
  "proactive.daily_limit": "3",
  "proactive.quiet_start": "23:00",
  "proactive.quiet_end": "08:00",
  "emotion.enabled": "true"
}
```

---

## 4. 人格

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/personas` | 列表（v1 通常 1 条） |
| GET | `/personas/{id}` | 详情（含当前 config） |
| POST | `/personas` | 创建 |
| PUT | `/personas/{id}` | 更新（自动生成新版本） |
| GET | `/personas/{id}/versions` | 版本列表 |
| POST | `/personas/{id}/rollback/{version}` | 回滚到指定版本 |
| GET | `/personas/{id}/export` | 导出 JSON |
| POST | `/personas/import` | 导入 JSON |

创建/更新请求体：

```json
{
  "name": "小满",
  "background": "……",
  "traits": ["温和", "好奇", "有边界感"],
  "languageStyle": "口语化，短句，偶尔用语气词",
  "catchphrases": ["嗯……"],
  "replyLength": "SHORT",
  "emojiLevel": "LOW",
  "proactiveness": "NORMAL",
  "boundaries": ["不假装有现实身体", "不索取隐私"],
  "enabled": true
}
```

校验：`name` 1–32 字；`traits` 3–8 项；`boundaries` ≥ 1 项；枚举值见 SRS §5.3。

---

## 5. 会话与消息

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/conversations` | 列表（分页，按 lastMessageAt 倒序） |
| GET | `/conversations/{id}` | 详情 |
| GET | `/conversations/{id}/messages` | 消息分页（默认 50 条，倒序） |
| POST | `/conversations/{id}/messages` | 后台手动发消息（调试用） |
| POST | `/conversations/{id}/archive` | 归档 |
| GET | `/conversations/{id}/summary` | 当前摘要 |

消息响应示例：

```json
{
  "id": "01J9Z8...",
  "role": "ASSISTANT",
  "content": "在的，刚在整理东西。今天怎么样？",
  "sendStatus": "SENT",
  "occurredAt": "2026-11-16T08:00:03.120Z",
  "metadata": { "model": "deepseek-chat", "totalTokens": 812, "latencyMs": 1840 }
}
```

---

## 6. 记忆

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/memories` | 列表；支持 `?status=ACTIVE&type=PREFERENCE&q=关键词` |
| GET | `/memories/{id}` | 详情 |
| POST | `/memories` | 手动创建（直接 ACTIVE） |
| PUT | `/memories/{id}` | 编辑内容/权重/类型 |
| POST | `/memories/{id}/disable` | 禁用（检索不返回） |
| POST | `/memories/{id}/enable` | 恢复 |
| DELETE | `/memories/{id}` | 删除（DELETED，检索强制过滤） |
| GET | `/memories/candidates` | 待审候选（`status=PENDING`） |
| POST | `/memories/candidates/{id}/approve` | 通过（可带编辑后的内容） |
| POST | `/memories/candidates/{id}/reject` | 拒绝 |
| GET | `/memories/export` | 导出全部记忆（JSON） |
| POST | `/memories/search` | 调试用：查看某 query 的召回结果与分数 |

创建请求：

```json
{
  "type": "PREFERENCE",
  "content": "用户偏好 Java 与 Spring Boot",
  "importance": 0.8,
  "sensitive": false,
  "expiresAt": null
}
```

`search` 响应（用于调参与验收）：

```json
{
  "query": "我用什么语言",
  "results": [
    { "id": "01J9...", "content": "用户偏好 Java 与 Spring Boot", "score": 0.87, "reasons": ["keyword:java", "importance:0.8", "recency:0.9"] }
  ]
}
```

---

## 7. 主动任务

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/tasks` | 列表（含 nextRunAt、enabled、paused） |
| POST | `/tasks` | 创建 |
| PUT | `/tasks/{id}` | 更新 |
| POST | `/tasks/{id}/pause` | 暂停 |
| POST | `/tasks/{id}/resume` | 恢复 |
| DELETE | `/tasks/{id}` | 删除 |
| GET | `/tasks/{id}/logs` | 执行日志（分页） |
| POST | `/tasks/global-pause` | 全局暂停（所有任务） |
| POST | `/tasks/global-resume` | 全局恢复 |

创建请求：

```json
{
  "type": "DAILY",
  "cronExpr": "0 0 9 * * *",
  "timezone": "Asia/Shanghai",
  "messageTemplate": "早上好，今天也要好好吃饭。",
  "enabled": true
}
```

一次性任务：

```json
{ "type": "ONCE", "runAt": "2026-11-18T12:00:00.000Z", "messageTemplate": "记得交报告。" }
```

规则：
- `messageTemplate` ≤ 500 字。
- 超出每日上限 → 创建仍成功，但执行时记 `SKIPPED`（`reason=DAILY_LIMIT`）。
- 静默时段内 → `SKIPPED`（`reason=QUIET_HOURS`）；`ONCE` 顺延一次。

---

## 8. 模型供应商

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/llm/providers` | 列表（Key 掩码） |
| POST | `/llm/providers` | 创建 |
| PUT | `/llm/providers/{id}` | 更新（Key 传 `null` 表示不变） |
| DELETE | `/llm/providers/{id}` | 删除 |
| POST | `/llm/providers/{id}/test` | 连通性测试（发一条极短请求） |
| GET | `/llm/providers/{id}/usage` | 用量统计（按天） |

响应中 Key 永远为 `sk-****abcd` 形式。

---

## 9. 用量与审计

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/llm/usage` | 总用量（`?from=&to=&groupBy=day\|provider`） |
| GET | `/audit` | 审计日志（分页，`?action=&from=&to=`） |

---

## 10. 网关回调（内部）

### POST `/gateway/onebot/event`

由 NapCat 调用（HTTP 上报模式）。

请求头：`X-Gateway-Secret: <shared secret>`

请求体：OneBot 11 事件 JSON（`post_type=message`、`message_type=private`）。

响应：`{"code":"OK"}`（必须快速返回，处理异步化）。

规则：
- 校验失败 → 401，不落库。
- 重复 `message_id` → 200 且不重复处理。
- 处理超时不影响响应（异步）。

### GET `/gateway/status`

返回：`{"connected": true, "selfId": "2142954009", "lastEventAt": "..."}`。

---

## 11. 前端路由（管理后台）

| 路由 | 页面 |
|---|---|
| `/gf/` | 概览 |
| `/gf/login` | 登录 |
| `/gf/persona` | 人格管理 |
| `/gf/conversations` | 对话查看 |
| `/gf/memories` | 记忆管理 |
| `/gf/tasks` | 主动任务 |
| `/gf/models` | 模型配置 |
| `/gf/audit` | 审计日志 |
| `/gf/settings` | 系统设置 |

前端只通过上述 REST API 读写，不做任何本地状态持久化（除 Token）。

---

## 12. 版本与兼容

- 路径版本：`/api/v1`。
- 破坏性变更 → `/api/v2`，v1 保留至少一个阶段。
- 新增字段向后兼容，客户端应忽略未知字段。
- 废弃字段先标记 `deprecated`，一个阶段后移除。
