#!/usr/bin/env bash
# Восстановление Postgres из дампа. ОПАСНО: перезаписывает схему и данные.
# Требует явного подтверждения FORCE=1.
#   FORCE=1 POSTGRES_CONTAINER=postgres POSTGRES_USER=aikeybot POSTGRES_DB=aikeybot #   bash backend/scripts/restore_db.sh /path/to/aikeybot-....dump
set -euo pipefail

if [ "${FORCE:-0}" != "1" ]; then
  echo "Отказано: восстановление перезапишет БД. Запустите с FORCE=1." >&2
  exit 1
fi

FILE="${1:-}"
[ -f "$FILE" ] || { echo "Укажите существующий .dump файл" >&2; exit 1; }

CONTAINER="${POSTGRES_CONTAINER:-postgres}"
DB_USER="${POSTGRES_USER:-aikeybot}"
DB_NAME="${POSTGRES_DB:-aikeybot}"

docker exec -i "$CONTAINER" pg_restore -U "$DB_USER" -d "$DB_NAME" --clean --if-exists < "$FILE"
echo "OK: восстановлено из $FILE"
