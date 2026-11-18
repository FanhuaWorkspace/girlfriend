# 运维手册（OPERATIONS）

---

## 1. 日常检查（1 分钟）

```bash
curl -s https://services.fanhua.moe/gf/api/v1/system/health
# 期望：status=UP, database=UP, llm=CONFIGURED, gateway=CONNECTED

docker ps --filter name=girlfriend --format 'table {{.Names}}\t{{.Status}}'
docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}'
free -m | head -3
df -h / | tail -1
```

| 指标 | 正常范围 | 异常处理 |
|---|---|---|
| 健康接口 | 200 且 `status=UP` | 见 §4 |
| app 内存 | < 500 MB | 检查是否有异常大请求，必要时重启 |
| 宿主机可用内存 | > 500 MB | 暂停主动任务、检查 Mailu |
| 磁盘可用 | > 3 GB | 清理镜像/旧备份 |

---

## 2. 日志

```bash
docker logs --tail 100 girlfriend-app          # 应用
docker logs --tail 100 girlfriend-napcat       # 协议端（含扫码/上报错误）
docker logs --tail 50 girlfriend-mysql
```

日志为 ECS JSON，含 `traceId`；排查一次请求时用 traceId 串联。

**日志里不会出现**：消息正文、LLM Key、QQ 密码。

---

## 3. 备份与恢复

```bash
# 手动备份
~/projects/girlfriend/scripts/backup.sh
# 产物：~/backups/girlfriend/girlfriend-<时间戳>.sql.gz（600）+ env-<时间戳>.bak

# 恢复演练（不动生产库）
~/projects/girlfriend/scripts/restore.sh <备份> --database girlfriend_verify --yes
# 验证后删掉临时库

# 真正恢复生产库（危险，需 --yes）
~/projects/girlfriend/scripts/restore.sh <备份> --yes
docker compose restart app
```

**已配置的自动备份（systemd timer，无需 cron）：**

```bash
systemctl list-timers girlfriend-backup.timer     # 下次执行时间
sudo systemctl start girlfriend-backup.service    # 立即手动跑一次
journalctl -u girlfriend-backup.service -n 50     # 查看执行日志
```

定时器：每天 03:00（随机延迟 5 分钟，`Persistent=true` 补偿关机错过）。
单元文件：`/etc/systemd/system/girlfriend-backup.{service,timer}`。

> 服务器未安装 `cron`，因此使用 systemd timer；不要为了备份去装 cron。

> 备份含 `.env`（密钥），同目录权限 600；不要把备份放进 Git 或公开位置。

---

## 4. 常见故障

### 4.1 健康检查 `database=DOWN`

```bash
docker compose ps mysql
docker logs --tail 50 girlfriend-mysql
```
MySQL 起不来通常是内存不足（`free -m`）。可临时停 napcat 释放内存。

### 4.2 健康检查 `gateway=DISCONNECTED`

`connected` 判定依赖 15 分钟内有事件。**有人聊天后会自动恢复**；若持续：
```bash
docker logs --tail 50 girlfriend-napcat | grep -a "接收\|401\|上报"
```
- 大量 401 → 检查 `ONEBOT_TOKEN` / `GATEWAY_SECRET` 是否与 NapCat 配置一致
- 未登录 → 打开 WebUI 重新扫码

### 4.3 NapCat 掉线/要求重新扫码

```bash
# 确认登录态是否还在
sudo ls -la data/napcat/root-qq
# 若为空：需要重新扫码（WebUI 6099）
docker compose --profile qq restart napcat
```
登录态持久化在 `data/napcat/root-qq`，**不要删这个目录**。

### 4.4 LLM 调用失败（回复变成兜底话术）

```bash
docker logs --tail 100 girlfriend-app | grep -a "llm call failed"
```
- `UNAUTHORIZED` → Key 失效，后台「模型」页更换
- `TIMEOUT` / `UPSTREAM_5XX` → 上游问题，稍后自愈
- 用量见后台「概览」或 `GET /api/v1/llm/usage?days=7`

### 4.5 主动消息没发出去

查后台「主动任务 → 日志」，`SKIPPED` 的原因含义：

| reason | 含义 | 处理 |
|---|---|---|
| `GLOBAL_PAUSED` | 全局暂停 | 后台恢复 |
| `QUIET_HOURS` | 静默时段（23:00–08:00） | 调整系统配置 |
| `DAILY_LIMIT` | 当日已发满 3 条 | 等次日或调高上限 |
| `SELF_RECIPIENT` | 收件人是机器人自己 | 数据异常，检查 `users` 表 |
| `FAILED` | 发送失败（协议端问题） | 看网关日志 |

### 4.6 调整主动消息参数（免重启）

后台「主动任务」页可直接改**每日上限**；也可以用接口：

```bash
curl -X PUT https://services.fanhua.moe/gf/api/v1/system/config \
  -H "Authorization: Bearer <token>" -H "Content-Type: application/json" \
  -d '{"key":"proactive.daily_limit","value":"9999999"}'
```

可改的键（白名单）：`proactive.daily_limit` / `proactive.quiet_start` / `proactive.quiet_end` / `proactive.global_paused` / `emotion.enabled`。

改动**立即生效**（调度器每次扫描都读库），无需重启应用。

> ⚠️ 上限设成极大值等于关闭保护。若同时存在多个高频任务，可能短时间内连续发消息并产生模型费用（AI 模式每条都调用一次）。建议保留一个合理值（如 20–50）。

### 4.7 后台登录不了

```bash
# 确认账号存在
docker exec girlfriend-mysql mysql -u... -e "select username from girlfriend.admin_users;"
# 忘记密码：改 .env 的 ADMIN_PASSWORD 不起作用（只在首次创建时生效），
# 需要删除该账号再重建：
#   DELETE FROM admin_users WHERE username='admin'; 然后重启 app
```

---

### 磁盘占用与镜像清理

每次发布都会生成一个新镜像（约 700 MB）。实测多次发布后磁盘一度降到 5.5 GB 可用。

`ash
# 查看占用
docker system df
df -h /

# 清理旧的应用镜像（保留正在运行的那个）
CURRENT=$(docker inspect girlfriend-app --format '{{.Image}}')
docker images --format '{{.ID}}' | while read -r id; do
  [ "$id" != "${CURRENT#sha256:}" ] || continue
  docker inspect "$id" --format '{{index .RepoTags 0}}' 2>/dev/null | grep -q girlfriend-app && docker rmi -f "$id"
done

# 清理构建缓存
docker builder prune -f
`

清理后实测：33 GB 盘从 84% 降到 68%（可用 5.5 GB → 11 GB）。

---

## 5. 安全运维

| 项 | 做法 |
|---|---|
| 轮换 LLM Key | 后台「模型」页更新即可，无需重启 |
| 轮换 JWT 密钥 | 改 `APP_JWT_SECRET` 并重启 app（所有会话失效） |
| 轮换数据库密码 | 改 `.env` + `ALTER USER`，然后重启 app 与 mysql |
| 更新应用 | `scripts/deploy.ps1`；发布后立刻验健康接口 |
| 审计 | 后台「审计」页；写操作与登录都有记录 |
| 端口暴露 | 只应有 80/443/22 对公网；MySQL/NapCat/60001 均不暴露 |

---

## 6. 已知限制

1. **单实例**：调度器与限流都是进程内实现，扩容前需改造。
2. **无语义检索**：记忆检索是关键词 + 时间衰减，不是向量。
3. **记忆抽取是规则实现**：口语化表达可能漏抽。
4. **NapCat 已停更**：协议端失效时需切换其他 OneBot 11 实现（网关层无需改动）。
5. **无自动告警**：异常需要人工看健康接口或日志。




---

## 7. 记忆服务（Project Memory）运维

> 2026-11-18 新增。两个容器均**无宿主端口**，只能从 Docker 内网访问。

| 容器 | 内存上限 | 作用 |
|---|---|---|
| `girlfriend-memory` | 450 MB | FastAPI + 本地 ONNX embedding + Mem0 适配器 |
| `girlfriend-qdrant` | 200 MB | 向量库（collection `memory_v1`，512 维） |

启用方式：`docker compose --profile memory up -d`（默认 `up` 不会启动它们）。

### 7.1 健康与日志

```bash
docker exec girlfriend-memory python -c "import urllib.request;print(urllib.request.urlopen('http://127.0.0.1:8100/health',timeout=5).read().decode())"
docker logs --tail 100 girlfriend-memory
docker logs --tail 50 girlfriend-qdrant
```

`/health` 返回 `mysql / qdrant / embedding.loaded / outboxPending / outboxDead`。

### 7.2 模型文件

模型在 `deployment/data/memory/models/bge-small-zh-v1.5/`（`model.onnx` 91 MB + `tokenizer.json`）。
来源：`hf-mirror.com/Xenova/bge-small-zh-v1.5`（`storage.googleapis.com` 在本机被 403）。
**删除后服务仍能启动但检索会失败**，需重新下载。

### 7.3 令牌与账号

- `MEMORY_SERVICE_TOKEN`：app ↔ memory-service 的 Bearer 令牌，存 `.env`，轮换后重启两边。
- `memory_service` 数据库账号：只有 8 张 `memory_*` 表的 CRUD（表级授权），无 DDL。

### 7.4 常见故障

| 现象 | 处理 |
|---|---|
| app 日志 `remote memory search failed` | 记忆服务不可用；对话会自动回退本地关键词检索，不影响回复 |
| `/health` 里 `outboxDead > 0` | 后台「记忆」页点「全部重试」，或 `POST /api/v1/memory/outbox/retry-dead` |
| 检索结果为空但库里有数据 | 索引与库不一致：跑重建（见 7.5） |
| memory-service 反复重启 | 看日志；常见是模型目录缺失或 Qdrant 未就绪 |

### 7.5 重建向量索引

```bash
docker exec -it girlfriend-memory python -m app.reindex
```

从 MySQL 的 `approved` 记录全量重建 `memory_v1`，并写 `memory_index_state`。实测：清空 → 重建 1 条 → 检索命中。

### 7.6 备份

现有 `scripts/backup.sh` 整库 dump，**已包含** `memory_*` 表（实测恢复 25 张表）。
Qdrant 数据不单独备份——它可以从 MySQL 重建（见 7.5），这是设计上的取舍。

### 7.7 已知限制

- Mem0 的历史库是 SQLite（`/data/mem0/history.db`，约 12 KB），位于受管卷内，随备份保留。
- 抽取是异步的（约 3–5 秒），不影响回复延迟。
- 记忆相关消息会多一次"规划"模型调用（约 +2.8 秒）。

## 8. 主机调优记录（2026-11-18）

| 项 | 调整 | 效果 |
|---|---|---|
| Docker 构建缓存 | `docker builder prune` | 磁盘可用 **5.4 GB → 9.0 GB**（84% → 73%） |
| MySQL | 关闭 `performance_schema`、`max_connections` 50→30、`skip-name-resolve` | 容器内存 **275 MB → 229 MB** |
| Swap 倾向 | `vm.swappiness=30`（`/etc/sysctl.d/99-girlfriend.conf`） | swap 占用 **751 MB → 636 MB** |
| journald | `SystemMaxUse=200M`、保留 14 天 | 日志上限可控（当前 7 MB） |
| JVM | `-XX:MaxRAMPercentage=30 -XX:+UseSerialGC -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -Xss512k` | 内存无明显变化（见下） |
| 每周维护 | `girlfriend-maintenance.timer`（周日 04:00） | 自动清悬空镜像/构建缓存、压日志 |

### 关于 JVM 参数的实话

试了 70% / 45% / 30% 三档堆上限，容器内存分别是 282 / 276 / 274 MB——**差别在噪声范围内**。RSS 主要由元空间、线程栈和已触达的堆页决定，不是 `MaxRAMPercentage` 单独控制。保留 `UseSerialGC`（2 vCPU 小堆更省 GC 线程）与 `-Xss512k`（线程栈减半），其余参数意义不大。

### 维护命令

```bash
sudo systemctl start girlfriend-maintenance.service   # 手动跑一次
systemctl list-timers girlfriend-*                    # 查看两个定时器
```
