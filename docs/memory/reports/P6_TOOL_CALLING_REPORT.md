# P6 工具调用报告（P6_TOOL_CALLING_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P6 — Tool Calling |
| 日期 | 2026-11-18 |
| 状态 | 完成，等待 P7 批准 |
| 关键结论 | **DeepSeek 支持 function calling**（已实测），工具调用已接入对话且带意图门槛 |

---

## 1. 先验证的前提

直接调 DeepSeek `/chat/completions` 带 `tools`：

```
finish_reason: tool_calls
tool_calls: [{"name":"search_memory","arguments":"{\"query\": \"他最近在学什么\"}"},
             {"name":"search_memory","arguments":"{\"query\": \"学习 课程 技能\"}"}]
```

→ 支持，不需要降级方案。

---

## 2. 实现

| 文件 | 内容 |
|---|---|
| `memory/tools/ToolContext.java` | 身份上下文（scope / owner / 会话 / allowDelete），**全部服务端注入** |
| `memory/tools/ToolCall.java` | 已解析的工具调用 |
| `memory/tools/MemoryToolExecutor.java` | 执行 6 个记忆工具，删除需 `allowDelete=true` |
| `memory/tools/MemoryTools.java` | 意图门槛 + 请模型规划 + 执行 + 日志 |
| `memory/remote/MemoryRemoteClient.java` | 新增 `getMemoryJson` / `getTimelineJson` / `delete` |
| `conversation/ConversationService.java` | 记忆相关消息在组装 Prompt 前追加工具结果 |
| `application.yml` / compose | `app.tools.enabled`（默认 false，已灰度开启） |

### 暴露给模型的工具（仅只读）

`search_memory`、`get_memory`、`get_memory_timeline`。
`propose_memory` / `delete_memory` **不暴露**：前者由抽取链路自己写候选，后者必须用户显式授权。

### 安全边界

| 规则 | 实现 |
|---|---|
| 模型不得指定用户/scope | `ToolContext` 由服务端构造，工具参数只读 `query` / `publicId` |
| 删除需授权 | `allowDelete=false` 时直接返回"拒绝执行"，且不调用客户端 |
| 失败不影响对话 | 执行异常转成文本，规划异常返回空列表 |

---

## 3. 生产验证

| 场景 | 结果 |
|---|---|
| 「你还记得我最近在学什么吗」 | 日志 `memory tools planned: [search_memory, search_memory]`；memory-service 收到 2 次 `/v1/memories/search` 200 |
| 意图门槛：普通消息「今天天气不错，午饭吃了面」 | **无** tools 日志，无额外模型调用 |
| 延迟对比 | 普通消息 **2.03 s**；记忆相关消息 **4.88 s** |

Java 测试：**128 passed**（新增 9 个：工具解析、越权拒绝、scope 注入、失败吞掉）。

---

## 4. 已知问题

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | 记忆相关消息 **+2.8 s** 延迟（多一次规划调用） | 用户可感知变慢 | P8 换更快模型做规划，或对明显意图直接检索 |
| 2 | 工具结果以文本形式拼进 Prompt | 不是标准 tool 消息，模型利用率一般 | P7/P8 改为多轮 tool 消息 |
| 3 | 只暴露 3 个只读工具 | `propose_memory` 等未开放 | P7 配合管理端开放 |
| 4 | 规划与主回复用同一 provider/model | 成本翻倍 | P8 支持独立"规划模型" |

---

## 5. 成本提示

每条**命中意图关键词**的消息会多一次模型调用（约 200 tokens 输出上限）。当前只有「记忆/记得/之前/以前/我说过/还记得/上次」触发。

---

## 6. 下一阶段（P7 — Management）

| 任务 | 说明 |
|---|---|
| 审核界面 | 后台「记忆」页切到新表：候选列表、通过/拒绝、证据展示 |
| 时间线 | 版本历史与审核记录 |
| 冲突处理 | `POSSIBLE_CONFLICT` 标记与人工决断 |
| outbox 运维 | dead 事件列表 + 一键重试 |
| 删除流程 | 管理端删除 → 三阶段任务状态展示 |

---

## 7. 结论

P6 完成：工具调用真实可用、边界受控、有意图门槛。

**准备进入 P7（管理端）。**
