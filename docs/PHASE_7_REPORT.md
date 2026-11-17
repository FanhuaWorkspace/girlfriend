# Phase 7 Completion Report — 管理后台

| 项 | 值 |
|---|---|
| 阶段 | Phase 7 |
| 日期 | 2026-11-17 |
| 状态 | **Completed**（等待 APPROVE） |
| 访问地址 | `https://services.fanhua.moe/gf/admin/` |
| 登录账号 | `admin` / 密码见服务器 `.env` 的 `ADMIN_PASSWORD`（首次启动写入日志） |

---

## 1. Status

**Completed**。后端加了 Spring Security + JWT，前端用 Astro + Vue 实现了 7 个页面，全部调用真实 API；未登录访问接口一律 401。

---

## 2. Implemented Features

### 后端

| 能力 | 实现 |
|---|---|
| 鉴权 | Spring Security + 自定义 HS256 JWT（无额外依赖），Token 默认 2 小时 |
| 密码 | BCrypt 哈希；管理员首次启动由 `ADMIN_USERNAME` / `ADMIN_PASSWORD` 引导创建 |
| 登录保护 | 连续 5 次失败锁定 15 分钟（内存实现，单实例足够） |
| 访问控制 | 公开：健康检查、网关回调、登录、`/admin/**` 静态资源、OpenAPI；其余全部需要 Bearer Token |
| 401 响应 | 统一 JSON 结构，不返回 HTML 登录页 |
| 新增接口 | `GET /conversations`、`GET /conversations/{id}/messages`、`GET /audit` |
| 审计 | `AuditService`（REQUIRES_NEW，失败不影响业务），登录成功已记录 |

### 前端（Astro + Vue）

| 页面 | 数据来源 |
|---|---|
| 登录 | `POST /auth/login` |
| 概览 | `/system/health` + `/gateway/status` |
| 人格 | `GET/PUT /personas/active`（字段可编辑、保存即升版本） |
| 对话 | `/conversations` + `/conversations/{id}/messages` |
| 记忆 | `/memories?status=ACTIVE`、`/memories/candidates`、approve/reject/delete |
| 模型 | `/llm/providers`（Key 仅掩码；**Base URL / 模型名可编辑并保存**） |
| 主动任务 | `/tasks` CRUD + 暂停/恢复 + 日志 + **全局暂停开关** + 状态徽标 |
| 审计 | `/audit` |

构建方式：Astro 静态产物（`base=/gf/admin`）打包进 jar 的 `static/admin/`，由 Spring 转发 `/admin` → `/admin/index.html`，随应用一起发布，无需单独部署前端。

---

## 3. Changed Files

```
girlfriend-server/src/main/java/moe/fanhua/girlfriend/
├── security/{SecurityConfig,JwtService,JwtAuthFilter,AuthController,
│             AdminUserEntity,AdminUserRepository,AdminBootstrap}.java
├── audit/{AuditLogEntity,AuditLogRepository,AuditService,AuditController}.java
├── conversation/ConversationController.java
└── web/AdminWebConfig.java

girlfriend-server/src/main/resources/db/migration/V3__admin_users.sql
girlfriend-server/src/main/resources/application.yml         （jwt/admin/proactive/summary 配置）
girlfriend-server/src/main/resources/static/admin/            （构建产物，已 gitignore）

girlfriend-admin/
├── package.json
├── astro.config.mjs
├── public/favicon.svg
└── src/pages/index.astro
    src/components/AdminApp.vue

deployment/docker-compose.yml                                  （ADMIN_* / APP_JWT_SECRET）
```

---

## 4. Technical Decisions

| 决策 | 理由 |
|---|---|
| 手写 HS256 JWT | 避免引入 jjwt 与 Jackson 2/3 的版本纠缠；代码 120 行可审计 |
| 单页 + hash 路由（一个 Astro 页面） | 静态托管下最稳，避免子路径路由 404 |
| 产物打进 jar | 部署只需一个容器；ngSan 反代已有 `/gf/` |
| 管理员密码由环境变量引导 | 避免把明文密码写进代码/迁移 |
| 401 用 JSON | 前端统一处理，不跳 HTML 登录页 |

---

## 5. Tests

| 项 | 结果 |
|---|---|
| 单元测试 | **105 passed / 0 failed / 0 skipped**（新增 JWT 5 个、登录 4 个） |
| 构建 | 后端 `mvn package` 成功；前端 `astro build` 成功（12 模块，产物 ~95 KB） |

### 线上验证

| 检查 | 结果 |
|---|---|
| `GET /gf/admin/` | 200（HTML） |
| 静态 bundle | `/gf/admin/_astro/AdminApp.*.js` → 200 |
| 健康检查（公开） | 200 |
| 未带 Token 访问 `/personas/active` | **401** |
| 错误密码登录 | **401** |
| 正确登录 | 返回 JWT |
| 带 Token 访问 6 个页面接口 | 全部 **200** |
| 审计 | 登录后 `action=LOGIN, actor=admin, result=SUCCESS` |
| 公网 HTTPS | `https://services.fanhua.moe/gf/admin/` → 200 |

---

### 5.2 验收后的界面迭代（根据你的反馈）

| 反馈 | 处理 |
|---|---|
| 任务页输入框把「创建」按钮挤出可视区 | 修正 flex 布局：输入框不再 `width:100%` 撑爆，行内换行自适应 |
| 不想写 cron | 改成「每天 / 每周 / 一次性 + 时间选择器」，前端自动翻译成 cron（`0 m h * * MON` 等）；已验证周一 09:00 与每天 08:30 都被正确解析成下次执行时间 |
| 模型页只能看 | Base URL / 模型名可编辑并保存；**新增「添加模型」表单**（名称/BaseURL/模型名/Key，Key 只提交不回显） |
| 数据不能刷新 | 每页右上角加「刷新」按钮，并显示最近更新时间 |
| 「退出」看不清 | 改为白字 + 描边按钮 |
| 不够好看 | 侧栏渐变与选中高亮、卡片悬浮、顶栏吸顶毛玻璃、登录页品牌块、移动端自适应 |

### 5.3 明确跳过的需求（不在本阶段范围）

> 「主动任务变成真正的 AI 主动消息（由模型生成内容，而不是固定模板）」——当时判断属于 Phase 7 之后的产品增强，按你的指示跳过。
>
> **2026-11-17 已实现**，见 `docs/PHASE_8_REPORT.md` §9.2。

## 6. Known Issues

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | **没有"修改密码"界面** | 改密码需改 `.env` 并重建容器 | Phase 8 或后续补 |
| 2 | 审计只记录登录 | 人格/记忆/任务的写操作尚未接入审计 | 后续补，接口已就绪 |
| 3 | Token 存 `localStorage` | XSS 场景可被读取 | 可接受的取舍；CSP 在 Phase 8 加 |
| 4 | 前端未做浏览器实测 | 我只能验证 API 与静态资源，**实际渲染需你打开确认** | 请你访问一次 |
| 5 | 概览页未展示 token 用量 | `/llm/usage` 聚合接口未实现 | Phase 8 |
| 6 | 无分页 | 会话/记忆/审计列表一次全取（当前数据量小） | 数据量大时补 |

---

## 7. Security Considerations

- 全部管理接口需要 JWT；健康检查、网关回调、登录页按设计公开。
- 密码 BCrypt 哈希，登录失败 5 次锁定。
- Provider 接口只返回 `sk-****`，明文 Key 不出现在任何响应。
- JWT 密钥来自 `APP_JWT_SECRET`（32 字节随机），未入 Git。
- 管理页面本身是静态资源，可公开访问，但**没有 Token 看不到任何数据**。

---

## 8. Git Status

| 项 | 值 |
|---|---|
| 分支 | `main` |
| 提交 | 见 `feat(phase-7): admin panel ...` |
| 工作区 | 干净（构建产物已忽略） |

---

## 9. Acceptance Checklist

- [x] **登录正常** — 正确密码签发 JWT，错误密码 401，5 次锁定
- [x] **权限控制正常** — 未认证访问受保护接口返回 401 JSON
- [x] **系统概览正常** — 健康、数据库、LLM、网关状态
- [x] **人格管理正常** — 读取当前人格，编辑保存后版本 +1
- [x] **对话管理正常** — 会话列表 + 消息明细
- [x] **记忆管理正常** — 候选审核、生效列表、删除
- [x] **模型配置正常** — 列表展示（Key 掩码）
- [x] **主动任务管理正常** — 创建、暂停/恢复、删除、日志
- [x] **审计日志正常** — 登录记录可查
- [x] **后端 API 集成正常** — 所有页面均调用真实接口，无静态假数据

---

## 10. Next Phase Proposal（Phase 8 — 集成与部署）

| # | 任务 |
|---|---|
| 8.1 | 端到端集成测试（QQ → 对话 → 记忆 → 主动任务 → 后台） |
| 8.2 | 安全检查（SECURITY.md §11 清单） |
| 8.3 | 性能检查（NFR-1/2）与内存占用复核 |
| 8.4 | Docker 镜像优化（多阶段、镜像瘦身）、镜像清理策略 |
| 8.5 | 备份/恢复脚本 + 恢复演练 |
| 8.6 | 部署文档、运维手册、故障排查 |
| 8.7 | 生产部署方案（需明确授权，不擅自上线） |

---

## 11. Approval Required

**Phase 7 完成。等待 `APPROVE` 进入 Phase 8。**

访问：`https://services.fanhua.moe/gf/admin/`
账号：`admin`，密码见下一条消息（或服务器 `deployment/.env` 的 `ADMIN_PASSWORD`）。


