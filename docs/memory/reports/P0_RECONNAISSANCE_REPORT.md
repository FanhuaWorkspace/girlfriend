# P0 侦察报告（P0_RECONNAISSANCE_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P0 — Repository Reconnaissance（只读） |
| 日期 | 2026-11-18 |
| 状态 | 完成，已被 P1 采纳 |

> 完整证据见 `docs/integration/` 下 7 份文档；本文件按 `MEMORY_MAIN.txt` §12 的路径要求归档一份索引。

---

## 1. 侦察结果索引

| 检查项 | 结论 | 证据文档 |
|---|---|---|
| 仓库结构 | Java 14 个包 + Astro 前端 + deployment + scripts + docs | `project-girlfriend-audit.md` §2 |
| 语言/框架版本 | Java **25**、Spring Boot **4.1.2**、Maven 3.9.16 | 同上 §1 |
| 依赖管理 | Maven（单模块）；Boot BOM 管理版本 | 同上 §1 |
| 数据库配置 | MySQL 8.4 容器，未暴露宿主端口；Hikari 8 连接 | 同上 §5 |
| 现有 Schema | Flyway V1–V4，15 张业务表 + admin_users | 同上 §4 |
| 身份模型 | `users`（QQ external_id）、单真实用户、机器人自号已排除 | 同上 §6 |
| 对话流水线 | gateway → conversation → prompt → llm → 落库 → 发送 | 同上 §2 |
| LLM/DeepSeek | OpenAI 兼容客户端，`deepseek-flash`，无 embedding | `dependency-audit.md` §3 |
| 工具调用 | **不存在** | `project-girlfriend-audit.md` §6 |
| 配置与密钥 | `.env`（600）+ AES-GCM 加密 LLM Key + JWT | 同上 §5 |
| 日志与异常 | ECS JSON、traceId、全局异常处理 | 同上 §5 |
| 异步能力 | `@Scheduled`（30s）+ `CompletableFuture`（摘要） | 同上 §2 |
| 测试框架 | JUnit 5 + Mockito，**116 个测试通过** | 同上 §5 |
| 部署结构 | Docker Compose（app/mysql/napcat），nginx 反代 `/gf/` | 同上 §5 |
| 资源需求 | 3.8 GB 宿主，现有三容器上限 2.08 GB，Mailu 共存 | 同上 §5 |

## 2. 两项目文档勘察

- Project Memory **无代码**，仅有 5 份设计文档（当时 `MEMORY_DATABASE.txt` 与架构文档字节相同、`MEMORY_MAIN.txt` 截断）。
- 上述两处缺陷已由用户在 2026-11-18 重写修复，P1 基于新版本。

## 3. P0 结论

- 现有系统**可复用**：MySQL、Flyway、LLM 客户端、审核流、管理端、备份脚本。
- **需新增**：memory-service、Qdrant、embedding、5 张新表、工具层。
- 三个阻塞项（进程边界 / Mem0 形态 / embedding 选型）已在 P1 定稿。
