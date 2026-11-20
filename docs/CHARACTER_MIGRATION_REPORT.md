# 小满退役与陈思宁迁移 · 执行报告（CHARACTER_MIGRATION_REPORT）

| 项 | 值 |
|---|---|
| 日期 | 2026-11-20 |
| 结果 | **陈思宁为唯一活动角色；小满已退役且历史完整保留** |
| 阶段 | P0 审计 → P1 备份 → P2 迁移 → P3 退役 → P4 验收 |
| 数据删除 | **无**（未删除任何角色、定义、会话或消息） |
| 迁移前备份 | `girlfriend-20261119-190119.sql.gz`（sha256 `96a548c6…`） |
| 迁移后备份 | `post-migration-20261120-195505.sql.gz`（sha256 `2a76c207…`，已恢复到临时库校验） |

---

## 1. 最终状态

| 对象 | 状态 |
|---|---|
| 陈思宁（persona id=2） | `enabled=1`，**唯一活动角色** |
| 陈思宁定义 | **v4，MARKDOWN，ACTIVE**，39 章节，原文与 `bible.txt` **逐字符相等**；补充章节注入 Prompt 2899 字符 |
| 小满（persona id=1） | `enabled=0`（退役），定义 v1 `ARCHIVED`，16 个配置版本保留 |
| 历史会话 | 2 条（均属小满）+ 消息 10 条，**完整保留**，未转给陈思宁 |
| 记忆 | `memory_records` 未动，未迁移 |
| 共享资源 | users / system_configs / audit_logs / llm_providers 未动 |

---

## 2. 时间线

| 时间 | 事件 |
|---|---|
| 11-19 18:53 | P0 审计完成，未改数据 |
| 11-19 19:01 | P1 备份（全库 + 角色快照，sha256 记录） |
| 11-19 ~ 11-20 | 解析器扩展（Bible 的「编号 + 英文｜中文」标题）、traits 抽取修正 |
| 11-20 11:43 | 陈思宁导入 Bible，激活 |
| 11-20 11:45 | **你通过后台保存（PUT）触发 api update** → 发现 Bible 定义被 JSON 同步版本顶替 |
| 11-20 19:45 | P3：小满 `enabled=0`、定义 ARCHIVED |
| 11-20 19:46 | 修正：陈思宁 `enabled=1`（此前两个都停用，已立即修复） |
| 11-20 19:52 | 修复 GUI 保存丢章节的 bug 并部署；复测通过 |
| 11-20 19:53 | Bible v4 重新设为 ACTIVE |
| 11-20 19:54 | 重启验证：角色、定义、Prompt 预览、真实消息全部正常 |
| 11-20 19:55 | 迁移后备份 + 恢复校验 |

---

## 3. P1 备份记录

| 文件 | 大小 | sha256 |
|---|---|---|
| `~/backups/girlfriend/girlfriend-20261119-190119.sql.gz` | 12K | `96a548c658ad795ae2fa8a25375e5015dd16ef52274ab22d7ea9fb9f4db9b5bb` |
| `~/backups/character-migration/persona-data-20261119-190119.sql` | 67 行 | `c08341fb8ce0c25291aec1b2bdd8f47910c8b308f097858db13a8871697662b0` |
| `~/backups/character-migration/post-migration-20261120-195505.sql.gz` | 25K | `2a76c2075eb11388f88d1d55174b2555a94633a87f63d6aaef1538d2a01211ca` |

**恢复校验**：把迁移后备份导入临时库 `tmp_verify`，读出 `personas=2 / definitions=4 / conversations=3 / messages=12`，校验后删除临时库 → 备份**可用**。

---

## 4. P2 迁移细节

### 4.1 角色创建

新增 `personas` 行（id=2，public_id `01JGFCHENSINING00000000000`），初始配置仅为合法占位，随后被 Bible 激活覆盖。

### 4.2 Bible 导入结果

| 指标 | 值 |
|---|---|
| 原文长度 | 5398 字符，与文件逐字符相等 |
| 章节总数 | 39 |
| 已识别章节 | 34 |
| 自定义章节（保留） | 5：`CHARACTER BIBLE`、标题块、`知识与真实性`、`核心定义`、`设定边界` |
| 已知分类分布 | identity 2 / background 3 / personality 3 / parameters 6 / interests 6 / appearance 6 / communication 4 / values 1 / autonomy 2 / consistency 1 |

### 4.3 配置映射

```
name          陈思宁
traits        知性、温和、敏感、理性、细腻、独立、好奇、内敛
background    国籍/城市/学校/学院/学习方向（南京、东南大学医学院）
languageStyle 表达风格 + 语言习惯 + 对话行为
```

### 4.4 Prompt 注入

`prompt-preview` = **2899 字符**，覆盖 interests（精神医学）、appearance（眼睛）、values（价值观）、autonomy（自主）、custom（知识与真实性、设定边界）；**不含文档元数据，不含小满**。

---

## 5. P3 退役细节

| 操作 | 结果 |
|---|---|
| `personas.id=1 enabled=0` | 小满不再被 `activeEntity()` 选中 |
| 小满定义 v1 → `ARCHIVED` | 不再参与 Provider → Prompt |
| 会话/消息 | 未改动；`persona_id` 仍指向小满，历史归属清晰 |
| 记忆 | 未读取、未迁移 |

`SELECT COUNT(*) FROM personas WHERE enabled=1` = **1**。

---

## 6. 事故与修复（你发现的 bug）

### 现象

在后台「人格」页点保存（`PUT /api/v1/personas/{id}`）后，Bible 定义从 ACTIVE 变成 ARCHIVED，ACTIVE 换成只有 5 个核心章节的 JSON 同步版本 → Prompt 注入归零。

### 根因

`DefinitionSyncService` 为维持「config == 当前定义」不变量，用 `ConfigDefinitionBuilder` 从 config 重建章节——但只重建核心字段，**丢掉了 Bible 的 21 个补充章节**。

### 修复

同步时克隆当前 ACTIVE 定义的**非核心章节**（interests / appearance / values / autonomy / consistency / custom…），与核心字段合并成派生版本：

```
新版本 = 核心字段（来自 config）+ 当前定义的非核心章节（原样保留）
```

### 复测（线上）

```
Bible 激活 → preview 2899
GUI 保存(PUT) → 200
ACTIVE 定义: JSON v5，26 章节
补充章节存活: interests ✔ appearance ✔ values ✔ autonomy ✔
custom 章节: 5
保存后 preview: 2899 字符（含精神医学、眼睛）
```

随后把 Bible v4 重新设为 ACTIVE（原始 Markdown 版本，39 章节）。

### 回归保护

新增单测 `legacyUpdateKeepsNonCoreSectionsFromBible`；套件 **174 passed**。

---

## 7. 回滚步骤（如需）

```sql
-- 恢复小满为活动角色
UPDATE personas SET enabled=1 WHERE id=1;
UPDATE personas SET enabled=0 WHERE id=2;
UPDATE persona_definition_versions SET status='ACTIVE' WHERE persona_id=1 AND version_number=1;
UPDATE persona_definition_versions SET status='ARCHIVED' WHERE persona_id=1 AND version_number<>1;
```

或直接使用迁移前备份 `girlfriend-20261119-190119.sql.gz` 恢复（已验证格式可读）。

---

## 7.1 后台界面变更（2026-11-20 晚）

- 删除「人格」页的旧字段编辑表单（姓名/回复长度/表情/主动性/背景/语言风格/性格/边界 + 保存）。
- 该页现在只读展示当前角色（名字、版本、特质、背景、参数），角色内容统一走「角色定义」面板：导入 / 仅校验 / 查看注入预览 / 版本历史 / 激活。
- 修复原因：旧表单的 `PUT` 是"GUI 保存丢 Bible 章节"的触发路径；移除后该路径在界面上不再可达（API 仍保留，供兼容）。
- 前端产物校验：线上 bundle `AdminApp.BOtszxot.js` 含 `definitions/import`，`savePersona` 为 0。

## 8. 遗留建议

1. 旧「人格」表单的保存现在会生成**派生 JSON 版本**（保留章节），Bible 原始版本仍在历史中；建议后续把该表单改为只读或跳转到定义导入。
2. 小满的 16 个配置版本作为历史保留，未清理。
3. 迁移期间产生的测试会话（1 条）与消息（2 条）保留在库中，未删除。
