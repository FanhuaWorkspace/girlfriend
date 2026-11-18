# 集成差距清单（integration-gaps）

| 项 | 值 |
|---|---|
| 阶段 | P0 |
| 日期 | 2026-11-18 |
| 结论 | **存在 1 个新的资源阻塞（BGE-M3 内存），其余已决策** |

严重度：🔴 阻塞 / 🟠 高 / 🟡 中 / 🟢 低

---

## 阻塞项（G1–G3 已决策，见 decision-record.md）

| 编号 | 决策结果 |
|---|---|
| G1 | **独立服务**（REST 调用，不跨库） |
| G2 | **使用 Mem0 sidecar** |
| G3 | **本地 BGE-M3**（资源风险，见 decision-record §3） |

### 原始分析（保留）

### G1 🔴 进程边界自相矛盾：嵌入式模块 vs 独立 REST 服务

- **证据**：`MEMORY_ARCHITECTURE.txt` §1 写 "Project Memory is NOT an independent application. It must be implemented as an internal module of the existing Project Girlfriend project"；`PROJECT_GIRLFRIEND_MEMORY_MERGE.md.txt` 核心原则 4–5 写 "Girlfriend 只通过 REST API 访问 Project Memory / 不允许跨项目直接访问数据库"。
- **影响**：决定 P1 是"扩展 Java 包"还是"新建服务"，两者工作量与部署形态完全不同。
- **建议**：按嵌入模块做（与现有 `memory` 包一致、不新增容器），REST 仅作为管理端接口保留。

### G2 🔴 Mem0（Python）无法嵌入 Java 运行时

- **证据**：Mem0 OSS 是 Python 包；本项目是 Java 25 / Spring Boot 4.1.2，代码中无任何 Python 互操作。
- **影响**：若坚持 Mem0，必须新增 sidecar 容器 + 第二套部署/监控；且 Mem0 默认历史后端是 SQLite，违反"无未管理 SQLite"原则。
- **建议**：走路线 A（Java 内自研抽取/去重 + Qdrant），或明确接受 sidecar 的代价。

### G3 🔴 Embedding Provider 未定且 DeepSeek 不支持

- **证据**：现有 LLM 只有 DeepSeek（`deepseek-flash`，chat completions）。DeepSeek 未提供 embedding 接口；仓库中无任何 embedding 实现。
- **影响**：没有 embedding 就没有向量检索；维度未定则 Qdrant collection 无法建，索引重建策略也无法定。
- **建议**：在 P1 前选定（第三方 embedding API / 本地小模型 / 先不做向量、保留关键词检索）。

---

## 高风险项

### G4 🟠 资源预算超支风险

- **证据**：宿主 3.8 GB，Mailu 占 ~1.2 GB，现有三容器上限合计 2.08 GB；Qdrant + Mem0 + 本地 embedding 最坏再加 ~1.2 GB。
- **建议**：最多新增一个组件；或把 Qdrant 与 embedding 放到后续阶段。

### G5 🟠 没有工具调用框架

- **证据**：`llm` 包只有 chat completions，无 tools/function calling；集成文档 §8 要求 7 个记忆工具。
- **建议**：P1 先定义工具层接口（不接模型），P3 再接 function calling；否则 7 个工具无法验收。

### G6 🟠 数据库缺少目标表

- **证据**：现有 `memories` 只有 `version` 列 + `source_message_ids` JSON；无 `memory_versions` / `memory_evidence` / `memory_reviews` / `memory_outbox` / `memory_scopes`。
- **建议**：P1 出正式库表设计（当前 `MEMORY_DATABASE.txt` 是架构文档副本，不可用）。

---

## 中低风险项

| ID | 问题 | 证据 | 建议 |
|---|---|---|---|
| G7 🟡 | 现有记忆模块与新目标重叠 | `memory` 包 10 个类，包含规则抽取与关键词检索 | 扩展而非重写；保留现有审核与敏感策略 |
| G8 🟡 | 文档基线过期 | 文档写 Java 21，实际 25 | 更新文档或声明"以代码为准" |
| G9 🟡 | Project Memory 仓库不存在 | 本机只有 `memory/*.txt` 设计文档 | P0 只能审文档；实现需从零建 |
| G10 🟡 | `MEMORY_MAIN.txt` 截断 / `MEMORY_DATABASE.txt` 是副本 / 文件名拼写错误 | 见 `project-memory-audit.md` | 补写后再进 P1 |
| G11 🟢 | 无 scope 隔离 | 当前单用户 | 加 `scope_id` 列，默认 `default` |
| G12 🟢 | 降级要求已满足 | 检索失败不影响回复 | 保持并补测试 |

---

## 依赖关系

```
G1 ─┬─► 决定进程边界 ─┬─► G2 是否要 sidecar
    │                 └─► G6 库表设计
G3 ─┴─► 决定是否上向量检索 ─► G4 资源预算 ─► P2 能否实施
G5 ───► 决定 7 个工具是否本期落地
```

