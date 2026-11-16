#!/usr/bin/env bash
# 在服务器上执行：构建镜像并重启应用
# 用法：~/projects/girlfriend/scripts/deploy.sh
set -euo pipefail

cd "$(dirname "$0")/../deployment"

if [ ! -f .env ]; then
  echo "[ERROR] 缺少 .env，请先复制 .env.example 并填写" >&2
  exit 1
fi

if [ ! -f app.jar ]; then
  echo "[ERROR] 缺少 app.jar，请先上传构建产物" >&2
  exit 1
fi

echo "[1/4] 构建镜像"
docker compose build app

echo "[2/4] 启动/更新容器"
docker compose up -d

echo "[3/4] 等待健康检查"
for i in $(seq 1 24); do
  if curl -sf http://127.0.0.1:60001/gf/api/v1/system/health > /dev/null 2>&1; then
    echo "     OK（${i} 次尝试）"
    break
  fi
  [ "$i" -eq 24 ] && { echo "[ERROR] 健康检查超时" >&2; docker compose logs --tail=50 app; exit 1; }
  sleep 5
done

echo "[4/4] 状态"
docker compose ps
curl -s http://127.0.0.1:60001/gf/api/v1/system/health
echo
