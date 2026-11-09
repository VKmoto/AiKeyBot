# Runbook эксплуатации AiKeyBot

Короткие действия для дежурного. Все команды — на VPS в `~/apps/aikeybot`, если не
указано иное.

## 1. Деплой и проверка

```bash
cd ~/apps/aikeybot
git fetch --prune origin main && git reset --hard origin/main
docker compose up -d --build
docker compose ps
curl -s https://aikeybot.ru/ready
```

Ожидаемо: `backend` — `healthy`, `worker` — `running`, `/ready` — все checks `ok`.

Если контейнер не стал healthy: `docker compose logs --tail=100 backend`.
Если не поднялся worker: `docker compose logs --tail=100 worker`.

## 2. Бэкап БД

```bash
cd ~/apps/aikeybot
POSTGRES_CONTAINER=postgres POSTGRES_USER=aikeybot POSTGRES_DB=aikeybot BACKUP_DIR=$HOME/backups/aikeybot bash backend/scripts/backup_db.sh
```

Дампы `pg_dump -Fc`; храним минимум 14 дней, желательно — вне VPS
(S3/Selectel Object Storage). Проверка восстановления — раз в месяц.

Автоматизация (systemd, ежедневно в 03:30):

```bash
cd ~/apps/aikeybot
bash backend/scripts/install_backup_timer.sh
systemctl status aikeybot-backup.timer --no-pager
journalctl -u aikeybot-backup.service -n 50 --no-pager   # после ночи
```

Каталог и параметры БД переопределяются переменными `BACKUP_DIR`,
`POSTGRES_CONTAINER`, `POSTGRES_USER`, `POSTGRES_DB`.

## 3. Восстановление (учебное или аварийное)

Учебное — на отдельной БД, не на проде:

```bash
# 1) создать пустую test-базу
docker exec postgres psql -U aikeybot -c "CREATE DATABASE aikeybot_restore;"
# 2) восстановить
FORCE=1 POSTGRES_CONTAINER=postgres POSTGRES_USER=aikeybot POSTGRES_DB=aikeybot_restore   bash backend/scripts/restore_db.sh $HOME/backups/aikeybot/aikeybot-....dump
# 3) проверить ключевые таблицы
docker exec postgres psql -U aikeybot -d aikeybot_restore -c "select count(*) from devices;"
```

Аварийное восстановление прода — только после остановки backend/worker и с
подтверждением владельца. `restore_db.sh` требует `FORCE=1` и использует
`pg_restore --clean --if-exists`.

### 3.1. Чек-лист учебного восстановления (раз в месяц)

- [ ] Создан свежий дамп `backup_db.sh`, файл не пустой.
- [ ] `verify_backup.sh` восстановил его во временную БД без ошибок.
- [ ] Ключевые таблицы непустые: `users`, `devices`, `payments`,
      `telegram_updates`, `outbox_messages`.
- [ ] Числа сопоставимы с продом (с учётом времени создания дампа).
- [ ] Временная БД удалена, прод не тронут.
- [ ] Результат и время проверки записаны в задачу/журнал.
- [ ] Дампы старше 14 дней удалены, последний — скопирован вне VPS.

```bash
cd ~/apps/aikeybot
POSTGRES_CONTAINER=postgres POSTGRES_USER=aikeybot \
  bash backend/scripts/verify_backup.sh $HOME/backups/aikeybot/<дамп>.dump
```

## 4. Откат релиза

1. Определить предыдущий рабочий коммит/образ:
   ```bash
   docker image ls | grep aikeybot-backend | head
   git log --oneline -5
   ```
2. Откатить код (владелец):
   ```bash
   cd ~/apps/aikeybot
   git reset --hard <previous-commit>
   docker compose up -d --build
   ```
3. Если новая миграция уже применилась и несовместима — восстановить БД из дампа
   (п. 3) **до** запуска старого кода. Автоматического `alembic downgrade` в
   деплое нет специально: откат схемы — осознанное ручное решение.
4. Проверить `/ready`, `/health`, ключевые сценарии (клавиатура, оплата).

## 5. Инциденты

### 5.1. `/ready` показывает `redis: unavailable`
Сервис работает (rate limit в памяти). Проверить:
```bash
docker exec redis redis-cli ping
docker compose exec -T backend printenv REDIS_PASSWORD | wc -c   # только длина
```
Если Redis без пароля — очистить `REDIS_PASSWORD`/`REDIS_URL` в `.env`; если с
паролем — значения должны совпадать. После правки `docker compose up -d --force-recreate`.

### 5.1.1. Клиенты получают 429 (rate limit)

Лимит общий для воркеров и живёт в Redis. Смотреть:
```bash
docker compose exec -T backend python -c "import asyncio; from redis.asyncio import Redis; from app.core.config import settings; print(asyncio.run(Redis.from_url(settings.redis_url).ping()))"
```
Если Redis недоступен, лимит works в памяти процесса — это не ошибка. Точечные
лимиты: `stt` 10/мин, `template` 20/мин, `ai-check` 10/мин, `register` 20/час на IP.
При необходимости лимиты меняются в `api/security.py` (значения у декораторов).

### 5.2. Worker не обрабатывает updates
```bash
docker compose ps worker
docker compose logs --tail=100 worker
docker compose exec -T backend python - <<'PY'
import asyncio
from sqlalchemy import func, select
from app.core.db import async_session
from app.models.database import TelegramUpdate, OutboxMessage
async def main():
    async with async_session() as s:
        print("pending updates:", await s.scalar(select(func.count()).select_from(TelegramUpdate).where(TelegramUpdate.status == "pending")))
        print("outbox pending:", await s.scalar(select(func.count()).select_from(OutboxMessage).where(OutboxMessage.status == "pending")))
asyncio.run(main())
PY
```
Если таблицы копят `failed` — смотреть `last_error`; после исправления перевести
в `pending` вручную:
```sql
UPDATE telegram_updates SET status='pending', next_attempt_at=NULL WHERE status='failed';
```

### 5.3. SSH не пускает
Сначала проверить, что сайт жив (`/health`). Если жив — это fail2ban/лимит:
подождать 10–15 минут, зайти с другой сети, в панели хостинга проверить
`fail2ban-client status sshd` и `systemctl status ssh`.

### 5.4. AI-функции не работают
`/ready` покажет `ai: ok`, но провайдер может отдавать 5xx: смотреть
`docker compose logs backend | grep -i ai`. Circuit breaker отключает провайдера
на `AI_BREAKER_RECOVERY_SECONDS`; проверить fallback-ключ.

## 6. Плановые проверки

* раз в неделю: `/ready`, `docker compose ps`, диск `df -h`, память `free -h`;
* раз в месяц: восстановление бэкапа на test-БД, ротация паролей/токенов,
  `pip-audit -r backend/requirements.txt` (или workflow **Dependency Audit**);
* перед рискованной миграцией: бэкап + проверка `alembic upgrade head` на копии.
