# Project Girlfriend — 数据库设计（DATABASE）

| 项 | 值 |
|---|---|
| 版本 | 1.0.0 |
| 日期 | 2026-11-16 |
| 数据库 | MySQL 8.4（Docker） |
| 迁移工具 | Flyway |
| 字符集 | `utf8mb4` / `utf8mb4_0900_ai_ci` |
| 时区 | 统一 UTC 存储（`DATETIME(3)`），展示层转 Asia/Shanghai |

---

## 1. 设计约定

| 项 | 约定 | 理由 |
|---|---|---|
| 存储引擎 | InnoDB | 事务、行锁、外键 |
| 主键 | `id BIGINT UNSIGNED AUTO_INCREMENT` | 聚簇索引、写入快 |
| 对外标识 | `public_id CHAR(26)`（ULID） | 防止枚举、可排序；仅对 API 暴露 |
| 时间 | `created_at` / `updated_at` `DATETIME(3)` | 毫秒精度；统一 UTC |
| 软删除 | `deleted_at DATETIME(3) NULL` | 仅用于需要审计回溯的表 |
| 布尔 | `TINYINT(1)` | 兼容 JPA `Boolean` |
| 枚举 | `VARCHAR(32)` + CHECK 或应用层校验 | 可读、可演进 |
| JSON | `JSON` 类型 | 存配置快照、元数据 |
| 命名 | 表 `snake_case` 复数；列 `snake_case` | 统一 |
| 外键 | 显式 `FOREIGN KEY`，`ON DELETE` 明确 | 防脏数据 |
| 索引 | 每个外键列必建索引；查询条件列按需 | 避免全表扫 |

**主键策略说明**：内部关联用自增 BIGINT（JOIN 快、体积小）；所有出现在 URL/API 里的资源额外带 `public_id`，避免暴露自增序列。

---

## 2. ER 图

```mermaid
erDiagram
    users ||--o{ conversations : "拥有"
    personas ||--o{ persona_versions : "版本"
    personas ||--o{ conversations : "使用"
    conversations ||--o{ messages : "包含"
    conversations ||--o| conversation_summaries : "摘要"
    conversations ||--o{ memories : "产生"
    users ||--o{ memories : "归属"
    memories ||--o{ memory_relations : "关联"
    conversations ||--o| emotion_states : "情绪"
    users ||--o{ scheduled_tasks : "设置"
    scheduled_tasks ||--o{ scheduled_task_logs : "执行记录"
    llm_providers ||--o{ llm_usage_logs : "用量"
    users ||--o{ audit_logs : "操作"
    system_configs }o--|| system_configs : "键值"

    users {
        bigint id PK
        char(26) public_id UK
        varchar(64) channel
        varchar(128) external_id
        varchar(64) display_name
        datetime created_at
        datetime updated_at
    }
    personas {
        bigint id PK
        char(26) public_id UK
        varchar(64) name
        json config
        int current_version
        boolean enabled
    }
    persona_versions {
        bigint id PK
        bigint persona_id FK
        int version
        json config
        datetime created_at
    }
    conversations {
        bigint id PK
        char(26) public_id UK
        bigint user_id FK
        bigint persona_id FK
        varchar(32) channel
        varchar(32) status
        datetime last_message_at
    }
    messages {
        bigint id PK
        bigint conversation_id FK
        varchar(32) role
        text content
        varchar(128) external_id
        varchar(32) channel
        varchar(32) send_status
        json metadata
        datetime occurred_at
    }
    conversation_summaries {
        bigint id PK
        bigint conversation_id FK
        text summary
        int covered_message_count
        int token_count
    }
    memories {
        bigint id PK
        char(26) public_id UK
        bigint user_id FK
        bigint conversation_id FK
        varchar(32) type
        text content
        decimal importance
        decimal confidence
        varchar(32) status
        boolean enabled
        json source_message_ids
        datetime expires_at
    }
    memory_relations {
        bigint id PK
        bigint from_memory_id FK
        bigint to_memory_id FK
        varchar(32) relation_type
    }
    emotion_states {
        bigint id PK
        bigint conversation_id FK
        varchar(32) emotion
        decimal intensity
        datetime updated_at
    }
    scheduled_tasks {
        bigint id PK
        char(26) public_id UK
        bigint user_id FK
        varchar(32) type
        varchar(64) cron_or_time
        varchar(16) timezone
        text message_template
        boolean enabled
        datetime next_run_at
        datetime last_run_at
    }
    scheduled_task_logs {
        bigint id PK
        bigint task_id FK
        datetime scheduled_at
        varchar(32) status
        text detail
    }
    llm_providers {
        bigint id PK
        char(26) public_id UK
        varchar(64) name
        varchar(255) base_url
        varchar(128) model
        varchar(255) api_key_cipher
        boolean enabled
    }
    llm_usage_logs {
        bigint id PK
        bigint provider_id FK
        bigint conversation_id FK
        int prompt_tokens
        int completion_tokens
        int latency_ms
        varchar(32) status
    }
    system_configs {
        bigint id PK
        varchar(128) config_key UK
        text config_value
        varchar(32) value_type
    }
    audit_logs {
        bigint id PK
        bigint actor_user_id FK
        varchar(64) action
        varchar(64) target_type
        varchar(64) target_id
        json detail
        varchar(32) result
        datetime created_at
    }
```

---

## 3. 表定义

### 3.1 `users`

| 列 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT UNSIGNED | PK, AI | |
| public_id | CHAR(26) | NOT NULL, UK | ULID |
| channel | VARCHAR(64) | NOT NULL | `QQ` |
| external_id | VARCHAR(128) | NOT NULL | QQ 号（最小化存储） |
| display_name | VARCHAR(64) | NULL | 昵称 |
| created_at / updated_at | DATETIME(3) | NOT NULL | |

索引：`UNIQUE(channel, external_id)`；`UNIQUE(public_id)`。

### 3.2 `personas` / `persona_versions`

`personas`：`id, public_id UK, name, config JSON（当前生效快照）, current_version INT, enabled TINYINT, created_at, updated_at`。

`persona_versions`：`id, persona_id FK, version INT, config JSON, change_note VARCHAR(255), created_at`。
索引：`UNIQUE(persona_id, version)`。

> **配置快照**：每次修改写入新版本行，`personas.config` 始终是当前生效值，历史在 versions 表。

### 3.3 `conversations`

| 列 | 类型 | 说明 |
|---|---|---|
| id | BIGINT UNSIGNED PK | |
| public_id | CHAR(26) UK | |
| user_id | BIGINT FK → users | |
| persona_id | BIGINT FK → personas | |
| channel | VARCHAR(32) | `QQ` |
| status | VARCHAR(32) | `ACTIVE` / `ARCHIVED` |
| last_message_at | DATETIME(3) | 排序用 |

索引：`idx_user_last(user_id, last_message_at DESC)`。

### 3.4 `messages`

| 列 | 类型 | 说明 |
|---|---|---|
| id | BIGINT UNSIGNED PK | |
| conversation_id | BIGINT FK | `ON DELETE CASCADE` |
| role | VARCHAR(32) | `USER` / `ASSISTANT` / `SYSTEM` |
| content | TEXT | ≤ 4000 字符（应用层限制） |
| external_id | VARCHAR(128) NULL | 平台消息 ID |
| channel | VARCHAR(32) | |
| send_status | VARCHAR(32) | `PENDING`/`SENT`/`FAILED`/`SKIPPED` |
| metadata | JSON NULL | 模型、token、耗时 |
| occurred_at | DATETIME(3) | 事件时间 |
| created_at | DATETIME(3) | 入库时间 |

索引：
- `UNIQUE(channel, external_id)`（幂等，NULL 不冲突）
- `idx_conv_time(conversation_id, occurred_at DESC)`

### 3.5 `conversation_summaries`

`id, conversation_id FK UK, summary TEXT, covered_message_count INT, token_count INT, created_at, updated_at`。

### 3.6 `memories`

| 列 | 类型 | 说明 |
|---|---|---|
| id | BIGINT UNSIGNED PK | |
| public_id | CHAR(26) UK | |
| user_id | BIGINT FK | |
| conversation_id | BIGINT FK NULL | 来源会话 |
| type | VARCHAR(32) | `PREFERENCE`/`EVENT`/`FACT`/`RELATIONSHIP` |
| content | VARCHAR(1000) | 记忆正文 |
| importance | DECIMAL(3,2) | 0.00–1.00 |
| confidence | DECIMAL(3,2) | 0.00–1.00 |
| status | VARCHAR(32) | `PENDING`/`ACTIVE`/`REJECTED`/`DISABLED`/`DELETED` |
| enabled | TINYINT(1) | 快速过滤 |
| source_message_ids | JSON | 来源消息 |
| is_sensitive | TINYINT(1) | 敏感标记（列名避开 MySQL 保留字 `SENSITIVE`） |
| expires_at | DATETIME(3) NULL | 事件过期 |
| created_at / updated_at | DATETIME(3) | |

索引：
- `idx_user_status_enabled(user_id, status, enabled)`
- `FULLTEXT(content)`（v1 关键词召回，需 `WITH PARSER ngram` 支持中文）

> **中文全文检索**：MySQL 默认分词不支持中文，使用 `ngram` 解析器（`FULLTEXT(content) WITH PARSER ngram`）。若实测不可用，退化为 `LIKE '%kw%'` + 应用层打分（数据量 < 1 万时可接受）。

### 3.7 `memory_relations`

`id, from_memory_id FK, to_memory_id FK, relation_type VARCHAR(32), created_at`。
索引：`UNIQUE(from_memory_id, to_memory_id, relation_type)`；`idx_to(to_memory_id)`。

### 3.8 `emotion_states`

`id, conversation_id FK UK, emotion VARCHAR(32), intensity DECIMAL(3,2), updated_at`。

### 3.9 `scheduled_tasks`

| 列 | 类型 | 说明 |
|---|---|---|
| id | BIGINT UNSIGNED PK | |
| public_id | CHAR(26) UK | |
| user_id | BIGINT FK | |
| type | VARCHAR(32) | `DAILY`/`WEEKLY`/`ONCE`/`FOLLOWUP` |
| cron_expr | VARCHAR(128) NULL | DAILY/WEEKLY 用 |
| run_at | DATETIME(3) NULL | ONCE 用 |
| timezone | VARCHAR(64) | 默认 `Asia/Shanghai` |
| message_template | TEXT | ≤ 500 字 |
| enabled | TINYINT(1) | |
| paused | TINYINT(1) | |
| next_run_at | DATETIME(3) NULL | 调度扫描键 |
| last_run_at | DATETIME(3) NULL | |

索引：`idx_due(enabled, paused, next_run_at)`。

### 3.10 `scheduled_task_logs`

`id, task_id FK, scheduled_at DATETIME(3), status VARCHAR(32)（SENT/FAILED/SKIPPED）, reason VARCHAR(255), message_id BIGINT NULL, created_at`。
索引：`UNIQUE(task_id, scheduled_at)` ← **重复触发防护的核心**。

### 3.11 `llm_providers`

`id, public_id, name, provider_type VARCHAR(32)（OPENAI_COMPATIBLE）, base_url, model, api_key_cipher VARCHAR(512), timeout_ms INT, max_retries INT, enabled, created_at, updated_at`。

> `api_key_cipher`：AES-GCM 加密存储，密钥来自环境变量，不入库。

### 3.12 `llm_usage_logs`

`id, provider_id FK, conversation_id FK NULL, prompt_tokens, completion_tokens, total_tokens（生成列）, latency_ms, status, error_code, created_at`。
索引：`idx_time(created_at)`。

### 3.13 `system_configs`

`id, config_key VARCHAR(128) UK, config_value TEXT, value_type VARCHAR(32), description VARCHAR(255), updated_at`。

初始键：`proactive.daily_limit`、`proactive.quiet_start`、`proactive.quiet_end`、`emotion.enabled`、`memory.auto_candidate`、`llm.default_provider`。

### 3.14 `audit_logs`

`id, actor_user_id FK NULL, action VARCHAR(64), target_type VARCHAR(64), target_id VARCHAR(64), detail JSON, result VARCHAR(32), ip VARCHAR(45), created_at`。
索引：`idx_time(created_at)`、`idx_target(target_type, target_id)`。

---

## 4. 一致性与并发

| 场景 | 策略 |
|---|---|
| 消息去重 | `UNIQUE(channel, external_id)`，冲突即跳过 |
| 主动任务防重 | `UNIQUE(task_id, scheduled_at)` |
| 会话串行 | 事务内 `SELECT ... FOR UPDATE` 锁定会话行 |
| 记忆状态流转 | 乐观锁 `version` 列（memories 增加 `version INT`） |
| 用量统计 | 单条 INSERT，不做聚合表（v1 用查询聚合） |

---

## 5. 迁移策略（Flyway）

```
src/main/resources/db/migration/
├── V1__init_schema.sql
├── V2__seed_system_configs.sql
├── V3__seed_default_persona.sql
└── V4__indexes_and_fulltext.sql
```

规则：
- 已应用的迁移**永不修改**，只追加。
- 破坏性变更（删列/改类型）必须分两次：先加新列并双写，再删旧列。
- 生产环境禁止手工执行 DDL；`flyway` 在应用启动时校验 `checksum`。
- 回滚：v1 采用"向前修复"（forward-only）；备份 + 恢复作为兜底。

---

## 6. 备份与恢复

| 项 | 方案 |
|---|---|
| 频率 | 每日 03:00（cron，容器外脚本） |
| 方式 | `mysqldump --single-transaction --routines` → gzip |
| 保留 | 7 天 |
| 存放 | 宿主 `/home/fanhua/backups/girlfriend/`（不入 Docker 卷，避免卷损坏连带丢失） |
| 恢复 | `scripts/restore.sh <file>`，先在临时库验证再切换 |
| 演练 | Phase 8 必须实测一次恢复 |

---

## 7. 容量估算（v1）

| 表 | 日增 | 年增 | 说明 |
|---|---|---|---|
| messages | ~300 行 | ~11 万行 | 每行 < 2 KB → 约 220 MB/年 |
| memories | ~5 行 | ~1800 行 | 可忽略 |
| llm_usage_logs | ~300 行 | ~11 万行 | 约 30 MB/年 |
| audit_logs | ~20 行 | ~7300 行 | 可忽略 |

结论：**一年内数据量对 19 GB 可用空间无压力**；`messages` 可按年归档（P2）。

---

## 8. 数据安全

| 项 | 措施 |
|---|---|
| API Key | AES-GCM 加密，密钥仅环境变量 |
| QQ 号 | 最小化存储，接口返回脱敏（`2142***009`） |
| 日志 | 不记录完整消息内容（仅长度/hash） |
| 删除 | 记忆删除影响检索；用户可申请全量删除（`DELETE` + 审计） |
| 备份 | 备份文件权限 600，仅 root/fanhua 可读 |
