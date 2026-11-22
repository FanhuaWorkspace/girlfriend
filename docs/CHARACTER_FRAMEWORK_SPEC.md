# Character Framework 规范（CHARACTER_FRAMEWORK_SPEC）

| 项 | 值 |
|---|---|
| 版本 | Spec v1.0（对应 Character Ingestion v1.1 行为） |
| 日期 | 2026-11-22 |
| 状态 | 设计稿（P1） |

---

## 1. 目的

把"章节怎么识别、映射到哪个字段、是否注入 Prompt"从代码里的 if/switch 迁移到**声明式 schema**，使新增章节、调整别名、改变注入策略都只需改配置。

---

## 2. Schema 结构

```yaml
version: 2
sections:
  - key: identity              # 稳定的内部标识（v1 契约：12 类之一）
    label: 基础身份            # 展示名
    aliases: [身份, 姓名]      # 标题归一化候选（英文/中文都可）
    cardinality: multi         # single | multi（同名章节是否聚合）
    prompt: core               # core | supplement | never
    budgetWeight: 1.0          # 注入预算权重（supplement 参与排序）
    dynamicKey: false          # true 时未识别标题 → key:标题
    map:                       # 运行时字段映射（可空）
      target: name             # name|traits|background|languageStyle|replyLength|emojiLevel|proactiveness|boundaries
      extract: name-line       # name-line|bullet-head|join|kv-enum|text
```

### 2.1 章节 key（冻结，v1 契约）

`identity` `personality` `personality_parameters` `background` `interests` `appearance`
`communication` `social` `values` `autonomy` `consistency` `custom`

### 2.2 注入策略

| 策略 | 含义 |
|---|---|
| `core` | 已进入 `PersonaConfig`，不再注入（避免重复） |
| `supplement` | 拼进【角色补充设定】 |
| `never` | 永不注入（文档元数据等） |

### 2.3 标题归一化算法

1. 去掉编号前缀：`1.` `1.1` `12、` `(3)`；
2. 若含 `｜` / `|`，按段尝试；
3. 每段转小写、去标点空白；
4. 命中 `key` 或 `aliases` 即返回；
5. 未命中 → `custom:<原标题>`（`dynamicKey`），`known=false`。

---

## 3. 映射语义

| target | 规则 |
|---|---|
| `name` | `name-line`：匹配「中文姓名/姓名/名字/name：X」，取 X |
| `traits` | `bullet-head`：仅取列表项，优先冒号前短词，去重，3–8 项 |
| `background` | `join`：多段拼接，上限 2000 |
| `languageStyle` | `join`：上限 500 |
| `replyLength` / `emojiLevel` / `proactiveness` | `kv-enum`：仅接受合法枚举值 |

**不变量**：未在 schema 声明 `map` 的章节只存不映射，且仍可注入。

---

## 4. 冲突与缺失

- 同名多段：按 `section_order` 聚合；单值字段取**最先出现的合法值**。
- 缺失字段：保留 `PersonaConfig` 原值。
- 合并后校验失败（如 traits < 3）：激活返回 400，事务回滚。
- schema 加载失败：回落内置默认 schema，记录 WARN，不影响启动。

---

## 5. API

`GET /api/v1/character-framework/schema`

```json
{
  "version": 2,
  "sections": [
    {"key": "identity", "label": "基础身份", "prompt": "core", "cardinality": "multi", "aliases": ["身份", "姓名"]}
  ]
}
```

前端据此渲染，不再维护中文章节名常量。

---

## 6. 版本与兼容

- schema `version` 与定义版本号无关；
- 新增章节：只改 YAML，`known` 章节数变化不影响旧定义；
- 删除章节：禁止直接删（需保留 alias 指向 custom）；
- 与 Character Ingestion v1.1 等价：同一份 Bible 的 `prompt-preview` 必须字节级一致。

---

## 7. 验收

1. schema 覆盖现有 12 类与 60+ 别名；
2. 现有 174 测试全绿；
3. 陈思宁 preview 与基线一致；
4. schema 变更无需改 Java 代码；
5. 未知章节仍以 `custom:标题` 保留。
---

## 8. 角色包（Character Pack）

```text
character-packs/<name>/
  manifest.yaml   # 元数据 + 默认参数
  bible.md        # 角色定义正文
```

manifest 字段：

| 字段 | 必填 | 说明 |
|---|---|---|
| `name` | ✅ | 角色名；同名角色已存在时**复用**，不重复创建 |
| `version` | — | 包版本，写入定义版本备注 |
| `schemaVersion` | ✅ | 必须等于运行时 schema 版本（当前 2） |
| `format` | — | 默认 `MARKDOWN` |
| `personaPublicId` | — | 指定导入到已有角色；省略则按 `name` 复用/创建 |
| `activate` | — | `true` 时导入后立即激活，默认 `false` |
| `defaults` | — | 新建角色时的初始 `PersonaConfig`（traits/背景/参数/边界） |

接口：

- `POST /api/v1/character-packs/import`（JSON：`{manifest, bible}`）
- `POST /api/v1/character-packs/import/upload`（multipart：`manifest` + `bible`）
- CLI：`scripts/import-character-pack.ps1 -PackDir character-packs/chen-sining -Password ***`

幂等：同一角色内相同正文 → `duplicate=true`，不新建版本；同名角色 → 复用。