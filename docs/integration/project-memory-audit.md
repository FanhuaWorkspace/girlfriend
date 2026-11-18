# Project Memory 文档审计（project-memory-audit）

| 项 | 值 |
|---|---|
| 阶段 | P0 |
| 日期 | 2026-11-18 |
| 检查范围 | `memory/` 目录 5 个文件 + 根目录 `PROJECT_GIRLFRIEND_MEMORY_MERGE.md.txt` |

---

## 1. 文件清单与完整性

| 文件 | 行数 | SHA-256 前 16 位 | 状态 |
|---|---|---|---|
| `MEMORY_MAIN.txt` | 171 | `303C17152961B8E1` | ⚠️ **在句子中间截断**（结尾 "If the existing application"） |
| `MEMORY_ARCHITECTURE.txt` | 531 | `BAC5B9A1D3EC760B` | 完整 |
| `MEMORY_DATABASE.txt` | 531 | `BAC5B9A1D3EC760B` | ❌ **与 ARCHITECTURE 字节完全相同**，不是数据库设计 |
| `MEMORY_INTERGRATION.txt` | 550 | `AFD2410CF2C37EEE` | 完整（文件名拼写错误：INTERGRATION） |
| `MEMORY_ACCEPTANCE.txt` | 479 | `CE3C5791BB671065` | 完整，17 章 |
| `PROJECT_GIRLFRIEND_MEMORY_MERGE.md.txt` | 105 | — | 完整，定义 P0 范围 |

> 判定依据：`Get-FileHash` 与 `Get-Content | Measure-Object` 实测。

---

## 2. 内容质量评估

### 2.1 好的部分

- 架构文档的原则清晰：MySQL 权威、Qdrant 可重建、LLM 不得执行 SQL、默认审核、删除需授权。
- 集成文档给出了运行时序（检索→注入→生成→抽取）、上下文预算、失败降级矩阵（Qdrant/Mem0/MySQL/Embedding/超时）。
- 验收文档按维度拆分（数据库/抽取/检索/生命周期/一致性/Mem0/对话/工具/性能/部署/安全/文档），可直接转成测试用例。

### 2.2 硬伤

| ID | 问题 | 影响 |
|---|---|---|
| M1 | **`MEMORY_DATABASE.md` 不存在**（文件是架构文档的副本） | P1 的库表设计无基线，必须先补写 |
| M2 | `MEMORY_MAIN.txt` 截断 | 缺失"关键技术决策"后半段与后续阶段说明 |
| M3 | 文档写 **Java 21**，实际项目是 **Java 25**（用户明确要求） | 基线过期，需更新或声明以代码为准 |
| M4 | 工具调用章节假设"已有 tool-calling 框架"，但 Girlfriend **没有实现工具调用** | 7 个 memory 工具需要先建工具层 |
| M5 | "Project Memory 仓库"在本机**不存在**（只有设计文档，无代码） | MERGE 的"检查 Project Memory 仓库"无法执行，只能审文档 |
| M6 | 文件名拼写 `INTERGRATION` | 引用时易出错，建议统一为 `INTEGRATION` |

---

## 3. 与现有系统的重复度

| 目标文档概念 | 现有实现 | 结论 |
|---|---|---|
| Memory Record | `memories` 表 | 可扩展 |
| Memory Versions | `version` 列 | 需新表 |
| Memory Evidence | `source_message_ids` JSON | 需新表 |
| Review Records | 状态字段 + 审计日志 | 部分可复用 |
| Outbox Events | 无 | 需新建 |
| Scope | 无（单用户） | 需新增列，但当前只有 1 个真实用户 |

---

## 4. 结论

Project Memory 目前是**一套完整但有几处硬伤的设计文档**，没有可运行代码。

进入 P1 前必须补齐：

1. 真正的 `MEMORY_DATABASE.md`（表结构、索引、迁移策略）。
2. `MEMORY_MAIN.txt` 缺失部分。
3. Java 版本基线更新为 25。
4. 明确 tool-calling 是否本期实现（决定 7 个工具是否落地）。
