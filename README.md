# Project Girlfriend

一个以普通 QQ 好友身份存在、拥有稳定人格与长期记忆、由用户完全掌控的 AI 陪伴系统。

> **接入声明**：QQ 接入基于 NapCat + OneBot 11，属**非官方**方式，存在账号受限风险。
> 本项目不使用逆向私有协议、不绕过登录验证、不窃取凭据。详见 [`docs/SECURITY.md`](docs/SECURITY.md)。

---

## 状态

| 阶段 | 内容 | 状态 |
|---|---|---|
| Phase 0 | 环境与可行性 | ✅ 已完成 |
| Phase 1 | 需求与架构 | ✅ 已完成 |
| Phase 2 | 基础设施与工程引导 | 🚧 进行中 |

---

## 文档

| 文档 | 内容 |
|---|---|
| [PRD](docs/PRD.md) | 产品需求 |
| [SRS](docs/SRS.md) | 软件需求规格 |
| [ARCHITECTURE](docs/ARCHITECTURE.md) | 系统架构与技术选型 |
| [DATABASE](docs/DATABASE.md) | 数据库设计 |
| [API](docs/API.md) | 接口设计 |
| [SECURITY](docs/SECURITY.md) | 安全设计 |
| [ROADMAP](docs/ROADMAP.md) | 开发路线图 |

---

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Java 25 |
| 框架 | Spring Boot 4.1.2 |
| 构建 | Maven 3.9.x |
| 数据库 | MySQL 8.4（Docker） |
| 迁移 | Flyway |
| 前端 | Astro + Vue 3（Phase 7） |
| 部署 | Docker Compose + nginx |
| 消息接入 | NapCat + OneBot 11 |

---

## 本地构建

```bash
# 需要 JDK 25
cd girlfriend-server
mvn -q -DskipTests package
```

## 目录结构

```
.
├── girlfriend-server/     # 后端（Spring Boot）
├── girlfriend-admin/      # 管理后台（Phase 7）
├── deployment/            # Docker Compose、nginx 片段
├── docs/                  # 设计文档
├── scripts/               # 构建/部署/备份脚本
├── AGENTS.md              # 开发约定
└── README.md
```

---

## 运行形态

```
QQ ──▶ NapCat ──▶ girlfriend-app (127.0.0.1:60001, context-path /gf)
                        │
                        └──▶ MySQL 8 (容器内网)

浏览器 ──https://services.fanhua.moe/gf/──▶ nginx ──▶ girlfriend-app
```
