#!/usr/bin/env bash
# Бэкап Postgres из контейнера инфраструктуры.
# Пример:
#   POSTGRES_CONTAINER=postgres POSTGRES_USER=aikeybot POSTGRES_DB=aikeybot #   BACKUP_DIR=$HOME/backups/aikeybot bash backend/scripts/backup_db.sh
set -euo pipefail

CONTAINER="${POSTGRES_CONTAINER:-postgres}"
DB_USER="${POSTGRES_USER:-aikeybot}"
DB_NAME="${POSTGRES_DB:-aikeybot}"
DIR="${BACKUP_DIR:-$HOME/backups/aikeybot}"

mkdir -p "$DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="$DIR/aikeybot-$STAMP.dump"

docker exec "$CONTAINER" pg_dump -U "$DB_USER" -d "$DB_NAME" -Fc > "$FILE"
SIZE="$(du -h "$FILE" | cut -f1)"
echo "OK: $FILE ($SIZE)"

# Ротация: оставляем 14 последних дампов.
ls -1t "$DIR"/aikeybot-*.dump 2>/dev/null | tail -n +15 | xargs -r rm -f
