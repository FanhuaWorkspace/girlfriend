# CHARACTER_INGESTION_AUDIT.md

| 项 | 值 |
|---|---|
| 阶段 | P0 — Repository Audit（只读，未改任何业务代码） |
| 日期 | 2026-11-19 |
| 依据 | `CHARACTER_INGESTION_GUIDE.md.txt` v1.0.0 |
| 审计对象 | `girlfriend-server`（Java / Spring Boot）、`girlfriend-admin`（Astro + Vue）、`deployment/` |
| 结论 | **可复用现有 `personas` 体系扩展实现**，不建议另建一套 Character 实体 |

---

## 1. 结论摘要

1. 项目**已有一套角色定义系统**（`personas` + `persona_versions` + 管理端「人格」页 + Prompt 注入），与本任务高度重叠。按指南 §2「优先复用现有模型」的要求，应**扩展而非新建**。
2. 现有实现缺少指南要求的四件事：**原始内容留存**、**章节化结构**、**内容哈希**、**"待审核 → 激活"的版本状态机**（当前 PUT 直接生效）。
3. 指南假设 **Java 21**，实际项目是 **Java 25**（Boot 4.1.2）。按指南 §2 的冲突处理条款，以现有代码为准，差异已在本文记录。

---

## 2. 现状盘点（基于实际代码）

### 2.1 技术栈

| 项 | 实际值 | 证据 |
|---|---|---|
| Java | **25**（Zulu 25 / 服务器 openjdk-25） | `pom.xml`、`deployment/Dockerfile` |
| Spring Boot | **4.1.2** | `pom.xml` parent |
| 数据库 | MySQL 8.4（Docker，容器内网） | `deployment/docker-compose.yml` |
| 迁移 | **Flyway V1–V6** | `src/main/resources/db/migration/` |
| ORM | Spring Data JPA / Hibernate 7 | `spring-boot-starter-data-jpa` |
| JSON | Jackson 3（`tools.jackson`），封装在 `common/json/JsonCodec` | `JsonCodec.java` |
| OpenAPI | springdoc（`/v3/api-docs` 已开启） | `pom.xml` |
| 测试 | JUnit 5 + Mockito，**27 个测试类 / 145 用例** | `src/test/**` |

### 2.2 现有角色定义实现

**数据表（V1 迁移）**

```sql
personas(id, public_id, name, config JSON, current_version, enabled, created_at, updated_at)
persona_versions(id, persona_id, version, config JSON, change_note, created_at)
  UNIQUE(persona_id, version); FK → personas ON DELETE CASCADE
```

**Java 类（`moe.fanhua.girlfriend.persona`）**

| 类 | 职责 |
|---|---|
| `PersonaEntity` | 当前角色的配置快照（`config` 为 JSON 文本） |
| `PersonaVersionEntity` | 历史版本（同样存 JSON） |
| `PersonaConfig` | 强类型配置：`name / background / traits / languageStyle / catchphrases / replyLength / emojiLevel / proactiveness / boundaries` |
| `PersonaService` | `active()` / `activeEntity()` / `get()` / `update()` / `rollback()` / `versions()` |
| `PersonaController` | `GET /api/v1/personas/active`、`GET /{publicId}`、`PUT /{publicId}`、`GET /{publicId}/versions`、`POST /{publicId}/rollback/{version}` |

**读取路径**：`ConversationService` → `PromptBuilder.build(PromptInput)` → 直接读 `PersonaConfig` 字段拼 System Prompt，**没有 provider 抽象**。

**管理端**：`girlfriend-admin` 的「人格」页直接编辑 `PersonaConfig` 的字段并 `PUT`。

### 2.3 其他相关设施

| 能力 | 现状 |
|---|---|
| 配置管理 | `.env`（密钥）+ `system_configs` 表（`SystemConfigService`，白名单键） |
| API 规范 | 统一 `/api/v1/**`、对外 `public_id`（26 位）、`ApiResponse{code,message,data,traceId}`、异常走 `BusinessException` + `GlobalExceptionHandler` |
| 鉴权 | 管理端 JWT（`JwtAuthFilter`），写操作由 `AuditInterceptor` 记录 |
| **文件上传** | **不支持**：无 `spring.servlet.multipart` 配置，全仓库 `MultipartFile` 出现 **0 次** |
| YAML 解析 | 无显式依赖；Spring 自身解析 yml 用 snakeyaml（传递依赖，未直接使用） |
| 角色与记忆隔离 | **已满足**：记忆在 `memories` / `memory_*`，角色在 `personas`，互不依赖 |

---

## 3. 与指南的差异（逐条）

| # | 指南要求 | 实际 | 影响 |
|---|---|---|---|
| D1 | 保留 Java 21 体系 | 实际 Java **25** | 以代码为准；无需降级（项目硬约束：不降 JDK） |
| D2 | 新建 `Character` / `CharacterDefinitionVersion` / `CharacterDefinitionSection` | 已有 `personas` / `persona_versions`，无章节表 | **架构冲突**，需在 P1 定方案 |
| D3 | 保存原始文件内容 + `source_format` + `content_hash` | 只有解析后的 JSON，**无原文、无哈希** | 无法满足 AC-06 / AC-08 |
| D4 | 章节化（identity/personality/... 12 类，未知章节保留） | 只有 9 个固定字段，无法表达新章节 | 无法满足 AC-07 / AC-14 |
| D5 | 新版本「待审核」，不得自动替换生效版本 | `PUT` 直接更新 `personas.config` 并 `current_version+1`（立即生效），仅有 `rollback` | 与 §7 冲突，需加状态机 |
| D6 | 预留 `CharacterDefinitionProvider` 等 6 个服务 | 无 provider；`PromptBuilder` 直读 `PersonaConfig` | 需新增读取抽象 |
| D7 | 支持 Markdown / JSON / YAML 输入 | 仅管理端表单编辑，无文件导入 | 需新增解析与上传 |

---

## 4. 差距矩阵（指南 §4–§11）

| 章节 | 要求 | 现状 | 差距 |
|---|---|---|---|
| §4.1 | md/json/yaml + 保留原文 | 仅表单 | 🔴 需新建 |
| §4.2 | Receive→Validate→Parse→Normalize→Version→Persist→Expose | 仅 Update | 🔴 需新建管线 |
| §5 | 三个实体 | 两个实体（无 section） | 🟡 扩展 |
| §6 | 12 类章节 + 未知保留 | 9 固定字段 | 🔴 需新建 section 存储 |
| §7 | 版本 + 待审核 + 激活 + 哈希 | 版本有、待审核无、哈希无 | 🟡 部分 |
| §8 | 6 个 API | 5 个既有 API（语义不同） | 🟡 部分 |
| §9 | Provider 抽象 | 无 | 🔴 需新建 |
| §10 | 持久化、重启不丢、与记忆隔离 | 持久化 ✓ 隔离 ✓ | 🟢 已满足 |
| §11 | 格式/大小/异常/重复/事务/越权 | 部分（事务 ✓、鉴权 ✓，其余缺） | 🟡 部分 |

---

## 5. 验收项预评估（AC-01 ~ AC-15）

| ID | 需求 | 复用现有 | 需新建 |
|---|---|---|---|
| AC-01/02/03 | 导入 md/json/yaml | — | 全部 |
| AC-04/05 | 空文件、非法格式报错 | — | 全部 |
| AC-06 | 读取原始内容一致 | — | 需存 raw_content |
| AC-07 | 读取解析结构 | 部分（PersonaConfig） | 章节结构 |
| AC-08 | 重复导入可识别 | — | 需 content_hash |
| AC-09/10 | 新版本 + 历史可读 | ✅ 已有 `persona_versions` | 状态字段 |
| AC-11 | 激活指定版本 | ✅ `rollback` 语义相近 | 需改为显式 activate |
| AC-12 | 重启后仍存在 | ✅ MySQL 持久化 | — |
| AC-13 | 未授权激活被拒 | ✅ 现有 JWT 鉴权 | 端点接入即可 |
| AC-14 | 未知章节不丢失 | — | 章节表 + raw |
| AC-15 | 读取当前生效定义 | ✅ `GET /personas/active` | 需返回版本与章节 |

**预估**：15 项中 5 项可复用，10 项需新建或改造。

---

## 6. 建议方案（供 P1 讨论）

### 方案 A（推荐）：扩展 `personas`

| 指南实体 | 映射到 | 处理 |
|---|---|---|
| `Character` | `personas` | 复用；补 `character_type`、`description` 两列 |
| `CharacterDefinitionVersion` | 新表 `persona_definition_versions` | 存 `raw_content / source_format / content_hash / status(PENDING/ACTIVE/ARCHIVED) / parsed JSON` |
| `CharacterDefinitionSection` | 新表 `persona_definition_sections` | `section_key / section_title / section_content / section_order` |
| 现有 `persona_versions` | 保留 | 继续作为"运行时生效快照"，由 activate 时写入 |

优点：不产生第二套身份数据；管理端「人格」页可平滑迁移；符合指南 §2「优先复用」。
缺点：表数量增加 2 张；`personas.config` 与 definition 需保持同步（由 `activate` 统一写入，避免双写）。

### 方案 B（不推荐）：新建 `characters` 全套

与 `personas` 并行 → 两套角色定义、管理端两处入口、Prompt 取哪个不明确。违背"不重复实现"原则。

---

## 7. 风险

| 风险 | 说明 | 缓解 |
|---|---|---|
| 双写不一致 | `personas.config` 与 definition 版本可能分叉 | 只允许 `activate` 写入 config，禁止直接 PUT（或 PUT 转为"生成待审核版本"） |
| 解析器引入新依赖 | YAML 需 snakeyaml（当前仅传递依赖） | P1 显式声明 `org.yaml:snakeyaml`（Boot 已管理版本，体积小） |
| Markdown 结构歧义 | 标题层级不规范导致章节识别失败 | 识别失败的整段归入 `custom`，原文始终保留 |
| 上传面 | 新增 multipart 增大攻击面 | 限制 1MB、仅文本类 MIME、内容不执行、鉴权 + 审计 |
| 迁移 | 现有 persona 数据需回填为"v1 definition" | V7 迁移中只加表，回填由一次性启动任务完成 |

---

## 8. P1 交付计划（需你确认后开工）

1. 定稿数据模型与迁移 `V7__character_definition.sql`（只加表 + 两张表加列）。
2. 定义 6 个服务的接口边界（Parser / Validator / Normalizer / DefinitionService / VersionService / Provider）。
3. API 设计：`/api/v1/characters/{characterId}/definitions/**`（characterId 用 `personas.public_id`）。
4. 明确"导入即待审核、激活才生效"的流程，以及与现有 `PUT /personas/{id}` 的关系（建议：PUT 改为生成待审核版本，避免绕过）。

### 需要你拍板的三个问题

1. **是否按方案 A 扩展 `personas`**（而不是新建 Character 表）？
2. **现有 `PUT /api/v1/personas/{id}` 是否改为"生成待审核版本"**（不再立即生效）？改了之后后台「人格」页保存会变成"提交审核"，需要同时加激活按钮。
3. **导入通道**：`multipart/form-data` 文件上传 + 同时支持 JSON body 直接提交原文？还是只做其中一种？

---

## 9. 结论

- P0 完成，**未修改任何业务代码**，仅产出本审计。
- 核心判断：这是**对现有 persona 体系的增强**，不是从零建角色系统。
- 等待你确认 §8 的三个问题后进入 P1（架构设计）。
