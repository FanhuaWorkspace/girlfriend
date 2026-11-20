# Character Ingestion v1.0 正式验收报告（冻结）

| 项 | 值 |
|---|---|
| 版本 | **v1.0.0（冻结）** |
| 冻结日期 | 2026-11-19 |
| 迁移基线 | `V7__character_definition.sql`、`V8__audit_action_width.sql` |
| 自动化测试 | **170 passed** |
| 线上验收 | 全部通过（含真实消息回归） |
| 后续变更 | 需以 v1.1 形式提出，不得直接改动 v1.0 契约 |

---

## 1. 交付范围

| 层 | 内容 |
|---|---|
| 数据 | `personas` +`character_type`/`description`；`persona_definition_versions`；`persona_definition_sections` |
| 解析 | Markdown（含围栏/缩进代码块识别）、JSON、YAML |
| 服务 | 校验、解析注册表、归一化、版本管理、激活、同步、Provider、回填 |
| 接口 | 导入 / 上传 / 校验 / 列表 / 当前 / 详情 / 激活 / **Prompt 预览** |
| 界面 | 后台「人格 → 角色定义」：导入、校验、版本历史、激活、当前章节展示 |
| 运行时 | `CharacterDefinitionProvider` 已接入 `PromptBuilder`（v1.0 新） |

---

## 2. 边界修复（本版完成）

| 问题 | 修复 | 验证 |
|---|---|---|
| 多个自定义章节塌缩成同一 key | 未知章节 key 改为 `custom:<标题>` | keys：`custom:秘密设定`、`custom:隐藏偏好`、`custom:特殊字符` |
| 围栏代码块内 `#` 被当标题 | 识别 ``` / ~~~ 围栏 | 围栏内标题不再产生章节 |
| **缩进代码块内 `#` 被当标题** | 行首有空格/制表符不判标题 | 缩进块内容并入上一章节 |
| 审计字段溢出打断业务事务 | V8 加宽 + 截断 + 隔离 | 并发激活 `[200,200]` |
| 并发激活可能出现双 ACTIVE | `PESSIMISTIC_WRITE` 行锁 | ACTIVE 数量 = 1 |
| PUT 导致定义与配置漂移 | `DefinitionSyncService` | PUT 后 identity 同步更新 |

---

## 3. 验收矩阵（自动化 + 线上）

### 3.1 自动化（170 个用例，节选）

| 用例 | 断言 |
|---|---|
| `multipleCustomSectionsGetDistinctKeys` | 3 个自定义章节 key 互不相同 |
| `indentedCodeBlockHeadingsAreNotSections` | 缩进 `##` 不产生章节，内容保留 |
| `fencedBlockKeepsContentAndSkipsHeadings` | 围栏内标题不产生章节 |
| `importStoresRawContentVerbatim` | 入库原文与输入**完全相等**，哈希一致 |
| `activatingOlderVersionArchivesNewerOne` | 切回旧版：旧 ACTIVE，新版 ARCHIVED |
| `injectsNonCoreSectionsAndSkipsCoreOnes` | Prompt 含 interests/custom，不含 identity |
| `definitionBlockRespectsBudget` | 超出预算被截断 |
| `activateRejectsIncompleteDefinition` | 字段不完整 → 400 且 current 不变 |

### 3.2 线上实测（2026-11-19）

| 项 | 结果 |
|---|---|
| 原文完整性 | 含列表/围栏/缩进块/全角标点/emoji/`<tag>`/反斜杠 → **逐字符相等**，SHA-256 一致 |
| 章节识别 | `identity`、`interests`、`custom:秘密设定`、`custom:隐藏偏好`、`custom:特殊字符`（围栏与缩进块标题均被排除） |
| custom 唯一性 | 3 个 custom key 全部唯一 |
| 注入预览 | `injected=true`，132 字符；含「摄影」「怕黑」，不含 identity 的「边界测试」 |
| 未授权预览 | 401 |
| 版本切换 | v3 ACTIVE → 切回 v2：v3 ARCHIVED、v2 ACTIVE，注入内容随之变化（新版「钓鱼」不再出现） |
| 还原 | 激活 v1 回填定义 → 角色恢复「小满」，`injected=false`（v1 只有核心章节） |
| 真实消息回归 | `handled=true`，耗时 8.8s，无错误 |

---

## 4. API 契约（冻结）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/personas/{pid}/definitions/import` | JSON `{format,content,note}` |
| POST | `.../import/upload` | multipart 文件（format 可省略） |
| POST | `.../validate` | 只校验 |
| GET | `.../definitions` | 版本列表 |
| GET | `.../current` | 当前生效（原文+章节） |
| GET | `.../definitions/{vid}` | 指定版本 |
| POST | `.../definitions/{vid}/activate` | 激活 |
| GET | `.../definitions/prompt-preview` | **v1.0 新增**：注入块预览 |

状态机（冻结）：`PENDING → ACTIVE → ARCHIVED`；导入不生效，仅激活生效。

---

## 5. 已知限制（保留，不再修）

1. `provider.section("custom")` 为兼容保留"取第一条自定义章节"语义；取全部请用 `unknownSections()` / `sections()`。
2. 注入有字符预算（默认 1200），超出部分**整段跳过**而非截断，可能丢掉靠后的章节。
3. 审计记录 HTTP 方法+路径，**不含内容 diff**。
4. 单一管理员角色，无按角色归属的细粒度授权。
5. YAML 顶层必须是映射；数组形式明确报错。
6. 无"停用定义"操作，只能切到别的版本。
7. 版本列表无 diff / 原文下载界面。
8. 注入内容按定义顺序拼接，未按重要性排序。

---

## 6. 运行时集成说明

`PromptBuilder.definitionBlock(personaPublicId)`：

- 跳过核心章节（identity / personality / background / communication / personality_parameters）——它们已由 `PersonaConfig` 进入 Prompt，避免重复；
- 其余章节拼为 `【角色补充设定】（定义 vN）` 系统消息；
- 受 `app.character.prompt-injection.enabled`（默认 true）与 `max-chars`（默认 1200）控制；
- 无定义 / 已禁用 / 无章节时**不产生任何消息**，行为与接入前完全一致。

---

## 7. 冻结声明

自本报告起，Character Ingestion v1.0 视为**基线冻结**：

- 数据库迁移 V7/V8 不再修改；
- API 契约、状态机、章节 key 规则不再变更；
- 缺陷修复走 v1.0.x 补丁；新增能力走 v1.1，需单独评审；
- 现有 8 项限制保留，作为 v1.1 的输入。
---

## 8. v1.1 变更（2026-11-20，向后兼容）

| 变更 | 说明 |
|---|---|
| 章节标题归一化 | 支持 `1. Identity｜基本身份`、`2.2 人格特征` 等「编号 + 英文｜中文」格式 |
| 多段聚合 | 同一 key 的多个章节（如 2.1/2.2/2.3）合并，而不是后者覆盖前者 |
| 特质抽取 | 优先取列表项冒号前的词（`知性：…` → 知性），散文段落不参与 |
| GUI 保存 | 旧 `PUT` 生成派生版本时，**保留当前定义的补充章节**，不再丢失 Bible 内容 |
| 注入默认预算 | 1200 → **4000** 字符（配置仍可覆盖） |

验收基线（v1.0 契约）不变：状态机、API 路径、章节 key 规则均未修改。