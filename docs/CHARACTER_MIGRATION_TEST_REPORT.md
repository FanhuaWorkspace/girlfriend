# 小满退役与陈思宁迁移 · 测试报告（CHARACTER_MIGRATION_TEST_REPORT）

| 项 | 值 |
|---|---|
| 日期 | 2026-11-20 |
| 环境 | 生产 `services.fanhua.moe`（app + MySQL + memory-service） |
| 自动化 | Java **174 passed**（新增回归 1 个） |
| 结论 | **7/7 验收项通过**，另完成 4 项补充验证 |

---

## 1. 验收项（你指定的 7 条）

### ① 当前活动角色为陈思宁 ✅

```json
GET /gf/api/v1/personas/active
→ name: 陈思宁, publicId: 01JGFCHENSINING00000000000
   traits: [知性, 温和, 敏感, 理性, 细腻, 独立, 好奇, 内敛]
```

```sql
SELECT COUNT(*) FROM personas WHERE enabled=1;  -- 1
```

### ② Prompt Preview 不包含小满设定 ✅

```
preview 2899 字符
contains 小满: False
contains 陈思宁: True
```

### ③ 陈思宁核心身份与人格正确 ✅

| 字段 | 值 | 来源章节 |
|---|---|---|
| name | 陈思宁 | 1.1 姓名 |
| traits | 知性/温和/敏感/理性/细腻/独立/好奇/内敛 | 2.2 人格特征（8 项，散文段已排除） |
| background | 南京 / 东南大学 / 医学院 / 医学 | 1.2 基本背景 + 7. 生活背景 |
| languageStyle | 表达风格 + 语言习惯 + 对话行为 | 5.1–5.3 |

### ④ 补充章节正确注入 ✅

| 章节类别 | 命中关键词 | 结果 |
|---|---|---|
| interests | 精神医学 | ✅ |
| appearance | 眼睛 | ✅ |
| values | 价值观 | ✅ |
| autonomy | 自主 | ✅ |
| custom | 知识与真实性、设定边界 | ✅ |

同时验证：文档元数据（`**Document:**`）**未**泄漏；小满设定**未**出现。

### ⑤ 版本切换与回滚正常 ✅

| 步骤 | 结果 |
|---|---|
| 导入临时版本 v2（「临时测试游泳」）并激活 | preview 出现该内容 |
| 回滚激活 v1 | preview 中该内容消失 |
| 状态机 | v2 `ARCHIVED`、v1 `ACTIVE` |

### ⑥ 真实消息处理正常 ✅

```
POST /gateway/onebot/event（HMAC-SHA1 签名）
→ handled: true，耗时 6.7s / 8.8s（两次，含 LLM 与打字延迟）
```

重启后再次发送：`handled: true`。

### ⑦ 重启服务后配置仍然有效 ✅

```
docker compose restart app
health: 200
personas:      小满 enabled=0 / 陈思宁 enabled=1
ACTIVE 定义:   persona=2, v4, MARKDOWN
历史数据:      conversations=2, messages=10, 小满 persona_versions=16
preview:       2899 字符（重启后）
```

---

## 2. 补充验证

### 2.1 GUI 保存不丢 Bible 章节（回归）

你在后台点保存（PUT）触发的问题，修复后复测：

```
Bible 激活 → preview 2899
PUT 保存 → 200
ACTIVE: JSON v5，26 章节
补充章节存活: interests/appearance/values/autonomy 全部 True，custom 5 个
preview 仍为 2899（含精神医学、眼睛）
```

单测：`legacyUpdateKeepsNonCoreSectionsFromBible`。

### 2.2 备份可恢复

迁移后备份导入临时库 `tmp_verify`：

```
personas 2 | definitions 4 | conversations 3 | messages 12
```

校验后删除临时库。

### 2.3 历史数据完整

```
conversations = 2（均 persona_id=1 小满）
messages      = 10
persona_versions(persona 1) = 16
```

未删除、未迁移、未改写。

### 2.4 无未授权访问

定义接口（导入/激活/预览）无 token 均返回 **401**。

---

## 3. 自动化测试

```
Tests run: 174, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

新增/受影响用例：

| 用例 | 覆盖 |
|---|---|
| `bibleHeadingKeysAreRecognized` | `1. Identity｜基本身份` 等 14 种标题 |
| `mapsBibleStyleSectionsAndAggregates` | 多段同 key 聚合（背景/人格/表达） |
| `prosePersonalitySectionDoesNotBecomeTraits` | 散文段不污染特质 |
| `legacyUpdateKeepsNonCoreSectionsFromBible` | GUI 保存保留补充章节 |
| 既有 170 项 | 解析、版本、并发、审计、注入预算 |

---

## 4. 已知问题（不阻塞）

1. 旧「人格」表单保存会生成派生 JSON 版本（保留章节），Bible 原文版本转为历史；建议 UI 层加提示或只读化。
2. 注入预算 4000，Bible 补充内容 2899，仍有余量；后续 Bible 增补超过预算会被整段跳过（非截断）。
3. 迁移过程中产生的 1 条测试会话 / 2 条测试消息保留在库中。
