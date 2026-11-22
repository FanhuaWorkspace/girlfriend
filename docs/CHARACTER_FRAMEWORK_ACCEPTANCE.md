# Character Framework v2.0 验收报告（冻结）

| 项 | 值 |
|---|---|
| 版本 | **v2.0.0（冻结）** |
| 日期 | 2026-11-22 |
| 范围 | C 规范框架化 + A 代码框架化 + B 角色体系（角色包、全局切换） |
| 自动化测试 | **188 passed** |
| 线上验收 | 全部通过 |
| 行为兼容 | 陈思宁 `prompt-preview` 与改造前**字节级一致**（2899 字符） |

---

## 1. 交付内容

### C 规范层

| 文件 | 内容 |
|---|---|
| `docs/CHARACTER_FRAMEWORK_PLAN.md` | A/B/C 路线、阶段、风险、回滚 |
| `docs/CHARACTER_FRAMEWORK_SPEC.md` | schema DSL、标题归一化、映射语义、注入策略、角色包规范 |
| `character-schema.yaml` | v2：12 章节、60+ 别名、映射与注入策略 |

### A 代码层

| 组件 | 替代的硬编码 |
|---|---|
| `CharacterSchemaLoader` | 启动加载 + 校验 + 失败回落内置 schema |
| `SectionSchemaRegistry` | `DefinitionSections` 的 known/alias 查询 |
| `SectionMapper` | `DefinitionNormalizer` 的整段 switch |
| `PromptBuilder` 策略 | `CORE_KEYS` 硬编码 |
| `GET /framework/schema` | 前端写死的中文章节名 |

### B 角色体系

| 能力 | 实现 |
|---|---|
| 角色包 | `manifest.yaml` + `bible.md`，JSON / multipart 两种导入，CLI 脚本 |
| 幂等 | 同角色正文去重；同名角色复用 |
| 全局切换 | `POST /api/v1/personas/{id}/activate`，行锁保证 `enabled=1` 唯一 |
| 后台 UI | 角色切换卡片 + schema 驱动章节标签 |

---

## 2. 验收证据

| # | 项 | 结果 |
|---|---|---|
| 1 | 注入内容不变 | 部署前后 `2899` 字符，sha256 `dbc4193a…` 完全一致 |
| 2 | schema 接口 | `version=2`，`sections=12`，`identity=core`、`interests=supplement` |
| 3 | 映射结果 | traits：知性/温和/敏感/理性/细腻/独立/好奇/内敛；background 含南京、东南大学 |
| 4 | 角色包导入 | 首次 `created=true/ACTIVE`；重复 `duplicate=true`；同名复用不新建 |
| 5 | 全局切换 | 切到小满：enabled 数=1、注入 False；切回陈思宁：enabled 数=1、注入 2899 |
| 6 | 重启持久化 | 重启后 active=陈思宁，preview=2899 |
| 7 | 真实消息 | `handled=true`，8.3s |
| 8 | 历史数据 | 小满行保留（enabled=0）、定义 ARCHIVED、2 会话 / 12 消息未动 |

---

## 3. 契约（冻结）

### schema

- 版本：`2`
- 章节 key：12 类（identity / personality / personality_parameters / background / interests /
  appearance / communication / social / values / autonomy / consistency / custom）
- 注入策略：`core` / `supplement` / `never`
- 未识别标题 → `custom:<标题>`，`known=false`

### API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/character-framework/schema` | schema 元数据 |
| POST | `/api/v1/character-packs/import` | JSON 导入角色包 |
| POST | `/api/v1/character-packs/import/upload` | multipart 导入 |
| GET | `/api/v1/personas` | 角色列表 |
| POST | `/api/v1/personas/{id}/activate` | 全局切换活动角色 |
| （既有） | 定义导入 / 列表 / 当前 / 激活 / 预览 | 不变 |

### 不变量

1. 同一时刻 `enabled=1` 的角色**恰好一个**（或零个）；
2. 激活定义才生效，导入只生成 PENDING；
3. `personas.config` 与当前 ACTIVE 定义保持一致（GUI 保存生成派生版本，保留补充章节）；
4. 历史会话、消息、角色版本**不删除**。

---

## 4. 已知限制

1. 全局切换（方案 X）——不支持每用户绑定不同角色；
2. 注入预算 4000 字符，超出部分整段跳过；
3. 审计只记录方法+路径，无内容 diff；
4. schema 变更暂无热加载，需重启；
5. 角色包只支持单文件 bible（多文件附件未实现）。

---

## 5. 冻结声明

- 迁移 V7/V8 不变；
- 12 类章节 key、注入策略语义、API 路径不变；
- 缺陷修复走 v2.0.x；新增章节/策略走 v2.1（改 YAML 即可，无需改 Java）；
- 现有 5 项限制作为 v2.1 输入。
