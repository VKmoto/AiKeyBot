#!/usr/bin/env bash
# Проверка бэкапа без риска для прода: восстановить дамп в отдельную БД,
# посчитать ключевые таблицы и удалить временную БД.
#   POSTGRES_CONTAINER=postgres POSTGRES_USER=aikeybot #   bash backend/scripts/verify_backup.sh /path/to/aikeybot-....dump
set -euo pipefail

FILE="${1:-}"
[ -f "$FILE" ] || { echo "Укажите существующий .dump файл" >&2; exit 1; }

CONTAINER="${POSTGRES_CONTAINER:-postgres}"
DB_USER="${POSTGRES_USER:-aikeybot}"
TMP_DB="aikeybot_restore_check_$(date +%s)"

cleanup() {
  docker exec "$CONTAINER" psql -U "$DB_USER" -d postgres -c "DROP DATABASE IF EXISTS $TMP_DB;" >/dev/null 2>&1 || true
}
trap cleanup EXIT

docker exec "$CONTAINER" psql -U "$DB_USER" -d postgres -c "CREATE DATABASE $TMP_DB;"
docker exec -i "$CONTAINER" pg_restore -U "$DB_USER" -d "$TMP_DB" --no-owner < "$FILE"

echo "Проверка таблиц в восстановленной БД:"
docker exec "$CONTAINER" psql -U "$DB_USER" -d "$TMP_DB" -c   "SELECT 'users' AS table, count(*) FROM users
   UNION ALL SELECT 'devices', count(*) FROM devices
   UNION ALL SELECT 'payments', count(*) FROM payments
   UNION ALL SELECT 'telegram_updates', count(*) FROM telegram_updates
   UNION ALL SELECT 'outbox_messages', count(*) FROM outbox_messages;"

echo "OK: бэкап восстановлен во временную БД и проверен."
