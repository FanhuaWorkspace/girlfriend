# P9 批量阶段报告（P9_BATCH_REPORT）— 第一批

| 项 | 值 |
|---|---|
| 阶段 | P9（一次性批量） |
| 日期 | 2026-11-18 |
| 状态 | 第一批完成，继续第二批 |
| 测试 | Java **134 passed**、Python **14 passed** |

---

## 1. 本批完成（4 项）

### 1.1 可编辑的主动任务休眠时间（你的直接需求）

后台「主动任务」页新增：

```
静默开始（休眠）[22:30]   静默结束（醒来）[07:30]   [保存静默时段]
```

- 走 `PUT /api/v1/system/config`（白名单 + `HH:mm` 校验）
- **立即生效**，无需重启（调度器每次扫描都读库）
- 实测：改成 22:30–07:30 成功落库；非法值 `25:99` → `400 时间格式必须为 HH:mm`
- 测试后已恢复为 23:00–08:00

### 1.2 记忆编辑（走版本 + 重新审核）

后台「记忆」每条新增「编辑」按钮：

```
v1 approved → 编辑 → v2 pending_review   ✅
用过期版本再编辑 → 409 CONFLICT          ✅
```

- 乐观锁：必须带 `current_version`
- 编辑后回到 `pending_review`，需重新审核才生效
- 版本历史在时间线里可查

### 1.3 抽取专用线程池 + 失败重试

- 新增 `memoryExtractionExecutor`（2 线程、daemon），不再占用公共 `ForkJoinPool`
- 抽取失败自动重试 1 次，仍失败只记日志，不影响回复

### 1.4 软删记录保留清理

- memory-service 每 6 小时执行一次 `run_retention()`
- 清理 **30 天前**软删的记录（FK 级联清版本/证据/审核）与旧删除任务
- **同时删除 Qdrant 向量**（第一版漏了，实测发现后修复）
- 实测：40 天前的记录 → `{'records': 1}`，向量点数 0

---

## 2. 修复的 3 个缺陷（都是本批自测发现）

| # | 问题 | 修复 |
|---|---|---|
| 1 | 保留清理只删库、留孤儿向量 | 先删向量再删行 |
| 2 | 版本冲突返回 500 而非 409 | 客户端 409 转 `BusinessException(CONFLICT)`，并在 `send()` 里补 `catch` 透传 |
| 3 | `os` 未导入导致 memory-service 启动崩溃 | 补 `import os`（容器重启约 1 分钟） |

---

## 3. 第二批待办（继续）

| # | 项 | 预计 |
|---|---|---|
| 1 | `archive` 归档接口 + 列表筛选 | 小 |
| 2 | 删除任务三阶段状态展示 | 小 |
| 3 | Mem0 历史关闭/迁移（合规） | 中 |
| 4 | 冲突合并/择一操作 | 中 |
| 5 | 管理端分页 + 搜索 | 中 |
| 6 | 规划模型可配置（延迟 4.9s → ≤3.5s） | 小（需你定模型） |
| 7 | 告警（健康检查 + 通知） | 中 |
| 8 | 工具结果改标准 tool 消息 | 中 |
| 9 | 浏览器端人工验收（**只能你点**） | — |

---

## 4. 当前线上状态

```json
{"status":"UP","database":"UP","llm":"CONFIGURED"}
memory-service: mysql UP / qdrant UP / 死信 0
```

记忆数据已清空（0 条活跃、0 向量点）。静默时段 23:00–08:00。

---

## 5. 需要你决定的两件事

1. **规划模型**（第 6 项）：继续 `deepseek-flash`，还是换更快的？这决定能否把记忆类消息压到 3.5s 内。
2. **Mem0 历史**（第 3 项）：直接关闭（丢 Mem0 内部历史、我们权威库不受影响）还是迁 MySQL（工作量大）？我建议关闭。

其余第二批我会继续推进。

---

# 第二批（2026-11-18 晚）

| 项 | 结果 |
|---|---|
| 决策 | 规划模型继续 `deepseek-flash`；Mem0 历史**丢弃** |
| Mem0 历史 | 改为 `/tmp/mem0-history.db`（容器内临时目录，重启即消失，不进备份） |
| 模拟真人打字 | 新增 `HumanTyping`：先置"正在输入"，再按字数延迟发送 |
| 打字状态 | NapCat 支持 `set_input_status`（实测 retcode 0，约 0.1 s）；客户端用 300ms 短超时，失败静默 |
| 参数 | `base-ms=600`、`per-char-ms=35`、`max-ms=6000`，可用 env 覆盖 |

## 延迟参数演进

| 版本 | 每字 | 28 字回复实测 | 说明 |
|---|---|---|---|
| 第一版 | 35 ms | ~4.5 s | 约 28 字/秒，明显是机器速度（被打回） |
| 第二版 | 500 ms | ~22 s | 约 120 字/分钟，真实但太磨人 |
| **当前** | **250 ms** | **~13 s** | 约 240 字/分钟，偏快的真人；封顶 12 s |

当前参数：`base=700ms`、`per-char=250ms`、`标点停顿=250ms`、`抖动 ±30%`、`封顶 12s`。

想更慢/更快直接改 `.env`：

```bash
APP_HUMANIZE_PER_CHAR_MS=500   # 很真实，长回复约 20s
APP_HUMANIZE_PER_CHAR_MS=150   # 干脆利落，长回复约 10s
```

## 新增/修改

- `gateway/HumanTyping.java`（新）
- `gateway/MessagingGateway.java` 增加默认 `typing()`
- `gateway/OneBotGateway.java` 实现 `typing()`（独立短超时客户端）
- `gateway/GatewayOrchestrator.java` 发送前调用模拟
- `application.yml` / compose 增加 `APP_HUMANIZE_*`
- `girlfriend-memory/app/mem0_adapter.py` 历史改 ephemeral
- 测试：Java **138 passed**（新增 4 个 HumanTyping 用例）

