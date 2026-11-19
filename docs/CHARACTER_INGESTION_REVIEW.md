# 角色定义接收层验收复核（CHARACTER_INGESTION_REVIEW）

| 项 | 值 |
|---|---|
| 日期 | 2026-11-19 |
| 范围 | 你指定的 5 项检查 |
| 结论 | **5 项全部通过**，但其中 3 项在复核中发现了真实缺陷，已修复并复测 |
| 测试 | Java **162 passed**（修复后 +2 用例） |

---

## 0. 结论速览

| # | 检查项 | 复核结果 | 处理 |
|---|---|---|---|
| 1 | Provider 读取全部章节（含 custom） | ✅ 可读全部；⚠️ 单 key 取回限制 | 记录 |
| 2 | 激活版本与 `personas.config` 一致 | ❌ 复核时**发现漂移** | 已修复（同步服务） |
| 3 | 版本切换 / 事务回滚 / 并发激活 | ❌ 并发时 **500 + 审计打断事务** | 已修复（行锁 + 审计隔离） |
| 4 | Markdown 原文完整保留 | ✅ 字节级一致；❌ 代码块内 `#` 被误判 | 已修复（围栏识别） |
| 5 | 管理接口权限隔离 | ✅ 未授权全 401 | 通过（另修审计记录缺失） |

---

## 1. Provider 能否读取所有章节（含 custom）

**结论：能。** `CharacterDefinitionProvider.current()` → `CharacterDefinitionService.current()` → 与 HTTP `GET /definitions/current` 完全同源，返回 `rawContent` + 全部章节（`known` 标记区分）。

实测（custom-only 定义激活后读取）：

```json
custom 章节: 2  ["秘密设定", "隐藏偏好"]
```

**限制（如实记录）**：`provider.section(scope, "custom")` 只能取回**第一个** custom 章节——因为所有未识别标题都归一化为同一个 key `custom`。需要全部未知章节时用 `unknownSections(personaId)`（返回列表，不丢内容）。原始内容永远可从 `rawContent` 取回。

---

## 2. 激活版本与 personas.config 的一致性

**复核发现漂移**：

```
旧接口 PUT 改名后 → persona.name = 手工改名
GET /definitions/current → identity = 名字：并发B     ← 不一致
```

原因：`PUT /personas/{id}` 直接改 `personas.config`，不产生定义版本；ACTIVE 定义仍是旧的。

**已修复**：新增 `DefinitionSyncService`，在 `PersonaService.update()` 与 `rollback()` 之后写入一个 ACTIVE 定义版本（内容哈希相同则跳过，避免刷版本）。

复测：

```
PUT 后定义 identity: 名字：手工改名验证   | 新版本 v11   ✅ 一致
```

**不变量**：`当前 ACTIVE 定义` ≡ `personas.config`，两条写入路径（激活 / 手工编辑）都维持该不变量。

---

## 3. 版本切换、事务回滚、并发激活

**复核发现的第一个问题**：并发激活返回 `[200, 500]`。

**真正原因不是并发**，而是审计：`audit_logs.action` 只有 `VARCHAR(64)`，拦截器写入 `POST /gf/api/v1/personas/{26}/definitions/{26}/activate`（~90 字符）→ `Data too long for column 'action'` → 事务被标记 rollback-only → `UnexpectedRollbackException` → 500。

**修复**：

| 修复 | 说明 |
|---|---|
| 迁移 `V8` | `audit_logs.action` → `VARCHAR(255)`，`target_id` → `VARCHAR(255)` |
| 拦截器截断 | action/targetId 截到 200，result 截到 32 |
| 审计隔离 | `saveAndFlush` + try/catch，审计失败绝不影响业务 |
| 并发 | 激活改用 `findByPublicIdForUpdate`（`PESSIMISTIC_WRITE`）串行化 |

**复测**：

```
并发激活返回码: [200, 200]    ACTIVE 数量: 1     ✅
无效定义激活: 400（traits 需要 3-8 项）  current 版本不变  ✅ 事务回滚有效
版本切换: v2 激活 → 旧 v1 自动 ARCHIVED  ✅
```

---

## 4. Markdown 原文完整性与结构

**原文**：155 字符输入 → 读回 155 字符，`raw_content` 字符串相等，SHA-256 与本地计算一致。列表、引用、全角标点、emoji、`<tag>`、反斜杠都原样保留。

**复核发现的结构问题**：代码块里的 `## 标题` 被当成章节标题（原文没丢，但章节切错了）。

**已修复**：解析器识别 ``` / ~~~ 围栏，围栏内不做标题判定。

复测同一份文档：

```
修复前章节: identity, interests, custom(引用与特殊字符), custom(这段在代码块里...)  ❌
修复后章节: identity, interests, custom(特殊字符)                                ✅
```

---

## 5. 管理接口权限隔离

| 检查 | 结果 |
|---|---|
| 无 token 读版本列表 | 401 |
| 无 token 导入 | 401 |
| 无 token 激活 | 401 |
| 放行清单 | 只有 health / login / gateway 回调 / 静态页；`/api/v1/**` 其余全部 `authenticated()` |
| 审计 | 修复后 7 条定义操作入库（修复前 0 条，原因是上面的字段溢出） |

**限制（架构层面）**：系统只有单一管理员角色，没有"按角色归属"的细粒度授权——任何已登录管理员都能操作任意角色。对单所有者部署是合理的，多租户场景需要补权限模型。

---

## 6. 本次修复的文件

| 文件 | 改动 |
|---|---|
| `V8__audit_action_width.sql` | 审计列加宽 |
| `audit/AuditInterceptor.java` | 截断 + try/catch |
| `audit/AuditService.java` | `saveAndFlush` |
| `persona/PersonaRepository.java` | 新增 `findByPublicIdForUpdate`（悲观锁） |
| `persona/definition/CharacterDefinitionService.java` | 激活改用行锁查询 |
| `persona/definition/DefinitionSyncService.java` | 新增：PUT/rollback 后同步定义 |
| `persona/definition/ConfigDefinitionBuilder.java` | 新增：配置 → 章节（回填与同步共用） |
| `persona/PersonaService.java` | 注入同步服务 |
| `persona/definition/MarkdownDefinitionParser.java` | 代码围栏识别 |
| 测试 | `DefinitionSyncServiceTest`（2）、围栏用例（1） |

---

## 7. 仍然存在的限制（不隐瞒）

1. `provider.section("custom")` 只能拿到第一条未知章节；用 `unknownSections()` 取全部。
2. 定义章节**尚未注入 Prompt**（按指南 §12 保留），所以现在"导入的 interests/appearance"还不会影响对话。
3. 审计只记录 HTTP 方法+路径，没有 before/after 内容 diff。
4. 单角色权限模型，无按角色隔离。
5. 围栏识别只处理行首 ``` / ~~~，缩进代码块（4 空格）中的 `#` 仍可能被当标题。
