# Character Framework 总计划（A + B + C）

| 项 | 值 |
|---|---|
| 版本 | Plan v1.0 |
| 日期 | 2026-11-22 |
| 范围 | C 规范框架化 → A 代码框架化 → B 角色体系框架化 |
| 约束 | 文件访问仅限项目目录；构建只调用已安装工具链；可部署云端 |
| 基线 | Character Ingestion v1.1（标签 `v1.1-character-ingestion`） |

---

## 1. 结论

三者**必须按 C → A → B 叠加**，不能并行：

- 没有 C 的规范，A 会变成"把硬编码换个地方硬编码"；
- 没有 A 的 schema 驱动，B 的角色包（manifest）无处校验；
- B 会改数据模型，必须在 A 稳定后做，否则迁移两次。

---

## 2. 现状：硬编码清单（要抽取的对象）

| 位置 | 硬编码 |
|---|---|
| `persona/definition/DefinitionSections.java` | 12 个 known key、60+ 中文别名 |
| `persona/definition/DefinitionNormalizer.java` | switch 决定字段映射、traits 切分规则 |
| `llm/PromptBuilder.java` | `CORE_KEYS` 决定不注入；预算"整段放不下即停" |
| `persona/definition/ConfigDefinitionBuilder.java` | 从 config 反推章节（第三套映射） |
| `persona/definition/CharacterDefinitionController.java` | 固定 8 端点，UI 手工对齐 |

---

## 3. 目标架构

```mermaid
flowchart TB
  subgraph C[规范层]
    SPEC[CHARACTER_FRAMEWORK_SPEC.md]
    YAML[character-schema.yaml]
  end
  subgraph A[代码层]
    REG[SectionSchemaRegistry]
    MAP[SectionMapper SPI]
    POL[PromptSectionPolicy]
    PROVIDER[CharacterDefinitionProvider]
    API[Schema API /framework/schema]
  end
  subgraph B[角色体系层]
    PACK[Character Pack manifest]
    MULTI[多角色]
  end
  SPEC --> YAML --> REG
  REG --> MAP --> PROVIDER
  REG --> POL --> PROVIDER
  REG --> API
  PACK --> REG
  MULTI --> PACK
```

---

## 4. 分阶段

### P0 — 基线冻结与回滚点（0.5 天）

- 打标签 `pre-framework-v2`；
- 记录陈思宁当前 `prompt-preview`（2899 字符）作为"改造前后必须字节级一致"的基准；
- 备份数据库（复用 `~/backups/character-migration`）。

**验收**：基准文件入库 `docs/baselines/chen-sining-preview.txt`。

### P1 — C 规范（1 天）

产出：

- `docs/CHARACTER_FRAMEWORK_SPEC.md`：schema DSL、映射语义、注入策略、冲突规则、版本兼容；
- `character-schema.yaml` v2：章节类型、别名、基数、映射目标、注入策略、预算权重；
- `docs/CHARACTER_FRAMEWORK_PLAN.md`（本文件）。

**验收**：schema 能表达现有 12 类章节 + Bible 的 60 个别名，且与 v1.1 行为等价。

### P2 — A 代码：schema 注册表与策略（2 天）

- `SectionSchemaRegistry`：加载并校验 YAML，替代 `KNOWN` / `ALIASES` 查询；
- `PromptSectionPolicy`：替代 `CORE_KEYS`，支持 `core / supplement / never` + 权重；
- 解析器通过 registry 解析标题（保留静态回落，避免破坏旧测试）；
- `GET /api/v1/character-framework/schema` 暴露给前端。

**验收**：174 个既有测试全绿；陈思宁 preview **字节级不变**。

### P3 — A 代码：映射引擎（2 天）

- `SectionMapper` SPI：`identity→name`、`personality→traits`、`personality_parameters→enums` 等改为声明式规则；
- `DefinitionNormalizer` 退化为"调用映射引擎"；
- `ConfigDefinitionBuilder` 复用同一套规则（消除第三套映射）。

**验收**：Bible 映射结果与 v1.1 完全一致（traits 8 项、background 文本一致）。

### P4 — A 代码：Admin UI 由 schema 渲染（1.5 天）

- 前端拉 `/framework/schema`，动态渲染当前章节标签、格式选项、必填提示；
- 定义面板增加"章节统计"（known / custom / 未映射）；
- 删除所有写死的中文章节名。

**验收**：后台页面在 schema 变化时无需改前端代码即可反映。

### P5 — B 角色体系：角色包（2 天）

- `CharacterPack` = `manifest.yaml`（name、version、schema 版本、默认参数）+ `bible.md`；
- 导入接口：`POST /api/v1/character-packs/import`（校验 schema 版本、生成定义版本）；
- 命令行脚本 `scripts/import-character-pack.ps1`。

**验收**：用陈思宁 Bible 打一个 pack，导入到测试角色成功，preview 一致。

### P6 — B 多角色（2 天）

- `personas` 已支持多行（当前 2 行），补"角色切换"接口与"每用户绑定角色"配置；
- 会话按 `persona_id` 隔离已具备，补管理端切换 UI；
- 约束：同一时刻仍只允许一个 `enabled=1`（v1 语义），多角色通过"切换"而非"并存"。

**验收**：切换后新会话归属新角色，旧会话仍属旧角色。

### P7 — 测试与冻结（1.5 天）

- 契约测试：schema 版本、映射、注入策略、API 结构；
- 线上验收：Bible preview 一致、真实消息、重启持久化；
- 打标签 `v2.0-character-framework`，出 `CHARACTER_FRAMEWORK_ACCEPTANCE.md`。

---

## 5. 兼容与回滚

| 风险 | 处理 |
|---|---|
| schema 解析失败导致启动失败 | 加载失败回落内置默认 schema，并 `WARN` |
| 注入内容变化 | P2/P3 均以"preview 字节级一致"为门禁 |
| 多角色改动数据模型 | B 只加列/加表，不删不改旧列；迁移 V9 |
| 回滚 | 标签 `pre-framework-v2` + 迁移前备份 |

---

## 6. 工作量与顺序

| 阶段 | 天数 | 依赖 |
|---|---|---|
| P0 基线 | 0.5 | — |
| P1 规范 | 1 | P0 |
| P2 注册表 | 2 | P1 |
| P3 映射 | 2 | P2 |
| P4 UI | 1.5 | P2 |
| P5 角色包 | 2 | P3 |
| P6 多角色 | 2 | P5 |
| P7 冻结 | 1.5 | 全部 |

合计约 **12.5 天**（按每次会话推进 1–2 个阶段计）。

---

## 7. 明确不做

- 不做角色市场/远程仓库；
- 不做多租户权限；
- 不改变 v1 状态机（PENDING → ACTIVE → ARCHIVED）；
- 不删除任何历史会话与版本。
---

## 8. 执行进度

| 阶段 | 状态 | 产出 |
|---|---|---|
| P0 基线 | ✅ | preview 基线 2899 字符（sha256 `dbc4193a…`），部署前后**字节级一致** |
| P1 规范 | ✅ | `CHARACTER_FRAMEWORK_SPEC.md` + `character-schema.yaml`（v2，12 章节） |
| P2 注册表 | ✅ | `SectionSchemaRegistry` / `CharacterSchemaLoader` / `/api/v1/character-framework/schema`；Prompt 注入策略改由 schema 决定 |
| P3 映射引擎 | ✅ | `SectionMapper` 取代 `DefinitionNormalizer`；映射规则来自 schema；preview 仍 2899 且字节一致 |
| P4 UI 渲染 | ✅ | 后台拉 `/character-framework/schema`，章节标签/统计由 schema 驱动 |
| P5 角色包 | ✅ | manifest+bible 导入、按名复用、幂等去重、CLI 脚本 |
| P6 多角色（方案 X） | ✅ | `GET /personas` + `POST /personas/{id}/activate`，行锁保证唯一活动角色；后台切换卡片 |
| P7 冻结 | ✅ | `CHARACTER_FRAMEWORK_ACCEPTANCE.md`，标签 `v2.0-character-framework` |

测试：**188 passed**（schema 5 + mapper 6 + pack 6 + persona 切换 3）。