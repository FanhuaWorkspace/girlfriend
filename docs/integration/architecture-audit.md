# 架构审计（architecture-audit）

| 项 | 值 |
|---|---|
| 阶段 | P0 代码盘点 |
| 日期 | 2026-11-18 |
| 依据 | `memory/MEMORY_ARCHITECTURE.txt`、`memory/MEMORY_INTERGRATION.txt`、`PROJECT_GIRLFRIEND_MEMORY_MERGE.md.txt` |
| 对象 | 现有 Project Girlfriend 仓库（`D:\Coding\Projects\Girlfriend`） |

---

## 1. 目标架构（文档声明）

```
Project Girlfriend
├── Existing Application（QQ Gateway / Conversation / Session / LLM / Prompt）
└── Project Memory
    ├── Memory Core（extraction / retrieval / update / dedupe / timeline / review / lifecycle）
    ├── MySQL 8.4（唯一权威）
    ├── Qdrant（可重建的向量索引）
    └── Mem0 OSS（记忆管理引擎）
```

原则：MySQL 权威、Qdrant 可重建、Mem0 只做管理、**Girlfriend 只通过 REST 访问 Memory**、不跨库直连、LLM 不得直接执行 SQL、记忆默认进审核队列、修改留版本、删除需授权、Memory 不可用时聊天要能降级。

---

## 2. 文档内部矛盾（必须先解决）

| ID | 矛盾 | 出处 |
|---|---|---|
| A1 | **"嵌入式模块" vs "独立服务 + 只走 REST"**：ARCHITECTURE 明确写 "Project Memory is NOT an independent application. It must be implemented as an internal module"，而 MERGE 指令写 "只通过 REST API 访问 / 不允许跨项目直接访问数据库"（暗示独立进程） | ARCHITECTURE §1 / MERGE 核心架构原则 4–5 |
| A2 | **Mem0 是 Python 库，Girlfriend 是 Java 进程**：文档要求 Mem0 负责抽取/检索，但没有任何一章说明 Java 如何调用它（sidecar？HTTP 包装？） | ARCHITECTURE §3.3、MAIN §5 |
| A3 | **Qdrant 是新容器**，但目标机已跑 Mailu + MySQL + app + NapCat（3.8 GB 内存），文档未做资源预算 | ARCHITECTURE §2.2 |
| A4 | **Mem0 历史默认走 SQLite**，而文档禁止"未受管理的 SQLite"，却没给替代方案 | ARCHITECTURE §3.3 |

---

## 3. 现有系统与目标架构的对照

| 目标能力 | 现有实现 | 差距 |
|---|---|---|
| Memory Facade | `MemoryService`（进程内） | 已有，但语义不同（无 scope/版本/证据） |
| 抽取 | `MemoryExtractor`（正则规则） | 目标是 Mem0/模型抽取 |
| 检索 | `MemoryRetriever`（2-gram + 时间衰减） | 目标是 Qdrant 语义检索 |
| 去重 | 仅按 `type+content` 精确去重 | 目标要语义去重 |
| 版本 | `version` 自增列 | 目标要独立版本表 + 证据链 |
| 审核 | `PENDING → ACTIVE/REJECTED` | 已有，接近目标 |
| 时间线 | 无 | 缺失 |
| 证据 | `source_message_ids` 一个 JSON 列 | 目标要 evidence 表 |
| 出箱（outbox） | 无 | 缺失（Qdrant 同步需要） |
| 工具调用 | **完全没有**（纯 chat completions） | 目标要求 7 个记忆工具 |
| 降级 | 已有（检索失败不影响回复） | 满足 |

---

## 4. 结论

1. 目标架构**无法按文档原样落地**，卡在 A1（进程边界）与 A2（Mem0/Java）两个未决问题上。
2. 现有 `memory` 包与目标重叠度高，**应当扩展而不是重写**（MERGE 也要求"不擅自删除现有功能"）。
3. Qdrant + Mem0 + embedding 三者会给这台共享机带来明显内存压力，需要先做预算。

**建议**：在 P1 之前先由人工拍板 A1/A2 两项（见 `integration-gaps.md` G1/G2），再决定技术路线。
