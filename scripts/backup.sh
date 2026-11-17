#!/usr/bin/env bash
# 备份 MySQL（在服务器上执行）
# 用法：~/projects/girlfriend/scripts/backup.sh
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "$0")/../deployment" && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups/girlfriend}"
KEEP_DAYS="${KEEP_DAYS:-7}"
STAMP="$(date +%Y%m%d-%H%M%S)"

mkdir -p "$BACKUP_DIR"

cd "$DEPLOY_DIR"
# shellcheck disable=SC1091
set -a; . ./.env; set +a

OUT="$BACKUP_DIR/girlfriend-$STAMP.sql.gz"

echo "[1/3] dump $DB_NAME -> $OUT"
docker compose exec -T mysql mysqldump \
  -u"$DB_USER" -p"$DB_PASSWORD" \
  --single-transaction --routines --triggers --no-tablespaces \
  "$DB_NAME" | gzip -9 > "$OUT"

chmod 600 "$OUT"

echo "[2/3] 备份 .env（含密钥，权限 600）"
cp .env "$BACKUP_DIR/env-$STAMP.bak"
chmod 600 "$BACKUP_DIR/env-$STAMP.bak"

echo "[3/3] 清理 ${KEEP_DAYS} 天前的备份"
find "$BACKUP_DIR" -name 'girlfriend-*.sql.gz' -mtime +"$KEEP_DAYS" -delete
find "$BACKUP_DIR" -name 'env-*.bak' -mtime +"$KEEP_DAYS" -delete

echo "完成："
ls -lh "$OUT"
