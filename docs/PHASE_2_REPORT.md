# Phase 2 Completion Report — 基础设施与工程引导

| 项 | 值 |
|---|---|
| 阶段 | Phase 2 |
| 日期 | 2026-11-16 |
| 状态 | **Completed**（等待 APPROVE） |
| 验收口径 | `PROJECT_GIRLFRIEND_ACCEPTANCE.md` Phase 2 九项 |

---

## 1. Status

**Completed**。后端骨架已部署到服务器并可通过公网访问，数据库迁移、健康检查、结构化日志、容器化、nginx 反代全部验证通过。

---

## 2. Implemented Features

| 能力 | 实现 |
|---|---|
| Git 仓库 | `main` 分支，3 次提交，29 个受控文件 |
| Maven 工程 | JDK 25 + Spring Boot 4.1.2，单模块 `girlfriend-server` |
| 统一响应 | `ApiResponse` + `ErrorCode`（11 个错误码）+ `TraceId` |
| 全局异常 | `GlobalExceptionHandler`（业务/校验/404/未知，均不泄露堆栈） |
| 链路追踪 | `TraceIdFilter` 注入 MDC 与 `X-Trace-Id` 响应头 |
| 结构化日志 | ECS JSON 格式（Boot 4 原生 `logging.structured`） |
| 健康检查 | `GET /gf/api/v1/system/health`（含 DB 探活） |
| 数据库迁移 | Flyway，V1 建 15 张表 + V2 种子数据，`success=1` |
| 容器化 | Dockerfile（非 root、JRE 25）+ Compose（内存上限、日志轮转、健康检查） |
| 反向代理 | nginx `location ^~ /gf/` → `127.0.0.1:60001` |
| 部署脚本 | `scripts/deploy.sh`（服务器）+ `scripts/deploy.ps1`（本地一键） |

---

## 3. Changed Files

```
.gitignore
README.md
AGENTS.md
pom.xml                                    (girlfriend-server)
girlfriend-server/src/main/java/moe/fanhua/girlfriend/
├── GirlfriendApplication.java
├── common/api/{ApiResponse,TraceId,ErrorCode}.java
├── common/exception/{BusinessException,GlobalExceptionHandler}.java
├── common/web/TraceIdFilter.java
└── system/SystemController.java
girlfriend-server/src/main/resources/application.yml
girlfriend-server/src/main/resources/db/migration/V1__init_schema.sql
girlfriend-server/src/main/resources/db/migration/V2__seed_defaults.sql
girlfriend-server/src/test/java/.../ErrorCodeTest.java
deployment/{Dockerfile,docker-compose.yml,.env.example}
deployment/nginx/gf.conf
scripts/{deploy.sh,deploy.ps1}
```

---

## 4. Technical Decisions

| ID | 决策 | 理由 |
|---|---|---|
| — | **单模块 Maven**（非多模块） | 2 vCPU、单一产线；包边界已在 ARCHITECTURE 定义，多模块只增加构建复杂度 |
| — | Boot 4 需显式引入 **`spring-boot-flyway`** | Boot 4 把自动配置拆成独立模块，只加 `flyway-core` 不会触发（本次实测踩到） |
| — | 镜像用**预构建 jar**（非多阶段 Maven 构建） | 服务器 2 vCPU，容器内跑 Maven 构建慢且吃内存；本地构建、服务器只打包 |
| — | 容器以 **UID 10001 非 root** 运行 | 最小权限 |
| — | JVM 用 **`MaxRAMPercentage=70` + SerialGC** | 容器内存感知、小堆场景 SerialGC 更省 |
| — | 迁移失败后**重建数据库**而非 repair | V1 部分执行且无业务数据，重建是最干净的路径 |

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | **3 passed / 0 failed / 0 skipped**（ErrorCode 状态码、唯一性、响应封装） |
| 构建 | `mvn package` BUILD SUCCESS |
| 数据库迁移 | V1/V2 均 `success=1`，15 张表 + 种子数据 |
| 健康检查（容器内） | `status=UP`，`database=UP` |
| 健康检查（公网） | `https://services.fanhua.moe/gf/api/v1/system/health` → `UP` |
| IPv6 | 经 `:b` 访问同一接口 → `UP` |
| 回归 | 5 个既有站点：`fanhua.moe` 200 / `blog` 200 / `hub` 200 / `services` 200 / `mail` 301（正常跳转） |

---

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | 本地 Docker CLI 的 `ssh://` 传输不可用 | 只能用 ssh + 远程 compose | 已用脚本规避，不再依赖 |
| 2 | MySQL 容器内存实测 438 MB / 上限 800 MB | 尚有余量 | Phase 4 记忆检索若加重查询需复测 |
| 3 | 磁盘从 19 GB 降至 13 GB（镜像 + 数据） | 需关注 | Phase 8 加镜像清理策略 |
| 4 | 尚无集成测试（Testcontainers 未启用） | 只有 3 个单元测试 | Phase 3 引入，用独立测试库 |
| 5 | `ErrorCode.java` 有 deprecation 警告 | 无功能影响 | Phase 3 清理（查 `-Xlint:deprecation`） |
| 6 | 应用尚未接入认证 | 所有接口裸奔（当前只有健康检查） | Phase 7 统一加 Spring Security |

---

## 7. Security Considerations

- 数据库密码随机生成（24 位），仅存服务器 `.env`（600 权限），未入 Git。
- MySQL 不映射宿主端口；app 只监听 `127.0.0.1:60001`。
- 容器非 root、日志轮转、内存上限均已配置。
- 异常响应不返回堆栈；日志为结构化 JSON，当前无敏感字段。
- 本次 nginx 变更前已备份（`/home/fanhua/backups/nginx-20261116-162925`），`nginx -t` 通过后平滑 reload。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | `main` |
| 提交 | `adc4e6f` docs: add README and AGENTS / `de5f7eb` feat(phase-2) / `8fbf843` docs: initialize |
| 工作区 | 干净（`git status` 无输出） |
| 未跟踪 | 无 |

---

## 9. Acceptance Checklist

- [x] **Maven 工程可以构建** — `mvn package` 成功，产出可执行 jar
- [x] **Spring Boot 可以启动** — 容器内 8.8 秒启动，Tomcat 监听 60001，context-path `/gf`
- [x] **MySQL 可以连接** — 健康检查 `database=UP`，HikariCP 连接池
- [x] **数据库迁移正常** — Flyway V1/V2 `success=1`，15 张表
- [x] **Docker Compose 可以启动** — `docker compose up -d` 两容器均 running，mysql healthy
- [x] **配置文件规范正确** — `.env` + `.env.example`，密钥不入库；`application.yml` 全部走环境变量
- [x] **日志系统正常** — ECS JSON 结构化日志，含 traceId/时间/级别/logger
- [x] **基础异常处理正常** — 全局异常处理器 + 统一错误码 + 业务异常
- [x] **基础测试通过** — 3 tests passed

---

## 10. Next Phase Proposal（Phase 3 — AI 核心）

| # | 任务 |
|---|---|
| 3.1 | `LlmGateway` + OpenAI 兼容 Provider（超时/重试/用量统计） |
| 3.2 | Provider 管理（Key AES-GCM 加密、掩码返回） |
| 3.3 | `PersonaProvider` + 版本 + 校验 |
| 3.4 | `PromptBuilder`（System/Persona/Safety/摘要/记忆/消息） |
| 3.5 | `ConversationEngine`（串行、幂等、上下文窗口、摘要触发） |
| 3.6 | 消息持久化（JPA 实体 + Repository） |
| 3.7 | 情绪六态 + 可关闭 |
| 3.8 | Mock LLM 全链路测试 + 异常分支 |

**需要你提供**：LLM API 的 Base URL、模型名、API Key（OpenAI 兼容）。

> **2026-11-16 已获取并实测**：Base URL `https://api.deepseek.com`，API 模型 id **`deepseek-flash`**（展示名 DeepSeek-V4.1-Flash；注意 `deepseek-v4.1-flash` 不是合法 id）。实测响应 1.57s，usage 132 tokens（含 65 reasoning tokens），上下文窗口 1,048,576，最大输出 393,216，支持图片输入。响应含独立 `reasoning_content` 字段，Phase 3 只落库 `content`，reasoning token 计入用量统计。

---

## 11. Approval Required

**Phase 2 完成。等待 `APPROVE` 进入 Phase 3。**

当前线上状态：`https://services.fanhua.moe/gf/api/v1/system/health` 返回 `UP`。
