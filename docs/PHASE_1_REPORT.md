# Phase 1 Completion Report — 需求与架构设计

| 项 | 值 |
|---|---|
| 阶段 | Phase 1 |
| 日期 | 2026-11-16 |
| 状态 | **Completed**（等待 APPROVE） |
| 基线 | JDK 25 / Spring Boot 4.1.2 / MySQL 8 (Docker) / NapCat + OneBot 11 / `services.fanhua.moe/gf/` / 端口 60001 |

---

## 1. Status

**Completed**。七份设计文档全部产出，9 项 Phase 1 验收条件全部满足。未写任何业务代码，未进入 Phase 2。

---

## 2. Implemented Features（本阶段交付的是设计，不是功能）

| 交付 | 内容 |
|---|---|
| `docs/PRD.md` | 产品定位、用户场景、8 组功能需求（FR-A~H）、非功能需求、成功指标、范围外 |
| `docs/SRS.md` | 6 个用例（含异常分支）、消息模型、状态机（记忆/情绪/任务）、降级矩阵、幂等规则、验收追溯矩阵 |
| `docs/ARCHITECTURE.md` | 技术选型与 4 条 ADR、模块边界与依赖规则、3 张 Mermaid 图、部署拓扑、资源预算、SPI 扩展点 |
| `docs/DATABASE.md` | 15 张表、ER 图、索引与约束、迁移策略、备份方案、容量估算 |
| `docs/API.md` | 统一响应/错误码/分页、10 组端点、网关回调协议、前端路由 |
| `docs/SECURITY.md` | 资产、STRIDE 威胁模型、认证授权、密钥管理、容器加固、合规伦理、事故响应 |
| `docs/ROADMAP.md` | Phase 2–8 逐阶段任务与验收、依赖关键路径、变更控制、技术债 |

---

## 3. Changed Files

| 文件 | 行数 | 说明 |
|---|---|---|
| `docs/PRD.md` | 322 | 新建 |
| `docs/SRS.md` | 354 | 新建 |
| `docs/ARCHITECTURE.md` | 295 | 新建 |
| `docs/DATABASE.md` | 395 | 新建 |
| `docs/API.md` | 361 | 新建 |
| `docs/SECURITY.md` | 176 | 新建 |
| `docs/ROADMAP.md` | 192 | 新建 |
| `docs/PHASE_0_REPORT.md` | 392 | 更新（决策记录、IPv6、PHP 修复、沙箱结论） |
| 根目录 | — | 新增 `PROJECT_GIRLFRIEND_ACCEPTANCE.md`（用户提供）、`PROJECT_GIRLFRIEND_MASTER_PROMPT.md`（重命名自 `.md.txt`） |

---

## 4. Technical Decisions

| ID | 决策 | 理由 | 风险 |
|---|---|---|---|
| ADR-001 | 持久层用 **Spring Data JPA** 而非 MyBatis-Plus | Boot 4.1.2 BOM 直接管理 Hibernate 版本，兼容风险最低；MyBatis-Plus 的 starter 主要面向 Boot 3 | 复杂查询需写 native SQL |
| ADR-002 | **不启用 Redis** | 单用户、低 QPS；省 100–200 MB 内存 | 未来需缓存时要加抽象（已预留 `CacheProvider`） |
| ADR-003 | 调度用 **Spring `@Scheduled` + DB 任务表**，不用 Quartz | 单实例，Quartz 集群能力无用；`UNIQUE(task_id, scheduled_at)` 即可防重 | 精度 ±30s（对问候/提醒足够） |
| ADR-004 | QQ 网关做成 **SPI + 适配器** | 协议端随时可能失效，核心不得感知协议 | 需维护适配器 |
| ADR-005 | 记忆检索 v1 用 **关键词 + 时间衰减**，不用向量 | 数据量小（< 1 万条），省依赖与成本 | 召回精度有限，已列 P2 升级 |
| ADR-006 | 主键 **BIGINT 自增 + 对外 ULID** | 内部 JOIN 快、外部防枚举 | 多一列 |
| ADR-007 | context-path **`/gf`** + 监听 **60001** 仅本地 | 符合用户指定入口；不新增公网端口 | 需 nginx 配 `location /gf/` |

**Spring Boot 版本**：选用 **4.1.2**（Maven Central 当前最新稳定 GA），面向 JDK 25 的主线；已确认存在 4.1.0/4.1.1/4.1.2 稳定版。

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | N/A（本阶段无代码） |
| 集成测试 | N/A |
| 文档校验 | 7 份文档均存在且非空；Mermaid 语法人工核对 |
| 环境验证 | 沙箱 shell 已恢复（管理员重启 DSH 后），`git/mvn/docker` 在沙箱内可直接调用 |

---

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | **Git 仓库尚未初始化** | 无版本历史 | Phase 2 任务 2.1 |
| 2 | Boot 4.1.2 + JPA + Flyway + springdoc 的兼容性**未实测** | 可能需换依赖 | Phase 2 第一天预验（不降 JDK） |
| 3 | 中文全文检索依赖 MySQL `ngram` 解析器 | 若不可用需退化为 LIKE | Phase 4 实测，已在 DATABASE §3.6 备注 |
| 4 | `fanhua` 不在 `docker` 组；本地 Docker CLI 的 ssh 传输不可用 | 构建需走 `ssh + sudo docker` | Phase 2 决定是否加组（需批准） |
| 5 | 无 staging 环境 | 开发实例与生产共用服务器 | Phase 2 用 60001 + SSH 隧道隔离 |
| 6 | Testcontainers 在共享机可能受限 | 集成测试方案待定 | Phase 2 预验，必要时用独立测试库 |

---

## 7. Security Considerations

- 已定义密钥管理：`.env`（600）、AES-GCM 存 Key、`.gitignore` 白名单制。
- 已定义暴露面：仅 80/443 公网；60001 绑 127.0.0.1；MySQL/NapCat 不映射宿主端口。
- 已定义 SSRF 防护：`llm.baseUrl` 仅允许 https 且禁止内网段。
- 已定义合规边界：非官方接入需明示风险；不逆向协议、不绕过风控、不存 QQ 密码。
- 已给出 Phase 8 安全检查清单 10 项。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | 无（仓库未初始化） |
| 提交 | 无 |
| 工作区 | 2 份根文档 + `docs/` 下 8 个文件，均未纳入版本控制 |

> 建议在 Phase 2 第一件事完成 `git init` + 首次提交，把 Phase 0/1 文档纳入历史。

---

## 9. Acceptance Checklist（对齐 ACCEPTANCE.md Phase 1）

- [x] PRD 完整 — 322 行，含 FR-A~H 共 50 条需求、NFR 10 条、成功指标
- [x] SRS 完整 — 354 行，含 6 个用例、状态机、降级矩阵、追溯矩阵
- [x] 架构图完成 — 3 张 Mermaid：系统架构、消息时序、部署拓扑
- [x] 模块职责明确 — 12 个模块，含依赖规则（只能依赖接口，不得跨模块访问 Repository）
- [x] 数据库 ER 图完成 — Mermaid erDiagram + 15 张表定义 + 索引
- [x] API 文档完成 — 10 组端点、统一响应/错误码、网关回调协议
- [x] 安全规范完成 — 威胁模型、密钥、网络、应用、合规、事故响应、检查清单
- [x] 技术选型有充分理由 — 7 条 ADR，每条含理由与否决备选
- [x] 开发路线图完成 — Phase 2–8 逐项任务与验收、依赖路径、变更控制

---

## 10. Next Phase Proposal（Phase 2）

**目标**：可启动、可连库、可迁移、可被 nginx 访问的骨架。

关键任务（详见 `docs/ROADMAP.md` §2）：

1. `git init` + 首次提交（含 Phase 0/1 文档）
2. Maven 多模块骨架 + Boot 4.1.2 + JDK 25 启动
3. **兼容性预验**：JPA / Flyway / springdoc / 测试栈，任一项不兼容立即替换
4. Flyway 初始迁移 + MySQL 8（Docker）
5. Docker Compose（app + mysql，含 `mem_limit` 与日志轮转）
6. 统一响应/异常/错误码 + 结构化日志 + 健康检查
7. nginx 新增 `location /gf/` → 127.0.0.1:60001
8. 服务器安装 JDK 25 + Maven（或 wrapper）

**预计停止点**：`docker compose up -d` 后 `https://services.fanhua.moe/gf/api/v1/system/health` 返回 `UP`。

**需要你确认的两件事**：
1. 是否允许 Phase 2 修改 nginx 配置（新增 `/gf/` location，会先备份并可 `nginx -t` 校验）。
2. 是否允许把 `fanhua` 加入 `docker` 组（否则构建走 `ssh + sudo docker`）。

---

## 11. Approval Required

**Phase 1 完成。等待明确输入 `APPROVE` 后进入 Phase 2。**

在获得批准前，不会创建工程代码、不会修改 nginx、不会安装服务器依赖。
