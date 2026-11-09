#!/usr/bin/env bash
# Ставит systemd-таймер ежедневного бэкапа AiKeyBot.
# Запуск: bash backend/scripts/install_backup_timer.sh
# Переопределить: APP_DIR, BACKUP_DIR, POSTGRES_CONTAINER/USER/DB.
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/apps/aikeybot}"
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups/aikeybot}"
PG_CONTAINER="${POSTGRES_CONTAINER:-postgres}"
PG_USER="${POSTGRES_USER:-aikeybot}"
PG_DB="${POSTGRES_DB:-aikeybot}"

if [ ! -f "$APP_DIR/backend/scripts/backup_db.sh" ]; then
  echo "Не найден $APP_DIR/backend/scripts/backup_db.sh" >&2
  exit 1
fi

SUDO=""
[ "$(id -u)" -ne 0 ] && SUDO="sudo"

$SUDO tee /etc/systemd/system/aikeybot-backup.service >/dev/null <<EOF
[Unit]
Description=AiKeyBot PostgreSQL backup
After=docker.service
Requires=docker.service

[Service]
Type=oneshot
User=$USER
WorkingDirectory=$APP_DIR
Environment=POSTGRES_CONTAINER=$PG_CONTAINER
Environment=POSTGRES_USER=$PG_USER
Environment=POSTGRES_DB=$PG_DB
Environment=BACKUP_DIR=$BACKUP_DIR
ExecStart=/usr/bin/env bash $APP_DIR/backend/scripts/backup_db.sh
EOF

$SUDO tee /etc/systemd/system/aikeybot-backup.timer >/dev/null <<'EOF'
[Unit]
Description=Daily AiKeyBot backup

[Timer]
OnCalendar=*-*-* 03:30:00
Persistent=true

[Install]
WantedBy=timers.target
EOF

$SUDO systemctl daemon-reload
$SUDO systemctl enable --now aikeybot-backup.timer
$SUDO systemctl list-timers aikeybot-backup.timer --no-pager || true
echo "OK: бэкап ежедневно в 03:30, каталог $BACKUP_DIR"
