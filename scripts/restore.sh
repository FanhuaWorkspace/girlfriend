#!/usr/bin/env bash
# 恢复 MySQL（在服务器上执行）
# 用法：
#   scripts/restore.sh <backup.sql.gz> --database girlfriend_verify --yes   # 恢复到临时库验证
#   scripts/restore.sh <backup.sql.gz> --yes                                # 恢复覆盖生产库（危险）
set -euo pipefail

FILE="${1:-}"
shift || true
DATABASE=""
CONFIRM=""

while [ $# -gt 0 ]; do
  case "$1" in
    --database) DATABASE="$2"; shift 2 ;;
    --yes) CONFIRM="yes"; shift ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

if [ -z "$FILE" ] || [ ! -f "$FILE" ]; then
  echo "用法：restore.sh <backup.sql.gz> [--database NAME] --yes" >&2
  exit 2
fi
if [ "$CONFIRM" != "yes" ]; then
  echo "拒绝执行：恢复会覆盖数据，必须显式加 --yes" >&2
  exit 3
fi

DEPLOY_DIR="$(cd "$(dirname "$0")/../deployment" && pwd)"
cd "$DEPLOY_DIR"
# shellcheck disable=SC1091
set -a; . ./.env; set +a

TARGET="${DATABASE:-$DB_NAME}"
ROOT_PW="$DB_ROOT_PASSWORD"

echo "[1/3] 创建/重置目标库 $TARGET"
docker compose exec -T mysql mysql -uroot -p"$ROOT_PW" -e \
  "DROP DATABASE IF EXISTS \`$TARGET\`; CREATE DATABASE \`$TARGET\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"

echo "[2/3] 导入 $FILE"
gunzip -c "$FILE" | docker compose exec -T mysql mysql -uroot -p"$ROOT_PW" "$TARGET"

echo "[3/3] 校验"
docker compose exec -T mysql mysql -uroot -p"$ROOT_PW" -N -B -e \
  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$TARGET';" \
  | awk '{print "表数量: " $1}'

if [ "$TARGET" = "$DB_NAME" ]; then
  echo "已覆盖生产库，请重启应用：docker compose restart app"
fi
