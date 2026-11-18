# 部署手册（DEPLOYMENT）

| 项 | 值 |
|---|---|
| 目标服务器 | `173.231.39.200` / `2607:f2d8:401b:1241::b`（Debian 13，2 vCPU / 3.8 GB） |
| 部署目录 | `/home/fanhua/projects/girlfriend` |
| 访问入口 | `https://services.fanhua.moe/gf/`（应用）· `/gf/admin/`（后台） |
| 运行方式 | Docker Compose（app + mysql + napcat） |

---

## 1. 前置条件

| 依赖 | 版本 | 说明 |
|---|---|---|
| Docker | 29.x | 服务器已装 |
| Docker Compose | v5.x | `docker compose` |
| JDK | 25 | 仅本地构建需要 |
| Maven | 3.9.x | 仅本地构建需要 |
| Node.js | 20+ | 仅构建管理后台需要 |

服务器端不需要 JDK/Maven：镜像只含 JRE 与预构建 jar。

---

## 2. 目录结构

```
/ projects/girlfriend
├── deployment/
│   ├── docker-compose.yml
│   ├── Dockerfile
│   ├── app.jar              # 由本地构建后上传
│   ├── .env                 # 密钥与配置（600，不入 Git）
│   └── data/
│       ├── mysql/           # 数据库文件
│       ├── napcat/config/   # OneBot 配置
│       ├── napcat/qq/       # QQ 容器内配置
│       └── napcat/root-qq/  # QQ 登录态（关键，别删）
└── scripts/
    ├── deploy.sh            # 服务器侧重建
    ├── backup.sh            # 备份
    └── restore.sh           # 恢复
```

---

## 3. 首次部署

```bash
# 1) 服务器准备目录
ssh girlfriend 'mkdir -p ~/projects/girlfriend/{deployment,scripts}'

# 2) 本地构建并上传（一条命令）
pwsh -File scripts/deploy.ps1

# 3) 首次需要在服务器创建 .env（参考 deployment/.env.example），至少包含：
#    DB_* / APP_ENCRYPTION_KEY / LLM_* / GATEWAY_SECRET / ONEBOT_TOKEN
#    ADMIN_USERNAME / ADMIN_PASSWORD / APP_JWT_SECRET

# 4) 扫码登录 QQ（NapCat）
docker compose --profile qq up -d napcat
#   WebUI：ssh 隧道后访问 http://127.0.0.1:6099/webui（token 见 data/napcat/config/webui.json）
#   扫码成功后登录态写入 data/napcat/root-qq/，以后重启自动快速登录
```

---

## 4. 环境变量

| 变量 | 必填 | 说明 |
|---|---|---|
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` / `DB_ROOT_PASSWORD` | 是 | MySQL 凭据 |
| `APP_ENCRYPTION_KEY` | 是 | Base64 32 字节，用于加密 LLM Key；**丢失则已存 Key 无法解密** |
| `LLM_BASE_URL` / `LLM_MODEL` / `LLM_API_KEY` | 是 | OpenAI 兼容接口 |
| `GATEWAY_TYPE` | 是 | `mock` 或 `onebot` |
| `GATEWAY_SECRET` | 是 | OneBot 上报签名密钥 |
| `ONEBOT_BASE_URL` / `ONEBOT_TOKEN` / `ONEBOT_SELF_ID` | 是 | NapCat 地址与鉴权 |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | 首启 | 后台账号；仅首次创建时生效 |
| `APP_JWT_SECRET` | 是 | JWT 签名密钥（32 字节随机） |
| `APP_DEBUG_ENABLED` | 否 | 调试聊天接口，生产必须 `false` |
| `EMOTION_ENABLED` | 否 | 情绪表达开关 |

---

## 5. nginx

复用现有 `services.fanhua.moe` 站点，只加一段：

```nginx
location ^~ /gf/ {
    limit_req zone=gf_limit burst=40 nodelay;
    limit_req_status 429;
    proxy_pass http://127.0.0.1:60001;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_read_timeout 120s;
    client_max_body_size 10m;
}
```

限流 zone 定义在 `/etc/nginx/conf.d/gf-limit.conf`：

```nginx
limit_req_zone $binary_remote_addr zone=gf_limit:10m rate=20r/s;
```

修改前先备份，改后必须 `nginx -t && systemctl reload nginx`。

---

## 6. 更新发布

```bash
# 本地：构建 + 上传 + 远程重建（脚本已封装健康检查）
pwsh -File scripts/deploy.ps1
```

手动流程：

```bash
scp girlfriend-server/target/girlfriend-server-0.1.0-SNAPSHOT.jar girlfriend:~/projects/girlfriend/deployment/app.jar
ssh girlfriend 'cd ~/projects/girlfriend/deployment && docker compose up -d --build app'
curl -s https://services.fanhua.moe/gf/api/v1/system/health
```

---

## 7. 回滚

| 场景 | 操作 |
|---|---|
| 应用发布回滚 | 保留上一个 jar，重新上传并 `docker compose up -d --build app` |
| 数据库回滚 | `scripts/restore.sh <备份文件> --yes` 后重启 app |
| 协议端回滚 | `docker compose --profile qq stop napcat` + 把 `GATEWAY_TYPE` 改回 `mock` |

---

## 8. 资源限制

| 容器 | 上限 | 实际 |
|---|---|---|
| girlfriend-app | 768 MB | ~247 MB |
| girlfriend-mysql | 800 MB | ~298 MB |
| girlfriend-napcat | 512 MB | ~208 MB |

宿主机上还运行 Mailu（约 1.2 GB）。**不要**擅自调高上限或新增容器，先看 `free -m`。

---

## 9. 记忆服务部署（Project Memory，2026-11-18 新增）

### 9.1 新增组件

| 容器 | 镜像 | 端口 | 内存 |
|---|---|---|---|
| `girlfriend-memory` | 本地构建 `girlfriend-memory:p3`（`../girlfriend-memory`） | 无（内网 8100） | 450m |
| `girlfriend-qdrant` | `qdrant/qdrant:v1.12.4` | 无（内网 6333） | 200m |

两者都在 compose 的 `memory` profile 里，默认不随 `up` 启动：

```bash
docker compose --profile memory up -d --build qdrant memory-service
```

### 9.2 必需环境变量（写入服务器 `.env`）

| 变量 | 说明 |
|---|---|
| `MEMORY_DB_PASSWORD` | `memory_service` 账号密码（表级授权，见 `scripts/memory-grants.sql`） |
| `MEMORY_SERVICE_TOKEN` | app ↔ memory-service 的 Bearer 令牌 |
| `MEMORY_EMBEDDING_MODEL` | 默认 `BAAI/bge-small-zh-v1.5` |
| `MEMORY_EMBEDDING_DIMS` | 默认 `512` |
| `MEMORY_TAG` | 镜像标签 |

app 侧由 compose 注入：`APP_MEMORY_REMOTE_ENABLED` / `BASE_URL` / `TOKEN` / `TIMEOUT_MS` / `APP_TOOLS_ENABLED`。

### 9.3 模型文件

首次部署需把模型放到 `deployment/data/memory/models/bge-small-zh-v1.5/`：

```bash
# 在能访问 hf-mirror 的机器上下载
curl -L https://hf-mirror.com/Xenova/bge-small-zh-v1.5/resolve/main/onnx/model.onnx -o model.onnx
curl -L https://hf-mirror.com/Xenova/bge-small-zh-v1.5/resolve/main/tokenizer.json -o tokenizer.json
# 上传后修正属主（容器内 uid 10002）
sudo chown -R 10002:10002 deployment/data/memory
```

### 9.4 迁移与授权顺序

1. 部署新 app（Flyway 自动执行 V5/V6，建 `memory_*` 表）；
2. 执行 `scripts/memory-grants.sql` 创建 `memory_service` 账号；
3. `docker compose --profile memory up -d --build qdrant memory-service`；
4. 验证 `/health` 与后台「记忆」页。

顺序不能颠倒：表不存在时表级授权会失败。
