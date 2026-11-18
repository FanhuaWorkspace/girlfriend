# P7 管理端报告（P7_MANAGEMENT_REPORT）

| 项 | 值 |
|---|---|
| 阶段 | P7 — Management |
| 日期 | 2026-11-18 |
| 状态 | 完成，等待 P8 批准 |
| 影响面 | 新增只读+审核接口；后台「记忆」页改为读写新表 |

---

## 1. 交付物

| 文件 | 内容 |
|---|---|
| `girlfriend-memory/app/main.py` | 新增 `GET /v1/memories`（按状态/类别过滤）、`GET /v1/outbox/dead`、`GET /v1/stats` |
| `memory/MemoryAdminController.java` | 受 JWT 保护的管理接口：stats / records / timeline / approve / reject / dead / retry-dead |
| `memory/remote/MemoryRemoteClient` + `HttpMemoryRemoteClient` | 增加列表、统计、死信、重试、审核方法 |
| `girlfriend-admin/AdminApp.vue` | 「记忆」页重写：统计卡片、状态筛选（待审核/已生效/已拒绝/全部）、时间线、死信一键重试 |

### 接口一览（app 侧，均需管理员 JWT）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/memory/stats` | 各状态数量、向量点、死信数 |
| GET | `/api/v1/memory/records?status=&limit=` | 记忆列表 |
| GET | `/api/v1/memory/records/{id}/timeline` | 版本 + 审核记录 |
| POST | `/api/v1/memory/records/{id}/approve` | 审核通过 |
| POST | `/api/v1/memory/records/{id}/reject` | 审核拒绝 |
| GET | `/api/v1/memory/outbox/dead` | 死信列表 |
| POST | `/api/v1/memory/outbox/retry-dead` | 全部重入队 |

**scope 由服务端解析当前用户**（`PrimaryUserResolver` → `users.public_id`），前端无法指定。

---

## 2. 生产验证

| 验证 | 结果 |
|---|---|
| 未带 Token | `401` |
| `memory/stats` | `200` → `{"pending":3,"approved":0,"outboxDead":0,"points":3}` |
| `memory/records?status=pending_review` | `200`，返回候选（含 `public_id`、`category`、`content`、`version`） |
| 后台通过一条 | `200`；随后 `stats.approved=1` |
| 时间线 | `200`，返回 record + version + review |
| 通过后语义检索 | 命中 `喜欢喝美式咖啡`，score **0.59** |
| `memory/outbox/dead` | `200`，空列表 |
| 管理页 | `200`，bundle `AdminApp.C2PwkDpJ.js` |
| 清理 | 记录 0、Qdrant 点 0 |

测试：Java **132 passed**（新增 4 个管理端用例：解析、scope 注入、审核调用、未启用返回 503）。

---

## 3. 发现的问题（已修）

| # | 问题 | 说明 |
|---|---|---|
| 1 | memory-service 新接口 404 | 只改了代码没重启服务；部署后恢复 |
| 2 | 测试里嵌套 stub | 在 `when(...)` 内创建 mock 触发 `UnfinishedStubbingException`，已按规范先建后 stub |

---

## 4. 已知问题

| # | 问题 | 影响 | 计划 |
|---|---|---|---|
| 1 | **冲突未持久化** | 抽取时的 `POSSIBLE_CONFLICT` 判定只出现在响应里，没有落库字段，管理端看不到"冲突"分类 | P8 加 `conflict_of` 列或在 payload 里标记 |
| 2 | 无分页 | 最多 200 条一次返回 | 数据量大后补 |
| 3 | 列表无搜索 | 只能按状态过滤 | 后续加关键词 |
| 4 | 前端仅接口验证 | 页面渲染需你实际打开确认 | 请你打开一次 |
| 5 | 删除流程三阶段状态无界面 | 只能查库 | P8 |

---

## 5. 当前状态

```
健康：UP / database UP / llm CONFIGURED
app 273 MB (768)   memory 259 MB (450)   qdrant 72 MB (200)
记忆数据：清空（0 条活跃记录，0 个向量点）
```

---

## 6. 下一阶段（P8 — Testing & Deployment）

| 任务 | 说明 |
|---|---|
| 全量回归 | Java 132 + Python 14，外加真实消息链路 |
| 冲突持久化 | 补字段与展示（P7 遗留） |
| 删除流程界面 | 三阶段状态 |
| 备份/恢复演练 | 含新表与 Qdrant 重建 |
| 文档 | 更新 DEPLOYMENT / OPERATIONS（memory-service、Qdrant、令牌、模型文件） |
| 验收对照 | `MEMORY_ACCEPTANCE.txt` 逐章 |

---

## 7. 结论

P7 完成：新记忆库在后台可看、可审、可追溯，死信可一键重试。

**准备进入 P8（测试与部署收尾）。**
