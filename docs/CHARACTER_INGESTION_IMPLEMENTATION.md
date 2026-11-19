# 角色定义接收层实现说明（CHARACTER_INGESTION_IMPLEMENTATION）

| 项 | 值 |
|---|---|
| 阶段 | P0（审计）→ 直接实施（你指示「重构 persona」） |
| 日期 | 2026-11-19 |
| 方式 | 方案 A：**扩展现有 `personas`**，不新建并行 Character 体系 |
| 测试 | Java **160 passed**（新增 15 个用例） |

---

## 1. 数据模型（迁移 `V7__character_definition.sql`）

```text
personas
  + character_type VARCHAR(32)
  + description    VARCHAR(500)

persona_definition_versions
  id, public_id, persona_id, version_number,
  source_format(MARKDOWN/JSON/YAML), raw_content LONGTEXT,
  normalized JSON, content_hash CHAR(64),
  status(PENDING/ACTIVE/ARCHIVED), note, created_at, activated_at
  UNIQUE(persona_id, version_number)
  KEY(persona_id, content_hash)   ← 重复导入识别

persona_definition_sections
  id, version_id, section_key, section_title,
  section_content MEDIUMTEXT, section_order, is_known
```

启动时 `DefinitionBackfillRunner` 把已有 persona 配置回填成 **v1 ACTIVE** 定义（幂等，已存在则跳过）。实测：现有 1 个角色 → 1 个版本、5 个章节。

## 2. 处理管线

```text
Receive  →  POST import（JSON body 或 multipart 文件）
Validate →  DefinitionValidator：空内容 / 1MB 上限 / 格式 / 可解析性
Parse    →  MarkdownDefinitionParser / JsonDefinitionParser / YamlDefinitionParser
Normalize→  DefinitionSections（12 类已知 + 未知归 custom，原文保留）
Version  →  version_number = max+1，状态 PENDING
Persist  →  raw_content + normalized + sections
Expose   →  CharacterDefinitionProvider（只读，本期不改对话行为）
```

**关键约束**：导入**不会**自动生效；只有 `activate` 才写入 `personas.config` 并生效。激活时旧 ACTIVE 自动转 ARCHIVED。

## 3. API

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/personas/{personaPublicId}/definitions/import` | JSON body `{format, content, note}` |
| POST | `/api/v1/personas/{personaPublicId}/definitions/import/upload` | multipart 文件（format 可省略，按扩展名推断） |
| POST | `.../definitions/validate` | 只校验，不改任何数据 |
| GET | `.../definitions` | 版本列表 |
| GET | `.../definitions/current` | 当前生效定义（含原文与章节） |
| GET | `.../definitions/{versionPublicId}` | 指定版本 |
| POST | `.../definitions/{versionPublicId}/activate` | 激活（需鉴权） |

## 4. 字段映射（激活时）

| 章节 | 映射到 `PersonaConfig` |
|---|---|
| identity | `name`（识别「名字：」「姓名：」等） |
| personality | `traits`（按 、，；换行切分） |
| background | `background` |
| communication | `languageStyle` |
| personality_parameters | `replyLength` / `emojiLevel` / `proactiveness`（`key: value`） |
| 其余（interests/appearance/social/values/autonomy/consistency/custom） | **不塞进 config**，保留在 sections 表，由 `CharacterDefinitionProvider` 读取 |

缺失的字段保留原值；合并后若 `PersonaConfig.validate()` 不通过，激活被拒绝并返回具体原因。

## 5. 验收对照（实测）

| ID | 用例 | 结果 |
|---|---|---|
| AC-01 | 导入 Markdown | ✅ 200，5 章节 |
| AC-02 | 导入 JSON | ✅ 200 |
| AC-03 | 导入 YAML | ✅ 200 |
| AC-04 | 空内容 | ✅ 400「角色定义内容为空」 |
| AC-05 | 非法 JSON / 不支持格式 | ✅ 400，含解析错误位置；`PDF → 不支持的格式` |
| AC-06 | 读取原始内容 | ✅ `raw_content` 原样返回 |
| AC-07 | 读取解析结构 | ✅ sections 含 key/title/order/known |
| AC-08 | 重复导入 | ✅ `duplicate=true`，不新建版本 |
| AC-09 | 新版本保留历史 | ✅ v1 ACTIVE + v2 PENDING |
| AC-10 | 查看历史版本 | ✅ 列表按版本号倒序 |
| AC-11 | 激活指定版本 | ✅ v2 → ACTIVE，旧版 ARCHIVED |
| AC-12 | 重启后仍在 | ✅ MySQL 持久化（迁移+回填已验证） |
| AC-13 | 未授权激活 | ✅ 401 |
| AC-14 | 未知章节不丢 | ✅「秘密设定」存为 `custom/known=false` |
| AC-15 | 读取当前定义 | ✅ 返回 ACTIVE 版本 + 章节 |

## 6. 与指南的差异（已按 §2 条款处理）

| 指南 | 实际 | 原因 |
|---|---|---|
| Java 21 | Java **25** / Boot 4.1.2 | 项目硬约束，不降 JDK |
| 新建 Character 实体 | 扩展 `personas` | 避免两套身份数据；管理端已有入口 |
| 三张实体表 | `personas` + 2 张新表 | 现状复用 |
| - | `PUT /personas/{id}` 仍为直接编辑 | 保留兼容；**规范路径是导入 + 激活** |

## 7. 已知限制

1. **PromptBuilder 尚未消费定义章节**：`CharacterDefinitionProvider` 已就绪，但对话仍用 `PersonaConfig`（指南 §12 要求本期不改对话行为）。
2. 上传上限 2MB（Spring multipart）+ 内容上限 1MB（`app.character.max-bytes`）。
3. YAML 顶层必须是映射；顶层数组会被拒绝（明确报错，不静默丢弃）。
4. 激活仅映射 5 类章节，其余章节只存不注入。
5. 前端「角色定义」面板只做了导入/校验/激活/版本列表，未做原文下载与 diff。
