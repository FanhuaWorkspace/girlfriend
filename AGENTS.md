# AGENTS.md — 开发约定

本文件供任何在该仓库工作的 AI Agent 阅读。**优先级高于个人偏好**。

---

## 1. 阶段审批（最重要）

- 项目按 `docs/ROADMAP.md` 的 Phase 0–8 推进。
- **阶段内可自主执行**：建文件、写代码、跑测试、本地构建、阶段性 Git 提交。
- **跨阶段必须等待用户明确输入 `APPROVE`**。模糊肯定、讨论、未明确授权的指令**不算**批准。
- 其它指令：`REVISE:`、`RETEST`、`STATUS`、`STOP`、`ROLLBACK`。
- 每个阶段结束必须产出阶段报告（模板见 Master Prompt §21）。

## 2. 不可逾越的红线

- 不提交任何密钥、Token、密码、私钥（`.env` 已在 `.gitignore`）。
- 不逆向或破解 QQ 私有协议；不绕过登录验证、验证码、风控。
- 不修改服务器上与项目无关的服务（Mailu、其它 nginx 站点、ufw 既有规则）。
- 未经批准不执行生产部署、不改 DNS、不改防火墙。
- 不伪造测试结果，不把未实现功能标记为完成。
- 不删除失败测试来制造"全绿"。

## 3. 技术基线（不得擅自更换）

| 项 | 值 |
|---|---|
| JDK | **25**（硬约束；依赖不兼容则换依赖，**不降 JDK**） |
| 框架 | Spring Boot 4.1.2 |
| 构建 | Maven |
| 数据库 | MySQL 8.4（Docker） |
| 迁移 | Flyway，只追加不修改 |
| 端口 | 60001（仅 127.0.0.1） |
| context-path | `/gf` |
| API 前缀 | `/gf/api/v1` |

更换任何基线项必须先说明理由并获得批准。

## 4. 代码约定

- 包根：`moe.fanhua.girlfriend`。
- 模块边界：只能依赖对方**接口**，不得跨模块访问 Repository。
- 分层：`controller` → `service` → `repository`；controller 不写业务。
- DTO 与实体分离；对外一律 `public_id`（ULID），不暴露自增主键。
- 异常统一抛 `BusinessException(errorCode)`，由 `GlobalExceptionHandler` 转换。
- 所有时间用 `Instant`/`OffsetDateTime`，存 UTC。
- 不引入 Lombok（避免 JDK 25 注解处理器风险）；用 record 与显式构造。
- 不为了简单 CRUD 引入额外抽象。

## 5. 测试要求

- 新增业务逻辑必须有单元测试。
- 涉及数据库的行为用集成测试（Testcontainers 或独立测试库）。
- 外部服务（LLM、QQ）必须提供 Mock，测试不依赖真实网络。
- 提交前本地 `mvn -q test` 必须通过。

## 6. Git 约定

- 分支：`main`（稳定）、`develop`（集成）、`feature/*`。
- 提交格式：`feat(phase-2): initialize backend infrastructure`。
- 不强制重写已推送历史。
- 每个阶段结束生成 Git 状态记录。

## 7. 部署约定

- 服务器 `173.231.39.200`，用户 `fanhua`（免密 sudo）。
- 项目目录：`/home/fanhua/projects/girlfriend`。
- Compose 项目名：`girlfriend`，独立网络，独立卷前缀。
- 所有容器设 `mem_limit` 与日志轮转。
- 改 nginx 前先备份并在变更后 `nginx -t`。
- 不映射 MySQL / NapCat 端口到公网。

## 8. 文档约定

- 设计变更必须同步更新 `docs/` 下对应文档。
- 每个阶段报告放在 `docs/PHASE_<n>_REPORT.md`。
- 图表用 Mermaid。
