# Project Girlfriend — 系统架构设计（ARCHITECTURE）

| 项 | 值 |
|---|---|
| 版本 | 1.0.0 |
| 日期 | 2026-11-16 |
| 阶段 | Phase 1 |
| 状态 | 待审批 |
| 上游 | `docs/PRD.md`、`docs/SRS.md` |

---

## 1. 架构目标与约束

| 约束 | 来源 | 对架构的影响 |
|---|---|---|
| JDK 25 | 用户决策 D1 | Spring Boot 4.x（Framework 7），不兼容的库直接替换 |
| 2 vCPU / 3.8 GB 共享机 | 服务器现状 | 模块化单体，单 JVM；禁重型中间件 |
| 与邮件系统共存 | R1 | 独立 Compose 项目、独立网络、内存硬上限 |
| QQ 接入非官方 | D4 | 网关做成可替换适配器，核心不感知协议 |
| 单用户 | PRD | 无多租户；但数据模型预留 user_id/persona_id |
| 入口 `/gf/` | D5 | `server.servlet.context-path=/gf`，端口 60001 仅本地监听 |
| MySQL 8 | D10 | Docker 托管，独立卷 |

**架构风格：模块化单体（Modular Monolith）**。理由：

- 单机 2 vCPU，微服务的运维成本与内存开销不可接受。
- 业务边界清晰，但调用链短，拆服务没有收益。
- 通过包边界 + 接口隔离保持未来可拆分性。

---

## 2. 技术选型（含理由）

| 层 | 选型 | 版本 | 理由 | 备选与否决原因 |
|---|---|---|---|---|
| 语言 | Java | **25** | 用户硬性要求；LTS | Java 21（被否决） |
| 框架 | **Spring Boot** | **4.1.2** | 面向 Java 25 的主线；BOM 统一管理依赖版本 | 3.5.x 对 JDK 25 支持边界不确定 |
| 构建 | Maven | 3.9.16 | Master Prompt 指定；本机已装 | Gradle（否决：与基线不符） |
| 持久化 | **Spring Data JPA + Hibernate** | Boot BOM 管理 | 与 Boot 4 同源、版本受 BOM 保证；避免 MyBatis-Plus 的 Boot 4 适配风险 | MyBatis-Plus（否决：其 starter 主要面向 Boot 3，Java 25/Boot 4 兼容未知） |
| 迁移 | **Flyway** | Boot BOM 管理 | 版本化 SQL、可回滚、启动即校验 | Liquibase（可行，但 XML 冗长） |
| 数据库 | **MySQL 8** | `mysql:8.4`（Docker） | 用户决策；与 Compose 一致 | MariaDB（否决：需重测兼容） |
| 缓存 | **不启用**（v1） | — | 单用户、QPS 极低；省内存 | Redis（预留，按需） |
| HTTP 客户端 | Spring `RestClient` | Boot BOM | 轻量、支持超时/拦截器 | WebClient（引入 Reactor，过重） |
| 调度 | **Spring `@Scheduled` + 数据库任务表** | Boot BOM | 单实例，无需分布式调度 | Quartz（重）、XXL-Job（需额外服务） |
| 安全 | Spring Security + JWT | Boot BOM | 标准做法 | Session（跨端不便） |
| 文档 | springdoc-openapi | 2.x（适配 Boot 4 的版本，Phase 2 锁定） | 自动生成 OpenAPI 3.1 | 手写（易漂移） |
| 测试 | JUnit 5 + AssertJ + Testcontainers(MySQL) | Boot BOM | 真实 DB 集成测试 | H2（SQL 方言差异大） |
| 前端 | **Astro + Vue 3** | 最新稳定 | Master Prompt 指定；Astro 产出静态资源，Vue 处理交互 | React（否决：与基线不符） |
| 反代 | nginx（宿主已有） | 现有 | 复用，不新增组件 | Caddy（多此一举） |
| 容器 | Docker Compose | 服务器 29.9.2 / v5.6.1 | 已在用 | K8s（资源不够） |
| 协议端 | **NapCat + OneBot 11** | 最新 Release | 用户决策；生态成熟 | Lagrange.Core（备选）、官方 Bot（形态不符） |

### 2.1 关键决策记录（ADR 摘要）

**ADR-001 为什么选 JPA 而不是 MyBatis-Plus**
- 约束是 JDK 25 + Boot 4。MyBatis-Plus 的 starter 长期跟随 Boot 3 线，Boot 4 适配滞后；一旦不兼容就要改持久层。
- JPA/Hibernate 由 Spring Boot BOM 直接管理版本，兼容性风险最低。
- 代价：复杂 SQL 需用 JPQL/Criteria 或 native query。本项目查询以 CRUD + 简单聚合为主，可接受。
- 缓解：复杂检索（记忆召回）用 native SQL 显式编写，性能可控。

**ADR-002 为什么不用 Redis**
- 单用户、每分钟个位数请求；会话锁用 DB 行锁即可。
- 服务器内存紧张，省 100–200 MB 有意义。
- 预留：`CacheProvider` 接口，未来接 Redis 不改业务代码。

**ADR-003 为什么调度不用 Quartz**
- 单实例部署，Quartz 的集群能力用不上，反而增加表和配置复杂度。
- 采用：`scheduled_tasks` 表 + `@Scheduled(fixedDelay=30s)` 扫描到期任务 + 唯一键防重。
- 代价：精度 ±30s，对"问候/提醒"场景足够。

**ADR-004 为什么网关必须独立**
- QQ 接入随时可能失效（协议端更新、封号、政策变化）。
- 核心只依赖 `MessagingGateway` 接口 + 归一化消息模型，替换 NapCat 为 Lagrange/官方 Bot 时不改业务。

---

## 3. 系统架构

```mermaid
flowchart TB
    subgraph Client["用户侧"]
        QQ[QQ 客户端]
    end

    subgraph Edge["接入层"]
        NC["NapCat<br/>(OneBot 11)"]
    end

    subgraph Server["girlfriend-server (single JVM, :60001)"]
        GW["gateway<br/>事件接收 / 消息标准化 / 发送"]
        CONV["conversation<br/>会话编排 / 上下文"]
        PER["persona<br/>人格加载与校验"]
        MEM["memory<br/>候选抽取 / 审核 / 检索"]
        EMO["emotion<br/>六态推理"]
        PRO["proactive<br/>任务调度 / 限额 / 静默"]
        LLM["llm<br/>Provider / PromptBuilder / 用量"]
        ADM["admin<br/>管理 API"]
        SEC["security<br/>认证 / 限流"]
        AUD["audit<br/>操作留痕"]
    end

    subgraph Data["数据层"]
        DB[("MySQL 8<br/>:3306 (internal)")]
    end

    subgraph External["外部服务"]
        API["OpenAI 兼容 LLM API"]
    end

    subgraph Ops["运维"]
        NGX["nginx<br/>services.fanhua.moe/gf/"]
        ADMUI["Astro + Vue<br/>(静态资源)"]
    end

    QQ <-->|私聊消息| NC
    NC <-->|HTTP/WS| GW
    GW --> CONV
    CONV --> PER
    CONV --> MEM
    CONV --> EMO
    CONV --> LLM
    LLM --> API
    PRO --> GW
    PRO --> DB
    ADM --> DB
    ADM --> PER
    ADM --> MEM
    ADM --> PRO
    CONV --> DB
    SEC --> ADM
    AUD --> DB
    ADMUI -->|HTTPS| NGX
    NGX -->|proxy /gf/| Server
    Server --> DB
```

---

## 4. 模块划分

包根：`moe.fanhua.girlfriend`

| 模块 | 职责 | 允许依赖 | 对外接口 |
|---|---|---|---|
| `bootstrap` | 启动、配置装配、Bean 编排 | 全部 | — |
| `common` | 统一响应、异常、工具、时间/JSON | 无（仅 JDK） | — |
| `security` | 认证、授权、限流、CORS | common | `AuthService` |
| `gateway` | OneBot 适配、事件校验、消息标准化、发送、去重 | common, conversation(端口) | `MessagingGateway`（SPI） |
| `conversation` | 会话生命周期、上下文装配、串行控制 | common, persona, memory, llm, emotion | `ConversationService` |
| `persona` | 人格加载/校验/版本 | common | `PersonaProvider` |
| `memory` | 抽取、审核、检索、生命周期 | common, llm | `MemoryService`, `MemoryRetriever` |
| `emotion` | 状态机与推断 | common, llm | `EmotionService` |
| `proactive` | 任务 CRUD、调度、限额、静默、日志 | common, gateway, conversation | `ProactiveScheduler` |
| `llm` | Provider 管理、Prompt 组装、超时重试、用量 | common | `LlmGateway`, `PromptBuilder` |
| `audit` | 审计写入与查询 | common | `AuditRecorder` |
| `admin` | 后台 REST API | 全部（只经服务接口） | REST |

**约束：**

- 模块之间只能依赖对方的**接口**，不得直接访问对方的 Repository。
- `gateway` 不得依赖 `conversation` 的具体实现，只依赖其端口接口。
- 所有跨模块调用经过 `bootstrap` 注入的 Bean。

---

## 5. 关键流程

### 5.1 消息处理时序

```mermaid
sequenceDiagram
    participant QQ as QQ 客户端
    participant NC as NapCat
    participant GW as gateway
    participant CV as conversation
    participant MEM as memory
    participant LLM as llm
    participant DB as MySQL
    participant API as LLM API

    QQ->>NC: 发送消息
    NC->>GW: POST /onebot/event
    GW->>GW: 校验 + 归一化 + 幂等检查
    GW->>CV: handle(InboundMessage)
    CV->>DB: 加载会话/最近消息/摘要
    CV->>MEM: retrieve(query, topK=5)
    MEM-->>CV: 记忆片段
    CV->>LLM: buildPrompt + complete()
    LLM->>API: POST /chat/completions
    API-->>LLM: 文本
    LLM-->>CV: 回复 + usage
    CV->>DB: 保存用户消息 + 助手消息
    CV->>GW: send(reply)
    GW->>NC: OneBot send_msg
    NC->>QQ: 投递
    CV->>MEM: 异步抽取候选
```

### 5.2 请求失败的隔离

```mermaid
flowchart LR
    A[收到消息] --> B{LLM 可用?}
    B -- 是 --> C[正常回复]
    B -- 否 --> D[人格化兜底]
    A --> E{记忆可用?}
    E -- 否 --> C
    E -- 是 --> C
    C --> F[落库]
    D --> F
    F --> G{发送成功?}
    G -- 否 --> H[重试队列]
    G -- 是 --> I[结束]
```

**原则**：记忆、情绪、统计失败只降级，不阻断。

---

## 6. 部署拓扑

```mermaid
flowchart LR
    subgraph Internet
        U[用户]
    end
    subgraph Host["Debian 13 / 2 vCPU / 3.8 GB"]
        NGX["nginx :80/:443<br/>现有 5 站点 + /gf/ location"]
        subgraph Proj["Compose 项目: girlfriend"]
            APP["girlfriend-app<br/>:60001 (127.0.0.1)"]
            DB[("mysql:8.4<br/>:3306 (internal)")]
            CAT["napcat<br/>OneBot 11"]
        end
        MAILU["Mailu (既有 9 容器)"]
    end
    U -->|HTTPS| NGX
    NGX -->|/gf/| APP
    APP --> DB
    CAT <-->|WS/HTTP| APP
    NGX -.->|既有 vhost| MAILU
```

### 6.1 端口与暴露面

| 服务 | 监听 | 暴露 | 说明 |
|---|---|---|---|
| nginx | 0.0.0.0:80/443 | 公网 | 复用现有 |
| girlfriend-app | 127.0.0.1:60001 | 否 | 仅 nginx 反代 |
| mysql | 容器网络内 3306 | 否 | 不映射宿主端口 |
| napcat | 容器网络内 3000/6099 | 否 | WebUI 仅本地，按需临时映射 |

### 6.2 资源预算

| 组件 | 内存上限 | 说明 |
|---|---|---|
| girlfriend-app | 768 MB | `-XX:MaxRAMPercentage=70`（实测常驻约 182 MB） |
| mysql | 800 MB | `innodb_buffer_pool_size=256m`（实测约 438 MB） |
| napcat | 256 MB | Node 进程（Phase 5 加入） |
| 合计上限 | **≈1.8 GB** | 宿主 3.8 GB，Mailu 约 1.2 GB；实测可用余量约 1.5 GB + 2.5 GB swap |

---

## 7. 扩展点（SPI）

| 扩展点 | 接口 | 现有实现 | 未来实现 |
|---|---|---|---|
| 消息接入 | `MessagingGateway` | `MockGateway`、`OneBotGateway` | `OfficialBotGateway`、`LagrangeGateway`（通过 OneBot 协议无需改） |
| LLM 供应商 | `LlmProvider` | `OpenAiCompatibleProvider` | 任意兼容 API |
| 记忆检索 | `MemoryRetriever` | `KeywordTimeDecayRetriever` | `VectorRetriever`（P2） |
| 缓存 | `CacheProvider` | `NoopCacheProvider` | `RedisCacheProvider` |
| 情绪 | `EmotionStrategy` | `HeuristicEmotionStrategy` | LLM 驱动 |

---

## 8. 可观测性

| 维度 | 方案 |
|---|---|
| 日志 | JSON 结构化；字段：traceId、module、event、durationMs；敏感字段脱敏 |
| 指标 | Actuator `/actuator/health`、`/actuator/metrics`；自定义计数器（消息数、LLM 失败数、发送失败数） |
| 追踪 | 每条入站消息生成 traceId，贯穿到发送与落库 |
| 告警 | 健康检查失败、连续 LLM 失败 ≥ 3 → 后台红点（v1 不做外发告警） |

---

## 9. 技术风险与备选

| 风险 | 影响 | 备选 |
|---|---|---|
| Boot 4.1.2 与某库不兼容 | 构建失败 | 换库（不是降 JDK）；Phase 2 首日验证 |
| Testcontainers 在共享机上不可用 | 集成测试受限 | 用独立测试数据库 + Flyway 清理 |
| springdoc 对 Boot 4 适配滞后 | 无 API 文档 | 手写 OpenAPI 静态文件 |
| NapCat 失效 | 主入口不可用 | 切 Lagrange（同 OneBot 协议，零改动） |
| MySQL 内存超预算 | 与邮件系统争抢 | 降 buffer pool、限制连接数 |
