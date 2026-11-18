# P5 对话集成报告（P5_CONVERSATION_INTEGRATION_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P5 — Conversation Integration |
| 日期 | 2026-11-18 |
| 状态 | 完成（含降级验证），等待 P6 批准 |
| 影响面 | 改动**线上对话链路**；已灰度开启并验证降级 |

---

## 1. 交付物

| 文件 | 内容 |
|---|---|
| `memory/remote/MemoryRemoteProperties.java` | `app.memory.remote.*` 配置（enabled/base-url/token/timeout-ms/extract-enabled） |
| `memory/remote/MemoryRemoteClient.java` | 客户端接口（search / extract） |
| `memory/remote/HttpMemoryRemoteClient.java` | HTTP 实现：**强制 HTTP/1.1**、超时、失败抛异常、错误带响应体 |
| `memory/remote/MemoryRemoteConfig.java` | 仅当 `enabled=true` 才注册 Bean |
| `conversation/ConversationService.java` | 检索：远程优先 → 异常/空结果回退本地；抽取：远程异步 / 本地规则 |
| `application.yml` | `app.memory.remote` 默认 false（灰度开关） |
| `deployment/docker-compose.yml` | app 注入 `APP_MEMORY_REMOTE_*`，地址指向内网 `memory-service:8100` |
| `HttpMemoryRemoteClientTest` | 3 个用例（解析、5xx 抛错、extract 失败） |

---

## 2. 生产验证（真实链路）

| 验证 | 结果 |
|---|---|
| app → memory-service 连通 | `172.21.0.3 → POST /v1/memories/search 200`、`/v1/memories/extract 200` |
| 发送 QQ 消息后异步抽取 | `memory_records` 新增 2 条候选，`scope_id = 用户 public_id`，`status=pending_review` |
| 审核后语义检索 | 返回 2 条（score 0.512 / 0.476） |
| **降级**：停掉 memory-service 后发消息 | 消息仍被处理（`handled:true`），日志 `remote memory search failed, fallback to local`，回复正常 |
| 恢复服务 | health `UP`，继续正常工作 |
| 回归 | Java **119 tests passed**；Python **14 passed** |

---

## 3. 过程中发现并修复的 4 个问题

| # | 问题 | 影响 | 修复 |
|---|---|---|---|
| 1 | `application.yml` 里重复的顶级 `app:` 键 | **应用启动失败**（YAML 解析异常，容器反复重启） | 把 `memory` 合并进已有 `app:` 段 |
| 2 | `docker compose up -d app` 不会重建镜像 | 跑了旧 jar，远程客户端根本没生效 | 必须 `--build`；已记录到部署流程 |
| 3 | Java 默认发 HTTP/2 升级，uvicorn 不支持 | 请求被拒（400 / `Unsupported upgrade request`） | 客户端强制 `HTTP_1_1` |
| 4 | 直接 SQL 删记录留下**孤儿向量**，去重误判为重复 | 抽取结果全部被判 DUPLICATE，写不进库 | 去重前回查 MySQL，孤儿向量顺手删除（自愈） |

> 第 4 条是真实缺陷，不只是测试残留：任何绕过 API 的数据清理都会触发。

---

## 4. 已知问题

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | 异步抽取用 `ForkJoinPool.commonPool` | 并发高时可能和其它异步任务争用 | P8 换成专用线程池 |
| 2 | 抽取失败无重试 | 该轮记忆丢失（不影响对话） | P7 加重试/告警 |
| 3 | 检索超时固定 800ms | 冷启动首次调用可能超时（模型加载） | 已有预热建议；P8 观察 |
| 4 | 管理端看不到新表数据 | 后台「记忆」页仍读旧 `memories` 表 | P7 |
| 5 | 软删记录仍留在表内 | 少量行 | P7 清理任务 |

---

## 5. 当前线上状态

```json
{"status":"UP","components":{"database":"UP","llm":"CONFIGURED","gateway":"CONNECTED"}}
memory-service 70 MB / 450 MB    qdrant 73 MB / 200 MB    app 265 MB / 768 MB
```

远程记忆已对新消息生效：检索走语义、抽取异步写入候选，失败自动回退本地规则。

---

## 6. 下一阶段（P6 — Tool Calling）

| 任务 | 说明 |
|---|---|
| 工具定义 | `search_memory` / `propose_memory` / `get_memory` / `get_memory_timeline` / `submit_memory_feedback` / `delete_memory` |
| 工具安全 | 用户/scope/会话由服务端注入，不信任模型参数（文档 §8.8） |
| LLM 支持 | 需确认 DeepSeek 是否支持 function calling；不支持则用"意图解析 + 服务端执行"的降级方案 |
| 验收 | 工具授权、越权拒绝、失败不影响普通对话 |

---

## 7. 结论

P5 完成：记忆服务已真正接入对话链路，且**降级路径经实测可用**。

**准备进入 P6（工具调用）。**
