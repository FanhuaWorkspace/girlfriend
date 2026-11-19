# 小满退役与陈思宁迁移 · P0 数据审计（CHARACTER_MIGRATION_AUDIT）

| 项 | 值 |
|---|---|
| 阶段 | **P0 数据审计（只读）** |
| 日期 | 2026-11-19 |
| 数据修改 | **无**（未删除、未更新任何行） |
| 阻塞 | **陈思宁 Character Bible 缺失**（见 §7） |

---

## 1. 小满相关数据清单（实测）

### 1.1 角色专属数据

| 对象 | 位置 | 实测 |
|---|---|---|
| 角色主体 | `personas` | **1 行**：id=1, public_id=`01JGFPERSONA0000000000000`, name=小满, enabled=1, current_version=16 |
| 运行时配置快照 | `persona_versions` | **16 个版本**（历次 PUT/激活产生） |
| 角色定义版本 | `persona_definition_versions` | **1 个**：v1 ACTIVE，`source_format=JSON`，原文 291 字符 |
| 定义章节 | `persona_definition_sections` | **5 个**：identity(5字)、personality(10)、background(26)、communication(14)、personality_parameters(56)，全部 `is_known=1` |

### 1.2 引用小满的数据

| 对象 | 关系 | 实测 |
|---|---|---|
| 会话 | `conversations.persona_id → personas.id` | **2 条**：1 ACTIVE + 1 ARCHIVED，均属于小满，user_id=2（你的 QQ） |
| 消息 | 通过 `conversation_id` 间接关联 | **8 条**（全部历史对话） |
| 外键 | `fk_conversations_persona` | **`ON DELETE NO ACTION`**（删除小满行会被数据库直接拒绝） |

**全库只有三张表引用 persona**：`conversations`、`persona_versions`、`persona_definition_versions`。

### 1.3 与角色无关的共享数据（不得迁移/删除）

| 对象 | 数量 | 说明 |
|---|---|---|
| `users` | 2 | 你的 QQ + 机器人自号 |
| `memory_records` | 4 | 用户长期记忆（按 owner/scope 归属，**没有 persona 关联**） |
| `memories`（旧表） | 0 | 已清空 |
| `scheduled_tasks` / logs | 0 | 无主动任务 |
| `system_configs` / `audit_logs` | — | 系统级配置与审计，与角色无关 |
| `llm_providers` | 1 | 模型接入，共享 |

**结论**：记忆不挂在角色上，因此"不把小满的记忆转给陈思宁"天然成立——只要不动 `memory_records`。

---

## 2. 数据归属判定

| 数据 | 归属 | 退役时处理 |
|---|---|---|
| `personas` 小满行 | 角色专属 | **保留**，`enabled=0` |
| `persona_versions`（16） | 角色专属 | 保留（历史快照） |
| `persona_definition_versions`（v1） | 角色专属 | **置为 ARCHIVED**（不再参与 Prompt） |
| `persona_definition_sections` | 角色专属 | 保留（与版本一起归档） |
| `conversations`（2）/ `messages`（8） | **历史数据** | **禁止删除**；`persona_id` 保持指向小满 |
| `memory_records`（4） | 用户数据 | 不动 |
| `system_configs` / `audit_logs` / `users` | 共享 | 不动 |

---

## 3. 退役方案对比

| 方案 | 做法 | 优点 | 风险 |
|---|---|---|---|
| **A（推荐）软退役 + 新建** | 小满 `enabled=0`、定义版本 ARCHIVED；新建陈思宁（enabled=1）并导入定义 | 历史会话归属清晰；可回滚；不违反"不删历史" | 库中保留两行 persona（一行停用） |
| B 直接改名 | 把 personas.name 改成陈思宁，覆盖 config | 只有一行 | **历史会话被误算成陈思宁的**；小满版本历史语义污染；不可回滚 |
| C 物理删除 | DELETE 小满 | 干净 | **被外键拒绝**；即使绕过也会丢历史归属；明确禁止 |

**推荐 A**：`enabled=0` 即"活动角色配置清除"（`PersonaService.activeEntity()` 只取 `enabled=1` 的第一行），Prompt 组装自然不再使用小满。

---

## 4. 迁移步骤草案（P1–P4）

### P1 备份
1. 现有 `backup.sh` 全库备份（记录文件名、时间、sha256）；
2. 额外导出小满角色快照（personas/persona_versions/definition/sections 的 JSON）；
3. 保留历史对话（不导出不删除）。

### P2 角色迁移
1. 新建 `personas` 行：陈思宁（enabled=1）；
2. 通过定义接收层导入 Bible（必须走 import → validate → activate，不手工改库）；
3. 校验：章节完整性、原文哈希、PersonaConfig 映射、`prompt-preview` 内容；
4. 激活后才生效。

### P3 小满退役
1. `personas` 小满 `enabled=0`；
2. 小满 definition 版本 `status=ARCHIVED`；
3. 不删任何行、不动 conversations/messages/memory_records；
4. 重启验证 active 角色唯一。

### P4 验收
7 项按你给的清单逐条验证（含重启）。

**回滚**：P3 只需把 `enabled` 改回 1、把定义版本改回 ACTIVE；P2 若未激活则不生效。

---

## 5. 风险

| 风险 | 说明 | 缓解 |
|---|---|---|
| 两个角色同时 enabled | `activeEntity()` 取第一个 → 不确定 | 迁移事务里先禁小满再启用陈思宁，或验收时断言 `count(enabled=1)=1` |
| 定义章节映射不全 | Bible 章节名与 12 类标准不一致 | 先用 `validate` 看未知章节数量，必要时补 alias |
| 历史会话被误读为陈思宁 | 若改名或复用 id | 采用方案 A，新 id |
| 备份未验证 | 备份损坏无法回滚 | P1 做一次恢复到临时库的校验 |

---

## 6. 待人工确认（进入 P1 前）

1. **退役方式**：确认采用方案 A（小满 `enabled=0` 保留 + 新建陈思宁）？
2. **小满行是否保留**：我建议保留（外键与历史归属），不物理删除。
3. **陈思宁 Bible 来源**：见 §7。

---

## 7. 阻塞项：陈思宁 Character Bible 缺失

在仓库内检索了所有 `.md/.txt/.json/.yaml/.yml`，**只有 `CHARACTER_INGESTION_GUIDE.md.txt` 提到"陈思宁"这个名字，没有任何 Bible 正文**。

P2 要求"导入完整 Character Bible"，没有内容就无法执行。三个选项：

| 选项 | 说明 |
|---|---|
| **① 你提供文件**（推荐） | 把 Bible 放到仓库根目录（或粘贴给我），我导入并校验 |
| ② 我起草一份 v0.1 草案 | 我只能基于现有信息编，**属于虚构角色设定**，必须明确授权并在报告里标注"草案" |
| ③ 先只做退役 | P1/P3 先把小满停用，陈思宁等你提供内容后再建（此时系统无活动角色，聊天会报"没有启用的人格"） |

**在得到答复前，P1 不启动，也不动任何数据。**
