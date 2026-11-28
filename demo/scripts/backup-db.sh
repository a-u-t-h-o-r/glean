#!/usr/bin/env bash
# 每日备份（todos-007 A40）：pg_dump 自定义格式 → demo/backup/，保留最近 7 份。
# 用法：bash demo/scripts/backup-db.sh
# 加到宿主 crontab（Linux/macOS）：
#   15 3 * * * cd /path/to/glean/demo && bash scripts/backup-db.sh >> backup/backup.log 2>&1
set -euo pipefail

CONTAINER="${GLEAN_DB_CONTAINER:-demo-db}"
DB_USER="${DB_USER:-glean}"
DB_NAME="${DB_NAME:-glean}"
KEEP="${KEEP:-7}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${BACKUP_DIR:-$SCRIPT_DIR/../backup}"
mkdir -p "$OUT_DIR"

STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="glean-$STAMP.dump"

# 先确认容器在跑，避免 crontab 静默失败
if ! docker ps --format '{{.Names}}' | grep -qx "$CONTAINER"; then
  echo "[$(date '+%F %T')] ERROR container $CONTAINER not running" >&2
  exit 1
fi

# pg_dump 在容器里执行，输出走 stdout 落到宿主文件（不依赖宿主装 psql）
docker exec -i "$CONTAINER" pg_dump -U "$DB_USER" -d "$DB_NAME" -Fc > "$OUT_DIR/$FILE"

SIZE="$(wc -c < "$OUT_DIR/$FILE")"
# 空 dump（0 字节）说明导出失败，别把它当备份
if [ "$SIZE" -lt 1024 ]; then
  echo "[$(date '+%F %T')] ERROR dump too small ($SIZE bytes): $FILE" >&2
  rm -f "$OUT_DIR/$FILE"
  exit 1
fi

echo "[$(date '+%F %T')] OK $FILE ($SIZE bytes)"

# 只留最近 KEEP 份（按文件名时间序，最旧的先删）
ls -1t "$OUT_DIR"/glean-*.dump 2>/dev/null | tail -n +$((KEEP + 1)) | while read -r old; do
  rm -f "$old"
  echo "[$(date '+%F %T')] pruned $(basename "$old")"
done

# 恢复示例：
#   docker exec -i demo-db pg_restore -U glean -d glean --clean --if-exists < backup/glean-YYYYmmdd-HHMMSS.dump
