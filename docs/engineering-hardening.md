# Инженерное укрепление AiKeyBot

План повышения стабильности и стойкости к нагрузкам по мотивам статьи
«За пределами вайбкодинга». Документ фиксирует проблемы, решения, порядок работ и
критерии приёмки. Код меняется только по этому плану, поэтапно.

**Текущее состояние:** FastAPI + aiogram 3 + PostgreSQL + Redis на VPS 4 ГБ / 60 ГБ,
APK 0.18.1, бэкенд 0.21.1. Тестов — 137.

---

## 1. Где проект уже соответствует инженерной базе

* деньги — `Decimal`/`Numeric`, не float ([`backend/app/models/database.py`](../backend/app/models/database.py));
* время — UTC, без локальных зон;
* ключи устройств и токены хранятся хешами, не в открытом виде;
* Pydantic-валидация входных схем;
* fallback AI-провайдера и повтор без reasoning;
* ETag словарей, кэш APK, фоновый prefetch;
* CI собирает APK и гоняет тесты.

Это не переделываем. Ниже — то, что отделяет текущий проект от устойчивого
продакшена.

## 2. Риски и решения

### 2.1. Деньги и конкурентный доступ (P0)

| Риск | Где | Решение |
|---|---|---|
| Двойное продление PRO при повторном ResultURL | `api/payments.py` | блокировка строки заказа `SELECT … FOR UPDATE`, атомарный переход `pending → paid`, журнал `payment_events` |
| Двойное списание промокода | `api/keyboard.py` (`/promo/redeem`) | `FOR UPDATE` строки промокода + проверка под блокировкой |
| Гонка при `/owner/claim` | `api/keyboard.py` | advisory lock (Postgres) вокруг замены владельца |
| Гонка создания `Device` | несколько мест | upsert/повтор при `IntegrityError` |
| Потеря дедупликации Telegram | `main.py` (`_seen_update_ids`) | таблица `telegram_updates(update_id unique)` (Sprint 2) |
| Нет миграций | `core/db.py` | Alembic baseline, `alembic upgrade head` в деплое, без `DROP TABLE` на старте |

**Критерий приёмки:** два параллельных запроса ResultURL дают ровно одно
продление; два параллельных `promo/redeem` — один `200` и один `409`; после
рестарта повторное уведомление не меняет баланс.

### 2.2. Авторизация и IDOR (P0)

`/templates/sync` принимает только `X-Device-Id`. Нужно:

* обязательный `X-API-Key`, проверка `device_id` из ключа;
* замена набора шаблонов — в одной транзакции;
* лимит частоты на эндпоинт.

**Критерий приёмки:** запрос без ключа — `401`; чужой `device_id` — `403`;
параллельные синхронизации не оставляют частичный набор.

### 2.3. Асинхронность и I/O (P0–P1)

* `AsyncOpenAI` без таймаутов: нужен `connect=5s, read=30s`, `max_retries=0`,
  собственные повторы, семафор параллельности;
* синхронные `read_text`/`open` в async-обработчиках — в `asyncio.to_thread`;
* ETag словаря считать один раз при загрузке, а не на каждый запрос;
* лимит размера аудио и потоковая запись.

**Критерий приёмки:** зависший AI-провайдер не держит запрос дольше 60 секунд;
под 50 параллельными запросами память не растёт линейно; p95 AI-вызова
контролируется метрикой.

### 2.4. Rate limiting и защита публичных ручек (P0)

Сейчас лимитер в памяти процесса. Нужно:

* Redis fixed-window/token bucket по `X-API-Key` и по IP;
* fallback в память, если Redis недоступен (не ронять сервис);
* отдельные лимиты на `/register`, `/promo/redeem`, `/owner/claim`, `/stt`.

**Критерий приёмки:** при двух воркерах лимит общий; рестарт не сбрасывает
счётчики; при падении Redis сервис продолжает работать.

### 2.5. Health/ready (P1)

`/health` — liveness без зависимостей. `/ready` проверяет БД (`SELECT 1`),
Redis (если настроен) и наличие AI-конфига. Compose healthcheck — на `/ready`.

### 2.6. Наблюдаемость (P1, Sprint 2)

* JSON-логи с `request_id`, `trace_id`, латентностью и провайдером;
* метрики RED + p50/p95/p99, пул БД, ошибки AI/STT, outbox;
* алерты на 5xx, p95, диск, неудачный prefetch APK;
* OpenTelemetry — после появления коллектора.

### 2.7. Устойчивость внешних вызовов (P1, Sprint 2)

* единый `httpx.AsyncClient` с таймаутами и лимитами;
* exponential backoff + jitter, circuit breaker для AI/STT;
* transactional outbox для уведомлений и напоминаний;
* быстрый ack вебхука Telegram + воркер.

### 2.8. Архитектура и тесты (P2, Sprint 3)

* разнести `api/keyboard.py` на `api/` + `services/` + `repositories/`;
* интерфейсы AI/STT/платежей, инъекция зависимостей;
* Testcontainers (Postgres/Redis), тесты гонок, Hypothesis, k6;
* ADR в `docs/adr/`.

## 3. Sprint 1 — состав и приёмка

**Статус: выполнен (backend 0.22.0).** Все семь пунктов реализованы и покрыты
тестами; 144 теста зелёные. Дальше — Sprint 2 (outbox, логи, метрики,
circuit breaker, Testcontainers).


**Цель:** убрать денежные гонки, закрыть IDOR шаблонов, ввести миграции,
ограничить AI по времени и параллельности, добавить готовность и общий rate limit.

| # | Работа | Файлы | Приёмка |
|---|---|---|---|
| 1 | `PaymentEvent` + блокировки платежей | `models/database.py`, `api/payments.py`, `services/` | тест двух параллельных ResultURL: продление ровно один раз |
| 2 | Блокировки промокода и владельца | `api/keyboard.py`, `services/subscription.py` | тест двойного redeem: `200` + `409` |
| 3 | Авторизация `templates/sync` | `api/keyboard.py`, `services/templates.py` | `401` без ключа, `403` на чужой device, атомарная замена |
| 4 | Alembic baseline | `alembic.ini`, `migrations/`, `core/db.py`, deploy | `alembic upgrade head` на чистой БД; старт без `DROP TABLE`; тесты не ломаются |
| 5 | Таймауты AI + семафор | `core/ai.py`, `core/config.py` | таймаут-тест на «зависшем» клиенте; лимит параллельности |
| 6 | `/ready` + compose | `main.py`, `docker-compose.yml` | `/ready` = 200 при живой БД, 503 при мёртвой |
| 7 | Redis rate limit | `services/ratelimit.py`, `api/keyboard.py` | общий счётчик для двух экземпляров; fallback в память |

**Вне Sprint 1:** часть закрыта в Sprint 2 (дедупликация, outbox, логи,
метрики, circuit breaker); Testcontainers, race-тесты и рефакторинг
`keyboard.py` — Sprint 3.

**Sprint 2 — выполнен (backend 0.23.0):** durable-очередь Telegram
(`telegram_updates`), transactional outbox + воркер, быстрый ack вебхука,
JSON-логи с request_id, метрики RED/p50-p95-p99, circuit breaker AI/STT,
k6-скрипт. Testcontainers и расширенные race-тесты — следующий шаг.


## 3.1 Sprint 3 — выполнен частично

* ADR (границы модулей, AI-провайдеры, outbox, миграции/откат) — `docs/adr/`.
* Runbook с бэкапом, восстановлением и откатом — `docs/runbook.md`, скрипты в
  `backend/scripts/`.
* Логика шаблонов вынесена в `app/services/templates.py` (первый шаг
  развязывания `keyboard.py`).
* Race-тест промокодов на реальном Postgres (Testcontainers/skip) и
  property-тесты подписки (Hypothesis/skip) — в `backend/tests/`.
* Dependabot для pip/actions/docker; dev-зависимости — `requirements-dev.txt`.
* Осталось: вынести устройства/AI-фичи, OpenTelemetry, полный lockfile.

## 3.2 Sprint 4 — выполнен частично

* Device/tariff-логика вынесена в `app/services/devices.py`; `keyboard.py`
  сократился примерно на 250 строк, тесты используют прежние имена через импорт.
* Postgres: `pool_pre_ping`, размеры пула, `pool_recycle`, `statement_timeout`
  и `application_name` (настройки `DB_*`).
* `backend/scripts/verify_backup.sh` — восстановление дампа в временную БД и
  проверка ключевых таблиц.
* ADR 0005 и `audit_dependencies.sh`; Dependabot уже ограничен.
* Осталось: полный lockfile, OpenTelemetry, дальнейшее разбиение `keyboard.py`.

## 3.3 Sprint 5 — выполнен

* AI-фичи (орфография, перевод, стилизация, быстрые ответы, промпт-шаблоны)
  вынесены в `app/services/ai_features.py`; вызов модели передаётся функцией
  `complete`, поэтому сервис тестируется без сети.
* `api/keyboard.py` сократился до ~960 строк (с 1150 в начале Sprint 3).
* Добавлены unit-тесты промптов и разбора ответов; 165 passed, 2 skipped.
* Осталось: OpenTelemetry и дальнейшее сужение API-слоя.

## 3.4 Sprint 6 — выполнен (Operational closeout)

* Lockfile: workflow `.github/workflows/lockfile.yml` генерирует
  `backend/requirements.lock` через `pip-compile --generate-hashes` и коммитит его;
  CI и Docker используют lock, пока он содержит пакеты, иначе — requirements.txt.
* `/metrics` показывает состояние очередей: `telegram_updates`/`outbox_messages`
  по статусам и возраст старейшей pending-задачи.
* `install_backup_timer.sh` — systemd-таймер ежедневного бэкапа в 03:30.
* В runbook добавлен чек-лист учебного восстановления.



## 3.5 Sprint 7 — безопасность (выполнен)

* Security headers, HSTS за HTTPS, CSP с исключением Swagger.
* CORS-allowlist вместо `*`.
* Точечные rate limit на AI/STT/шаблоны/платежи/регистрацию/APK.

## 4. Порядок и критерии готовности

1. Каждая работа — отдельный коммит с тестом.
2. Перед коммитом: `APP_ENV=testing python -m pytest tests -q` — зелёный.
3. `alembic upgrade head` проверяется на пустой SQLite/Postgres.
4. Обратная совместимость API клавиатуры: схемы ответов не меняются без
   необходимости; при изменении — обновить `USER_GUIDE.md`/`CHANGELOG.md`.
5. Ветка `main`, пуш — только владелец.

## 5. Ёмкость VPS (4 ГБ)

* один uvicorn-воркер; фоновые задачи — отдельным лёгким процессом (Sprint 2);
* Postgres: `shared_buffers=256MB`, `max_connections=50`, `statement_timeout=5s`;
* Redis: `maxmemory 128mb`, `noeviction` для лимитов/кэшей;
* Docker: лимиты памяти, ротация логов, swap 2 ГБ;
* локальный Whisper/LLM не запускаем — только РФ-облако.
