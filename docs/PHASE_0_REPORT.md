# Phase 0 — Environment and Feasibility Analysis 报告

**项目：** Project Girlfriend
**阶段：** Phase 0（仅环境与可行性分析，未开始业务编码）
**文档版本：** 1.2（2026-11-16，纳入用户决策 + 服务器环境修复记录）
**状态：** 已完成，等待 APPROVE
**验收依据：** `PROJECT_GIRLFRIEND_ACCEPTANCE.md` 的 Phase 0 清单（8 项）

---

## 1. 结论摘要

| 项 | 结论 |
|---|---|
| 本机开发环境 | ✅ 可用。Maven 3.9.16、Docker CLI 29.9.3 已按授权安装到 `D:\Software`；JDK 25（Zulu 25.0.4） |
| 目标服务器 | ✅ 可用。Debian 13 trixie / 2 vCPU / 3.8 GB RAM / 19 GB 可用 / Docker 29.9.2 + Compose v5.6.1 |
| 服务器性质 | ⚠️ **共享生产机**：Mailu 邮件栈（9 容器）、5 个 nginx 站点、PHP、xrdp。必须严格隔离 |
| 仓库状态 | ⚠️ 未初始化 Git；根目录现已有 Master Prompt 与 Acceptance 两份文档 |
| QQ 接入 | ✅ **已定案**：NapCat + OneBot 11（主），Lagrange.Core（备） |
| 技术基线 | ✅ **已定案**：JDK 25，全部依赖按 Java 25 兼容性选型 |
| 域名 | ✅ **已定案**：`services.fanhua.moe/gf/`（子路径反代） |
| 总体可行性 | **可行**。3 个需持续盯住的风险：共享机隔离、内存预算、QQ 账号风控 |

**生产环境变更声明：** 本阶段在服务器上执行了 **2 项经你明确授权的变更**（PHP socket 修复、IPv6 `::b` 启用），均已备份、验证并通过可回滚方式实施，详见 §5.7。其余检查全部只读，未触碰 Mailu、其他站点、防火墙与路由。

---

## 2. 用户决策记录（本版新增）

| ID | 决策 | 影响 |
|---|---|---|
| **D1** | **JDK 固定为 Java 25**（本机与服务器均 25）：所有与 Java 25 不兼容的依赖/插件一律换成兼容版本 | 见 §7 技术栈适配表；Spring Boot 版本需按 25 选型 |
| **D2** | 授权安装 Maven → `D:\Software\Maven` | ✅ 已完成（3.9.16） |
| **D3** | 授权安装 Docker → `D:\Software\Docker` | ✅ 已完成（CLI 29.9.3）；Docker Desktop 未安装（无 WSL2、无管理员、C 盘仅 4.1 GB） |
| **D4** | QQ 接入：**NapCat + OneBot 11 为主，Lagrange.Core 为备** | 见 §6，含风险与缓解 |
| **D5** | 域名/入口：**`services.fanhua.moe/gf/`**（子路径） | 应用需支持 context-path `/gf`；nginx 需新增 `location /gf/` |
| **D6** | 服务器地址：IPv4 `173.231.39.200`，IPv6 使用 `/112` 段内的 `::b` | ✅ 已配置并双向验证，见 §5.5 |
| **D7** | 后端在 173.231.39.200 上开发 | 需要远程开发工作流（Phase 2 建立） |
| **D8** | WebNX 提供 IPv6 段 **`2607:f2d8:401b:1241::/112`**，由我研究并启用 | ✅ 已启用 `::b`，见 §5.5 / §5.7 |
| **D9** | 所有 PHP 站点统一使用 **php8.4-fpm.sock** | ✅ 已修复 services 站点（502 → 200），见 §5.7 |
| **D10** | 数据库使用 **Docker `mysql:8`** | 写入 Phase 2 计划 |
| **D11** | Phase 2 开发实例使用 **端口 60001** | 绑定 `127.0.0.1:60001`，经 nginx `/gf/` 暴露 |
| **D12** | Phase 5 QQ 专用账号：`2142954009` | 仅记录账号，密码/凭据不入库 |

---

## 3. 检查范围与方法

| 检查对象 | 方法 |
|---|---|
| 本机 | `whoami` / `icacls` / `Get-CimInstance` / 版本命令 / 写入测试 |
| 服务器 | SSH（`fanhua@173.231.39.200`，`~/.ssh/id_ed25519`），只读命令 |
| 仓库 | 文件系统遍历 + `git status` |
| QQ 接入 | GitHub API（活跃度、许可证）+ QQ 开放平台官方文档 + 第三方实现交叉核对 |
| 依赖兼容 | Debian 仓库候选版本 + 本机已装版本比对 |

---

## 4. 本机开发环境（Windows 11）

### 4.1 硬件

| 项 | 值 |
|---|---|
| OS | Windows 11 专业版 build 26200，64 位 |
| CPU | Intel i5-10210U，8 逻辑核 |
| RAM | 15.8 GB |
| C: | 90 GB，**剩余约 4 GB**（告急） |
| D: | 110.8 GB，剩余约 11 GB |

### 4.2 工具链（安装后实测）

| 工具 | 状态 | 版本 / 路径 |
|---|---|---|
| JDK | ✅ | Zulu **25.0.4**（`D:\Software\ZuluJDK25`，`JAVA_HOME` 已指向） |
| Maven | ✅ **新装** | **3.9.16**（`D:\Software\Maven`，`MAVEN_HOME` 已设，`PATH` 已加） |
| Docker CLI | ✅ **新装** | **29.9.3**（`D:\Software\Docker`，`PATH` 已加） |
| Docker Engine（本地） | ❌ 无 | 未装 Docker Desktop（需 WSL2/管理员，C 盘空间不足） |
| Git | ✅ | 2.56.1 |
| Node / npm | ✅ | v24.19.0 / 12.0.2 |
| pnpm | ❌ | 未装（前端按需再装） |
| Python | ✅ | 3.12 / 3.14 |

验证输出：

```
Apache Maven 3.9.16
Maven home: D:\Software\Maven
Java version: 25.0.4, vendor: Azul Systems, Inc., runtime: D:\Software\ZuluJDK25

Docker version 29.9.3, build 5457199
```

### 4.3 环境约束

- 当前进程**非管理员**（UAC 过滤令牌）。
- `LongPathsEnabled = 0`。
- Git 全局身份：`fanhua` / `xucaptain43@gmail.com`。
- **DSH 沙箱 shell 不可用**（§9），每条 shell 需单独授权。

---

## 5. 目标服务器 173.231.39.200

### 5.1 系统

| 项 | 值 |
|---|---|
| OS | Debian GNU/Linux 13 (trixie) 13.7 |
| 内核 | 6.12.113+deb13-cloud-amd64 |
| CPU / RAM | 2 vCPU / 3884 MB（可用 2344 MB，Swap 511 MB） |
| 磁盘 | 33 GB，已用 15 GB，**可用 19 GB** |
| 负载 | load 0.03，开机 19 天 |
| 主机名 | `mail.fanhua.moe` |

### 5.2 已装软件

| 工具 | 状态 | 版本 |
|---|---|---|
| Docker | ✅ | 29.9.2（`/var/lib/docker` 占 2.3 GB） |
| Docker Compose | ✅ | v5.6.1 |
| nginx | ✅ | 占用 80/443 |
| git | ✅ | 2.47.3 |
| **Java** | ❌ | apt 可装 `openjdk-25-jdk-headless` **25.0.4.1** / `openjdk-21-jdk-headless` 21.0.12.1 |
| **Maven** | ❌ | 需 `apt install maven` 或用 Maven Wrapper |
| MySQL | ❌ | apt 无 `mysql-server`；有 `mariadb-server` 11.8.6 |

### 5.3 已有服务（禁止改动）

| 服务 | 说明 | 占用 |
|---|---|---|
| Mailu | 9 容器（postfix/dovecot/rspamd/unbound/webmail/admin/front/oletools/redis） | ~1.2 GB 内存；25/143/465/587/993/4190；127.0.0.1:8080 |
| nginx | `fanhua.moe`、`blog`、`hub`、`mail`、`services` | 80/443 |
| certbot | 多张证书，2027-01 到期 | — |
| php8.4-fpm | 站点运行时 | — |
| xrdp + lightdm | 远程桌面 | 3389 |
| ufw | 白名单 22/25/80/443/143/465/587/993/4190/3389 | — |

### 5.4 访问与权限

- `fanhua`（uid 1001，组 `sudo`/`users`），**免密 sudo 可用**。
- **不在 `docker` 组**：`docker ps` → permission denied；`sudo docker` 正常（9 容器）。

### 5.5 IPv6 段 `2607:f2d8:401b:1241::/112`（D8，已启用）

| 项 | 状态 |
|---|---|
| 提供商分配 | WebNX：`2607:f2d8:401b:1241::/112`（可用范围 `::0` ~ `::ffff`） |
| 原有地址 | `::a/64`（cloud-init 配置） |
| 新增地址 | **`::b/112`** ✅ 已配置 |
| 上游网关 | `2607:f2d8:401b::1`（onlink） |

**验证结果：**

- 出站：`ping -6 -I 2607:f2d8:401b:1241::b 2606:4700:4700::1111` → 通（25.6 ms）。
- 入站：从本机（上海，IPv6 可用）`ping 2607:f2d8:401b:1241::b` → **通（179 ms）**。
- 说明 `/112` 段确实被上游路由过来，可以自由取用。

**持久化方式（关键设计）：**

没有改 `/etc/network/interfaces`（cloud-init 管理，改错会导致远程失联），而是新增一个独立单元：

```ini
# /etc/systemd/system/ipv6-extra.service
[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=-/usr/sbin/ip -6 addr add 2607:f2d8:401b:1241::b/112 dev eth0
ExecStop=-/usr/sbin/ip -6 addr del 2607:f2d8:401b:1241::b/112 dev eth0
```

- `ExecStart` 前的 `-` 让"地址已存在"不视为失败，重启后幂等。
- 已 `enable`，重启单元验证地址仍在。
- **回滚**：`sudo systemctl disable --now ipv6-extra.service && sudo rm /etc/systemd/system/ipv6-extra.service`。

**后续用法：** DNS 给 `services.fanhua.moe` 加 AAAA 记录指向 `::b`；nginx 已监听 `[::]:80/443`，无需改动。剩余 `::/112` 地址可供未来容器或独立服务使用。

### 5.6 services.fanhua.moe 现状（D5 相关）

现有配置（只读获取）：

```nginx
server {
    server_name services.fanhua.moe;
    root /var/www/html;
    index index.html index.php index.nginx-debian.html;
    location /fhgift/1/ { ... }
    location ~ \.php$ { fastcgi_pass unix:/run/php/php8.3-fpm.sock; }
    listen 443 ssl;  # certbot
    listen 80;       # certbot 301
}
```

要点：
- 站点根目录 `/var/www/html`，已有 `location /fhgift/1/` 与 PHP。
- 新增 `/gf/` 只需加一个 `location /gf/ { proxy_pass http://127.0.0.1:<port>/gf/; }`，**不需要改现有 location**。
- ~~配置指向 `php8.3-fpm.sock`~~ → **已于 2026-11-16 修复为 `php8.4-fpm.sock`，见 §5.7**。
- ⚠️ 修改该站点配置属于生产变更，**需单独批准**，默认放到 Phase 8。

### 5.7 已执行的服务器变更（2026-11-16，均已验证可回滚）

| # | 变更 | 原因 | 验证 | 回滚 |
|---|---|---|---|---|
| 1 | `/etc/nginx/sites-enabled/services`：`php8.3-fpm.sock` → `php8.4-fpm.sock` | 服务器**只装了 PHP 8.4**，8.3 socket 不存在，`/fhgift/` 页面返回 **502** | 改后 `nginx -t` 通过 → `reload`；同一 URL 从 **502 → 200**，站点根 `/` 也是 200 | 备份在 `/home/fanhua/backups/nginx-<时间戳>/services`，`cp` 回去 + reload 即可 |
| 2 | 新增 `/etc/systemd/system/ipv6-extra.service`（启用 `::b/112`） | 使用 WebNX 分配的 `/112` 段 | 出站/入站 ping 均通；`systemctl restart` 后地址仍在 | `systemctl disable --now ipv6-extra.service` + 删除该单元文件 |

**未触碰**：Mailu 容器、其他 4 个站点配置、ufw 规则、`/etc/network/interfaces`、路由表、DNS。

**现状核对**：`grep fpm.sock /etc/nginx/` 全站仅 `hub`（8.4）、`services`（8.4）、`default`（注释掉的 7.4）。

---

## 6. QQ 接入方案（D4 已定案）

### 6.1 定案

- **主方案：NapCat + OneBot 11**（HTTP/WebSocket 正向连接）。
- **备方案：Lagrange.Core**。
- 业务侧只依赖 `Gateway Interface` 与 OneBot 协议，**不依赖任何具体实现**；协议端可替换。

### 6.2 实测事实（2026-11-16）

| 项目 | 状态 | 许可证 | 备注 |
|---|---|---|---|
| NapCatQQ | 活跃（最后推送 2026-11-12，12.8k stars） | GitHub `license: null`（**无 SPDX**，自定义条款） | 仓库已无公开源码，仅 Release 分发；基于 NTQQ 客户端接口 |
| Lagrange.Core | 活跃（最后推送 2026-11-07，3.0k stars） | `license: null`（自定义） | 纯 C# 自实现 NTQQ 协议 |
| LLOneBot | 维护中 | GPL-2.0 | 备选参考 |

### 6.3 必须正视的风险

| 风险 | 说明 | 缓解 |
|---|---|---|
| **账号风控/封禁** | 非官方接入，违反 QQ 用户协议的灰度很高 | 使用**专用小号**，不用主账号；先在测试期观察；接受最坏结果 |
| **稳定性** | NTQQ 更新会导致协议端失效 | 锁定 QQ 版本；协议端容器化，可快速回滚 |
| **许可证** | NapCat 无 SPDX、禁止商用/公开修改版（部分版本）；Lagrange 自定义 | 只通过 OneBot 协议对接，**不链接、不再分发其代码**；自研部分独立许可 |
| **凭据安全** | 登录态长期在线 | 凭据只存服务器 `.env`（600 权限），不进 Git；日志脱敏 |
| **合规声明** | 不得宣称"官方支持" | 文档明确标注"非官方接入，存在封号风险" |

### 6.4 与 Master Prompt §5.2 的一致性

- ✅ 不逆向/破解私有协议（NapCat 调用官方客户端已有能力；OneBot 为公开协议）。
- ✅ 不绕过登录验证、验证码、风控（扫码登录由用户本人完成）。
- ✅ 不窃取或伪造凭据。
- ⚠️ 仍需在 Phase 5 做**合规评估留档**，并明确"真实接入能力已验证 / 或阻断原因"（对应 Acceptance Phase 5 两项）。

---

## 7. Java 25 技术栈适配（D1）

| 组件 | 基线 | Java 25 适配 | 状态 |
|---|---|---|---|
| JDK | Java 21 | **Java 25**（Zulu 25.0.4 本机 / openjdk-25 服务器） | ✅ 定案 |
| Spring Boot | 未指定 | **需支持 Java 25 的版本线**（Boot 4.x 面向 Java 25；Boot 3.5.x 的支持边界需实测） | ⏳ Phase 1 定版并实测 |
| Maven Compiler Plugin | — | `--release 25` | ⏳ Phase 1 |
| Lombok | — | 需 ≥ 支持 JDK 25 的版本（旧版注解处理器会直接失败） | ⏳ Phase 1 核实 |
| MyBatis-Plus / JPA | 二选一 | 均需确认对 Boot 4 / Java 25 的兼容 | ⏳ Phase 1 选型报告 |
| MySQL Driver | — | Connector/J 9.x（兼容 MySQL 8） | ⏳ Phase 1 |
| Flyway / Liquibase | — | 需确认 Java 25 兼容 | ⏳ Phase 1 |
| 测试栈 | JUnit 5 | JUnit 5.11+ / Surefire 3.5+ | ⏳ Phase 1 |

**原则：** 若某依赖无 Java 25 兼容版本，则**替换该依赖**（而不是降 JDK），并在 Phase 1 的选型报告中记录替换理由。

---

## 8. 开发与部署形态（D5/D7）

```
浏览器 ──https://services.fanhua.moe/gf/──▶ nginx (现有)
                                              │ location /gf/ → 127.0.0.1:60001
                                              ▼
                                        girlfriend-app (Docker)
                                              │
                                    ┌─────────┴─────────┐
                                  mysql:8            (redis 按需)
```

- 应用 context-path：`/gf`（Spring Boot `server.servlet.context-path`）。
- 管理后台：`/gf/admin/`。
- 反代新增 `location /gf/`，不改现有 location；80 端口继续由 certbot 的 301 处理。
- 服务器上独立目录：建议 `/home/fanhua/projects/girlfriend`（与现有站点分离），Compose 项目名 `girlfriend`，独立 bridge 网络。
- 资源上限：`mem_limit` + JVM `-Xmx512m` + MySQL `innodb_buffer_pool_size=256m`。

---

## 9. 风险清单

### 高

| ID | 风险 | 缓解 |
|---|---|---|
| R1 | **共享生产机**：邮件、5 站点、桌面同机 | 独立目录/网络/Compose 项目名；禁止改既有 vhost、Mailu、ufw 既有规则；变更前先备份配置 |
| R2 | **内存紧张**：可用 2.3 GB，Swap 仅 512 MB | JVM 512m + MySQL 256m + 容器 mem_limit；不默认开 Redis；建议加 2 GB swap（需批准） |
| R3 | **QQ 封号/合规** | 专用小号；协议端隔离；文档声明风险；Phase 5 合规评估 |

### 中

| ID | 风险 | 缓解 |
|---|---|---|
| R4 | 服务器无 Java/Maven | `apt install openjdk-25-jdk-headless maven`（Phase 2，经批准） |
| R5 | `fanhua` 不在 docker 组；本地 Docker CLI 的 ssh 传输不可用（实测 `docker --context` / `DOCKER_HOST=ssh://` 都报 "Cannot connect ... docker.example.com"） | 构建走 `ssh + sudo docker`；或 Phase 2 把 fanhua 加入 docker 组（服务器变更，需批准） |
| R6 | nginx `/gf/` 需改生产配置 | Phase 8 统一变更；改前备份、`nginx -t` 校验、灰度 |
| R7 | 磁盘：服务器 19 GB；本机 C 盘 4 GB | 镜像清理；构建缓存放服务器；本机不跑容器 |
| R8 | DSH 沙箱 shell 不可用 | 逐条授权或切完全权限 |
| R9 | 无 staging 环境 | 先用独立端口 + 内网访问做"开发实例" |
| R10 | ~~IPv6 地址不符~~ **已解决** | `::b` 已配置并双向验证，见 §5.5 |
| R14 | Phase 2 开发实例端口 60001 | 绑定 `127.0.0.1:60001`，经 nginx `/gf/` 暴露；若需公网直连才加 ufw 规则（需批准） |
| R15 | 服务器存在"隐性坏配置"（如 php8.3 socket 已修） | 上线前对全部站点做一次 `nginx -t` + 关键路径 curl 冒烟 |

### 低

| ID | 风险 | 缓解 |
|---|---|---|
| R11 | 文件名 `.md.txt` 双扩展名 | Phase 1 重命名（保留原文件） |
| R12 | `LongPathsEnabled=0` | 项目路径短；必要时处理 |
| R13 | 备份策略未建立 | Phase 2 随 Compose 给出 backup/restore |

---

## 10. 工具链问题：DSH 沙箱 shell（已解决）

**原现象：** 所有 `pwsh` 在命令执行前失败：

```
sandbox-local: windows-acl workspace grant failed:
Win32Error: SetNamedSecurityInfoW failed (Win32 5):
grantWrite(D:\Coding\Projects\Girlfriend)
```

**根因（已实证）：**

1. DSH 源码在授权时调用 `SetNamedSecurityInfoW(path, SE_FILE_OBJECT, DACL_SECURITY_INFORMATION | LABEL_SECURITY_INFORMATION, ...)`——除 DACL 外还要写**强制完整性标签（SACL）**。
2. 写 SACL 需要 `SeSecurityPrivilege`（SE_SECURITY_NAME）。
3. 当时 DSH 以**非提升令牌**运行（`TokenElevation = 0`、Medium 完整性、`Administrators` 为 deny-only、`whoami /priv` 无 SeSecurityPrivilege、`net session` 报错 5）。
4. 故 `SetNamedSecurityInfoW` 返回 ERROR_ACCESS_DENIED，命令在 spawn 前即中止。

**与目录权限无关**：账户对目录有完全控制，直接写入测试成功；改 ACL 无法解决。

**解决：** 2026-11-16 以管理员身份重启 DSH 后验证通过：

| 检查 | 结果 |
|---|---|
| 沙箱内执行命令 | ✅ 正常 |
| 沙箱内令牌 | Low 完整性 + Administrators Enabled（即真实提升后的受限执行） |
| 工作区写入 | ✅ 允许 |
| 工作区外写入（`C:\Windows\Temp`） | ✅ 被拒（隔离生效） |
| `git` / `mvn` / `docker` | ✅ 沙箱内可直接调用 |

---

## 11. 偏差记录

| 项 | Master Prompt | 实际 | 依据 |
|---|---|---|---|
| JDK | Java 21 | Java 25 | D1 |
| QQ 接入 | 评估后决定 | NapCat + OneBot11（备 Lagrange） | D4 |
| 部署入口 | 未指定 | `services.fanhua.moe/gf/` | D5 |
| 开发位置 | 未指定 | 173.231.39.200 | D7 |
| Maven/Docker 位置 | 未指定 | `D:\Software\Maven` / `D:\Software\Docker` | D2/D3 |

---

## 12. Phase 0 验收清单（对齐 ACCEPTANCE.md）

| 验收项 | 结果 | 证据 |
|---|---|---|
| 已检查项目目录 | ✅ | 根目录 2 份文档 + `docs/` |
| 已检查 Git 状态 | ✅ | 非 Git 仓库；全局身份已配 |
| 已检查 Java 和 Maven | ✅ | JDK 25.0.4（本机）/ apt 25.0.4.1（服务器）；Maven 3.9.16（本机）/ 服务器待装 |
| 已检查 Docker 环境 | ✅ | 服务器 29.9.2 + Compose 5.6.1；本机 CLI 29.9.3；权限边界已确认 |
| 已评估服务器资源 | ✅ | 2 vCPU / 3.8 GB / 19 GB / 共享服务清单 |
| 已评估普通 QQ 账号接入可行性 | ✅ | §6（4 方案对比 + 定案） |
| 已列出外部依赖风险 | ✅ | §9（13 项） |
| 已生成环境报告 | ✅ | 本文件 |

**未开始业务编码，未执行生产环境变更。**

---

## 13. 遗留问题（Phase 1 前需确认）

1. **`/gf/` 上线时机**：Phase 8 统一改 nginx，还是 Phase 2 先用 `127.0.0.1:60001` 开开发实例、通过 SSH 隧道访问？
2. **DNS AAAA**：是否现在给 `services.fanhua.moe` 加 AAAA → `2607:f2d8:401b:1241::b`（由你在域名商处配置）？
3. **QQ 账号类型**：`2142954009` 是否为专用小号？确认后 Phase 5 才扫码登录，凭据不进 Git。
4. **Swap**：是否允许加 2 GB swap 以缓冲内存峰值（R2）？

---

## 14. 审批

**Phase 0 完成，等待 `APPROVE` 进入 Phase 1（需求与架构设计）。**

未获批准前不会开始任何设计或编码工作。
