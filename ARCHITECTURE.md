# Архитектура проекта AiKeyBot

> Простой и подробный разбор того, как устроен проект. Написано так, чтобы было
> понятно человеку, который только учится программировать. Незнакомые слова —
> в [словаре терминов](#10-словарь-терминов) в конце.

---

## 1. Что это за проект одной фразой

AiKeyBot — это **две программы, которые работают вместе**, чтобы специалист
(эксперт, продавец) меньше времени тратил на переписку:

1. **Клавиатура для Android** — помогает писать: исправляет ошибки, переводит,
   подсказывает слова, распознаёт голос, подставляет шаблоны.
2. **Сервер и Telegram-бот** — «мозг»: хранит данные, ходит в нейросети, принимает
   оплату и отвечает клиентам в Telegram Business от имени владельца.

Клавиатура не знает, какая именно нейросеть используется. Она спрашивает сервер:
«поправь текст», а сервер сам решает, к какому провайдеру обратиться.

---

## 2. Главные части (вид сверху)

```
┌─────────────────────────────┐          ┌──────────────────────────────────┐
│  📱 Android-клавиатура       │          │  🧠 Backend (сервер, Python)      │
│  (папка keyboard/)           │  HTTP    │  (папка backend/)                │
│  Kotlin + Jetpack Compose    │ ───────► │  FastAPI + aiogram + SQLAlchemy  │
│  — ввод текста, подсказки    │ ◄─────── │  — бизнес-логика, БД, оплата     │
└─────────────────────────────┘   JSON   └───────────────┬──────────────────┘
                                                         │
                       ┌─────────────────────────────────┼─────────────────────────────┐
                       │                                 │                             │
              ┌────────▼────────┐              ┌─────────▼─────────┐         ┌─────────▼─────────┐
              │  PostgreSQL     │              │  Redis            │         │  AI/STT-провайдер  │
              │  данные, деньги │              │  rate limit, кэш  │         │  NeuralDeep и др.  │
              └─────────────────┘              └───────────────────┘         └───────────────────┘
                                                         │
                                              ┌──────────▼──────────┐
                                              │  worker (отдельный  │
                                              │  контейнер):        │
                                              │  Telegram updates,  │
                                              │  outbox, уведомления│
                                              └─────────────────────┘
```

Проще:

* **Клавиатура** — «руки»: то, что видит пользователь.
* **Backend** — «мозг»: API, бот, база, платежи.
* **Worker** — «курьер»: забирает отложенные задачи (сообщения Telegram, события
  оплаты) и выполняет их, чтобы не задерживать ответ пользователю.

---

## 3. Карта репозитория (что где лежит)

```
AiKeyBot/
├── backend/                          ← сервер на Python
│   ├── app/
│   │   ├── api/                      ← HTTP-слой: только приём запросов и ответы
│   │   │   ├── keyboard.py           ← эндпоинты клавиатуры (текст, голос, статус…)
│   │   │   ├── payments.py           ← уведомления Робокассы
│   │   │   └── site.py               ← лендинг, /manual, /legal, /download/apk
│   │   ├── services/                 ← доменная логика, без FastAPI
│   │   │   ├── devices.py            ← ключи устройств, владелец, PRO-кэш, токены
│   │   │   ├── ai_features.py        ← промпты AI: орфография, перевод, стили, ответы
│   │   │   ├── templates.py          ← синхронизация шаблонов клавиатуры
│   │   │   ├── billing.py            ← продление PRO и журнал платёжных событий
│   │   │   ├── outbox.py             ← постановка событий в transactional outbox
│   │   │   ├── subscription.py       ← тарифы, секреты, расчёт дат
│   │   │   ├── payments.py           ← подписи и ссылки Робокассы (без HTTP)
│   │   │   ├── ratelimit.py          ← Redis rate limit + fallback в память
│   │   │   ├── app_release.py        ← последний APK из GitHub Releases + кэш
│   │   │   ├── builtins.py           ← 13 встроенных команд на открытых API
│   │   │   ├── crypto.py             ← таблица курсов криптовалют
│   │   │   ├── landing.py            ← HTML лендинга и страниц документов
│   │   │   └── markdown_lite.py      ← Markdown → HTML для /manual и /legal
│   │   ├── core/                     ← инфраструктура
│   │   │   ├── config.py             ← настройки из .env
│   │   │   ├── db.py                 ← пул подключений, сессии, миграции
│   │   │   ├── ai.py                 ← AI-роутер: таймауты, fallback, breaker
│   │   │   ├── breaker.py            ← circuit breaker
│   │   │   ├── logging.py            ← JSON-логи и request_id
│   │   │   └── metrics.py            ← счётчики и гистограмма для /metrics
│   │   ├── bot/
│   │   │   └── bot.py                ← aiogram: бизнес-ответы, команды, кнопки
│   │   ├── models/
│   │   │   └── database.py           ← таблицы SQLAlchemy
│   │   ├── worker.py                 ← фоновый воркер (Telegram updates + outbox)
│   │   ├── main.py                   ← точка входа FastAPI + lifespan
│   │   └── data/                     ← словари и кэш APK (в git не входят)
│   ├── migrations/                   ← Alembic-миграции схемы БД
│   │   └── versions/                 ← 0001_baseline, 0002_sprint2
│   ├── scripts/                      ← backup/restore/verify/audit
│   ├── tests/                        ← pytest: API, деньги, воркер, метрики
│   ├── requirements.txt              ← production-зависимости (диапазоны версий)
│   ├── requirements.lock             ← точные версии и хэши (генерирует CI)
│   ├── requirements-dev.txt          ← тесты, Hypothesis, Testcontainers, pip-audit
│   └── Dockerfile                    ← образ; перед стартом делает alembic upgrade
│
├── keyboard/                         ← Android-клавиатура на Kotlin
│   ├── app/src/main/java/com/aikeybot/keyboard/
│   │   ├── AiKeyBoardService.kt       ← IME: ввод, подсказки, свайп, действия
│   │   ├── accessibility/…            ← чтение входящих сообщений (опционально)
│   │   ├── audio/VoiceRecorder.kt     ← запись голоса в WAV
│   │   ├── data/…                     ← настройки, шаблоны, языковые пакеты
│   │   ├── model/…                    ← раскладки, языки, правила текста
│   │   ├── network/ApiClient.kt       ← HTTP-клиент к серверу
│   │   └── ui/…                       ← Compose: клавиши, лента, шторки, настройки
│   └── app/src/test/…                 ← юнит-тесты раскладок, свайпа, текста
│
├── .github/workflows/
│   ├── ci.yml                        ← backend + Android тесты, pip check, аудит
│   ├── build-apk.yml                 ← сборка APK и GitHub Release по тегу
│   ├── deploy.yml                    ← выкладка backend+worker на VPS
│   ├── lockfile.yml                  ← генерирует и коммитит requirements.lock
│   └── dependency-audit.yml          ← weekly pip-audit
│
├── docker-compose.yml                ← backend + worker, сети internal/proxy
├── ARCHITECTURE.md                   ← этот файл
├── USER_GUIDE.md                     ← инструкция пользователя (сайт /manual)
├── MANUAL.md                         ← внутренняя настройка и эксплуатация
├── legal/                            ← политика, соглашение, согласие, оплата, ИИ
├── docs/
│   ├── adr/                          ← Architecture Decision Records (0001–0005)
│   ├── runbook.md                    ← деплой, бэкап, restore, rollback, инциденты
│   ├── engineering-hardening.md      ← план инженерного укрепления по спринтам
│   └── rf-ai-infrastructure.md       ← LLM/STT в РФ: варианты и переезд
├── tools/loadtest/k6.js              ← нагрузочный профиль k6
├── README.md                         ← общее описание
├── PROJECT_RULES.md                  ← правила разработки
└── CHANGELOG.md                      ← журнал изменений
```

---

## 4. Как части общаются

Клавиатура и сервер общаются **HTTP-запросами** в формате **JSON** — так же, как
браузер общается с сайтом, только вместо HTML приходит текст с данными.

### Пример: «поправь текст»

Клавиатура отправляет:

```json
POST /api/v1/keyboard/fix-spelling
X-API-Key: <персональный ключ устройства>

{ "text": "привет как дила" }
```

Сервер отвечает:

```json
{ "original": "привет как дила", "corrected": "Привет! Как дела?" }
```

### Зачем `X-API-Key`

Чтобы посторонний не тратил ваши деньги на нейросети, каждый запрос клавиатуры
несёт заголовок `X-API-Key` — **ключ конкретного устройства**. Он выдаётся на
`POST /keyboard/register` при первом запуске, хранится на телефоне, а в базе
лежит только его **хэш** (необратимая «подпись»). Сервер ищет хэш: нашёл —
обрабатывает, не нашёл — `401`.

Общих ключей в APK нет. Даже распаковав приложение, чужой ключ не получить.
В `APP_ENV=development` проверка отключается для удобной отладки; в
`production` (по умолчанию) — обязательна.

### Telegram: почему вебхук больше не отвечает сразу

Telegram ждёт ответ на вебхук несколько секунд. Если обрабатывать AI-ответ прямо
в вебхуке, Telegram решит, что сервер не ответил, и **пришлёт сообщение снова**.
Поэтому теперь схема такая:

```
Telegram ──► /bot/webhook ──► таблица telegram_updates ──► 200 OK
                                                   │
                                            worker ──► dp.feed_update ──► ответ клиенту
```

Вебхук только **записывает** update в базу и сразу отвечает. Обработка — в
отдельном контейнере `worker`. У `update_id` есть уникальный индекс, поэтому
повторная доставка не создаст дубль даже после рестарта.

---

## 5. Backend подробно

### 5.1. Слои: API → сервисы → база

Главное правило: **каждый слой знает только о своём**.

| Слой | Что делает | Чего не делает |
|---|---|---|
| `api/` | принимает HTTP, проверяет Pydantic-схемы, вызывает сервис, переводит ошибки в HTTP-коды | не содержит бизнес-правил и SQL |
| `services/` | доменные операции: оплата, подписка, шаблоны, AI-промпты | не знает про `Request`, заголовки и HTTP-коды |
| `core/` | инфраструктура: БД, настройки, AI-клиент, логи, метрики | не знает про конкретные эндпоинты |
| `models/` | описание таблиц | не содержит логики |

Пример: эндпоинт «исправить орфографию» в `api/keyboard.py` выглядит коротко:

```python
corrected = await ai_features.fix_spelling(payload.text, _ai_complete)
return SpellCheckResponse(original=payload.text, corrected=corrected)
```

* `ai_features.fix_spelling` знает **промпт** и как обрезать пробелы;
* `_ai_complete` — функция вызова модели (её можно подменить в тесте);
* HTTP-код `502` при ошибке провайдера формирует API-слой.

Такое разделение позволяет тестировать бизнес-логику без сети и без FastAPI.

### 5.2. FastAPI — «диспетчер заказов»

**Эндпоинт** — это адрес + метод. `GET` — прочитать, `POST` — отправить данные.
FastAPI вызывает нужную функцию и сериализует результат в JSON.

Основные эндпоинты:

| Эндпоинт | Что делает | Доступ |
|---|---|---|
| `POST /keyboard/fix-spelling` | исправить орфографию | ключ устройства |
| `POST /keyboard/translate` | перевести текст | ключ устройства |
| `POST /keyboard/stylize` | переписать в тоне | ключ + PRO |
| `POST /keyboard/smart-reply` | 3 варианта ответа | ключ устройства |
| `POST /keyboard/template` | встроенная команда или AI-промпт | ключ; промпт — PRO |
| `POST /keyboard/templates/sync` | заменить шаблоны устройства | ключ + совпадение `device_id` |
| `POST /keyboard/stt` | голос → текст | ключ + PRO |
| `GET /keyboard/status` | тариф, PRO до, AI доступен | ключ устройства |
| `POST /keyboard/ai-check` | реальный ping к модели | ключ устройства |
| `POST /keyboard/register` | выдать ключ устройства | без ключа, лимит по IP |
| `POST /keyboard/subscribe` | создать заказ PRO | ключ устройства |
| `POST /keyboard/subscribe/status` | забрать токен после оплаты | ключ устройства |
| `POST /keyboard/recover` | перенести PRO по коду | ключ устройства |
| `POST /payments/robokassa/result` | уведомление об оплате | подпись Робокассы |
| `GET /health` | процесс жив | без ключа |
| `GET /ready` | БД, Redis, AI готовы | без ключа |
| `GET /metrics` | метрики Prometheus | `X-Metrics-Token` или localhost |
| `GET /` | лендинг | без ключа |
| `GET /manual` | инструкция пользователя | без ключа |
| `GET /legal`, `/legal/{slug}` | юридические документы | без ключа |
| `GET /download/apk` | последняя сборка | без ключа |

Защита подключается через **зависимости** FastAPI:

* `verify_keyboard_access` — ключ устройства + rate limit;
* `require_pro` — активный PRO именно этого устройства.

### 5.3. AI-роутер и AI-фичи

`core/ai.py` — тонкая прослойка над `openai.AsyncOpenAI`. Провайдеры
(NeuralDeep, Selectel Token Factory, Cloud.ru, GigaChat) совместимы с OpenAI API,
поэтому меняются только `AI_BASE_URL`, ключ и имя модели.

Что важно внутри:

* **таймауты** на подключение/чтение и отдельный таймаут для STT;
* `max_retries=0` — повторы делает наш код, а не SDK;
* **семафор** `AI_MAX_CONCURRENCY` — не больше N одновременных запросов;
* **fallback** — второй провайдер, если основной вернул 5xx/429;
* **circuit breaker** — после серии ошибок провайдер временно отключается,
  чтобы не ждать таймаут на каждом запросе;
* защита от «пустого» ответа reasoning-моделей: повтор с суффиксом `-noreason`.

`services/ai_features.py` содержит **промпты** и разбор ответов. Функция вызова
модели передаётся параметром `complete`, поэтому сервис можно тестировать с
фейковой моделью.

### 5.4. База данных

SQLAlchemy + PostgreSQL в проде, SQLite локально. Таблицы:

| Таблица | Зачем |
|---|---|
| `User` | владелец Telegram-бота |
| `BusinessConnection` | подключение бизнес-аккаунта, пауза «владелец сам отвечает» |
| `BotSetting` | настройки автоответчика (по умолчанию выключен) |
| `KeyboardTemplate` | шаблоны, синхронизированные из клавиатуры |
| `DeviceLink` | связь `device_id` → пользователь бота |
| `PairingCode` | одноразовый код привязки (15 минут) |
| `DeviceApiKey` | хэш персонального ключа устройства |
| `Device` | устройство и дата окончания PRO |
| `DeviceToken` | хэш токена — доказательство PRO |
| `DeviceOverride` | принудительный тариф для разработки |
| `OwnerDevice` | устройство владельца |
| `OwnerClaimCode` | одноразовый код «стать владельцем» |
| `DeviceOrder` | заказ подписки PRO |
| `RecoveryCode` | код восстановления подписки |
| `PromoCode` | промокод на 30 дней |
| `Payment` | платежи (сумма `Decimal`, статус) |
| `PaymentEvent` | журнал уведомлений провайдера (идемпотентность) |
| `TelegramUpdate` | очередь обновлений Telegram |
| `OutboxMessage` | события, которые нельзя терять (например, оплата) |
| `Booking` | записи клиентов на услуги |

**Деньги — `Decimal`, а не `float`.** Иначе `0.1 + 0.2` даёт
`0.30000000000000004`, и баланс «плывёт».

**Схема меняется только миграциями Alembic.** `create_all` остался для
`development/testing`. На проде перед стартом выполняется `alembic upgrade head`.

`core/db.py` настраивает пул Postgres: `pool_pre_ping`, размеры пула,
`statement_timeout=5s` (зависший запрос не держит соединение вечно).

### 5.5. Платежи

1. Сервер создаёт заказ `DeviceOrder` и ссылку Робокассы с подписью.
2. Клиент платит.
3. Робокасса вызывает `/payments/robokassa/result`.
4. Сервер проверяет подпись и сумму, **блокирует строку заказа**
   (`SELECT ... FOR UPDATE`) и переводит `pending → paid`.
5. PRO продлевается через `services/billing.py`, пишется `PaymentEvent`.
6. В той же транзакции в `outbox_messages` ставится событие `payment_succeeded`.
7. Воркер отправляет уведомление владельцу.

Блокировка и `payment_events` защищают от двойного продления, если Робокасса
пришлёт одно и то же уведомление дважды.

### 5.6. Фоновый воркер и outbox

`app/worker.py` — отдельный процесс, запускается контейнером `worker`.

* **Telegram updates**: забирает `pending` из `telegram_updates`, отдаёт
  `dp.feed_update`, помечает `done` или `failed` с backoff.
* **Outbox**: забирает `pending` из `outbox_messages`, вызывает обработчик по
  `kind`, повторяет при ошибке.
* **recover_stuck**: при старте возвращает в `pending` задачи, застрявшие в
  `processing` после падения.

Outbox — это **транзакционная очередь**: событие пишется в ту же транзакцию, что
и бизнес-изменение. Если транзакция откатилась — события нет; если
закоммитилась — событие не потеряется, даже если процесс упал до отправки.

### 5.7. Наблюдаемость

* **JSON-логи**: `ts`, `level`, `logger`, `message`, `request_id`, `method`,
  `path`, `status`, `duration_ms`, исключение.
* **request_id**: middleware берёт `X-Request-ID` или генерирует UUID, кладёт в
  `contextvar`, возвращает в ответе.
* **`/metrics`**: счётчики `aikeybot_http_requests_total{method,path,status}` и
  гистограмма `aikeybot_http_request_duration_seconds`.
* **Очереди**: `aikeybot_queue_pending{queue,status}` и
  `aikeybot_queue_oldest_seconds{queue}` для `telegram_updates` и
  `outbox_messages` — видно, если worker встал или события копятся.
* **p50/p95/p99** считаются в Prometheus через `histogram_quantile` по бакетам.
* **Circuit breaker**: состояния Closed → Open → Half-open; после N ошибок
  быстрый отказ, затем одна пробная попытка.

### 5.8. Зависимости и lockfile

Проекту нужны сторонние библиотеки (FastAPI, aiogram, SQLAlchemy…). Они описаны
в `backend/requirements.txt` **диапазонами** («любая версия от и до»), чтобы не
обновлять их вручную каждый день.

Проблема: если завтра выйдет новая версия библиотеки, на вашей машине и на VPS
могут оказаться **разные** версии. Поэтому есть `requirements.lock` — файл с
**точными** версиями и хэшами всех зависимостей.

* `Lockfile` workflow запускается при изменении `requirements.txt` и вручную:
  `pip-compile --generate-hashes` обновляет lock и коммитит его.
* CI и Docker используют lock, если в нём есть пакеты; иначе — обычный
  `requirements.txt` (это «bootstrap», пока lock не сгенерирован).
* `requirements-dev.txt` — только для тестов и CI, в production-образ не попадает.
* Обновление делается в таком порядке: сначала `requirements.txt`, затем workflow
  пересобирает lock. Руками lock не редактируют.
* `pydantic` и `aiogram` — связанная пара: `aiogram 3.31` требует
  `pydantic < 2.14`, поэтому Dependabot не поднимает pydantic выше.

`pip-audit` ищет известные уязвимости, `pip check` — конфликты установленных
пакетов.

### 5.9. Безопасность

* **Security-заголовки** на всех ответах: `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`, CSP
  (`script-src 'none'`, стили с `'unsafe-inline'` — лендинг использует `<style>`).
  Swagger (`/docs`, `/redoc`, `/openapi.json`) исключён из CSP.
* **HSTS** добавляется только при HTTPS (или `X-Forwarded-Proto: https` от Nginx).
* **CORS** — только для браузерных страниц; список origin задаётся
  `CORS_ORIGINS` (по умолчанию `aikeybot.ru` и `www.aikeybot.ru`). Нативные
  приложения CORS не используют.
* **Точечные rate limit** поверх общего лимита 30/мин на ключ:
  `ai-check` 10/мин, `stt` 10/мин, `template` 20/мин, `places` 20/мин,
  `promo/redeem` 10/мин, `owner/claim` 5/мин, `subscribe`/`recover` 10/мин,
  `register` 20/час на IP, `/download/apk` 30/мин на IP.
* Лимиты считаются в Redis (общие для воркеров), при недоступном Redis — в памяти
  процесса; при превышении — `429` и `Retry-After`.

### 5.10. Сайт и APK


Лендинг (`services/landing.py`) — HTML/CSS, собранные в Python, без CDN.

Для поисковых и AI-краулеров есть `/bots` (HTML или Markdown), `/llms.txt`,
`/llms-full.txt`, `/robots.txt` и `/sitemap.xml`; JSON-LD и canonical
собираются в `services/geo.py`.
`/manual` рендерит `USER_GUIDE.md` через `services/markdown_lite.py` и строит
оглавление. `/legal` отдаёт документы из `legal/`.

APK сервер **скачивает** из GitHub Releases (ничего не публикует), кэширует в
томе `apk-cache` и обновляет фоном (`prefetch_loop`, `APK_REFRESH_HOURS`).
Кнопка «Скачать» показывается только когда файл уже лежит на сервере.

---

### 5.11. Бэкапы и эксплуатация

База данных — самое ценное, что есть на сервере. `pg_dump` делает снимок базы в
файл, из которого потом можно восстановиться.

* `backend/scripts/backup_db.sh` — делает дамп `pg_dump -Fc` и хранит 14 последних.
* `backend/scripts/verify_backup.sh` — восстанавливает дамп в **временную** базу и
  считает ключевые таблицы. Прод при этом не трогается.
* `backend/scripts/install_backup_timer.sh` — ставит systemd-таймер: каждый день
  в 03:30 бэкап запускается сам.
* `docs/runbook.md` — пошаговые действия при деплое, аварии, восстановлении и
  откате релиза.

Правило: бэкап, который ни разу не восстанавливали, нельзя считать рабочим.
Раз в месяц прогоняйте `verify_backup.sh` по чек-листу из runbook.

## 6. Клавиатура подробно (Android, Kotlin)

### 6.1. Что такое IME

**IME** (Input Method Editor) — так Android называет клавиатуру. Это не обычное
приложение, а **сервис**, который система показывает поверх поля ввода.

Главный класс — `AiKeyBoardService` (наследник `InputMethodService`):

* рисует клавиши через Jetpack Compose;
* слушает нажатия и вставляет текст в текущее приложение через `InputConnection`;
* запускает AI-действия, голос, перевод, шаблоны.

### 6.2. Сеть

`network/ApiClient.kt` отправляет HTTPS-запросы к `https://aikeybot.ru/api/v1`
и передаёт `X-API-Key`. Адрес сервера зашит в сборку — пользователь его не
меняет.

### 6.3. Настройки и языки

`SettingsManager` хранит настройки на телефоне. Языковые пакеты (словари)
скачиваются с сервера и проверяются по ETag; десять раскладок, для RU/EN словарь
встроен.

### 6.4. Чтение сообщений (опционально)

Служба доступности (`accessibility/`) ловит входящие сообщения только при
включённом тумблере. Данные хранятся на телефоне; на сервер уходит только текст,
который пользователь сам выбрал для AI-функции.

### 6.5. Голос

`VoiceRecorder` пишет WAV. По кнопке «🎙 Голос» файл уходит на `/keyboard/stt`
(Pro), сервер распознаёт и возвращает текст.

### 6.6. Авторизация и подписка

* при первом запуске `POST /keyboard/register` выдаёт ключ устройства;
* подписка PRO привязана к устройству;
* после оплаты приходит токен устройства; при переустановке PRO возвращается
  кодом восстановления;
* `device_id` — случайный UUID, не личные данные.

### 6.7. Шаблоны

Шаблоны живут на телефоне. Раз в час клавиатура отправляет их на
`/keyboard/templates/sync`, чтобы бот мог использовать их в AI-ответах.
Встроенные команды (`/crypto`, `/ip`, `/fiat`…) считаются сервером **без LLM**.

### 6.8. Раскладки и свайп

`model/` описывает клавиши и языки, `Swipe*` — распознавание жеста. Caps Lock
включается долгим нажатием Shift; после цифр клавиатура возвращается к тому же
языку; в URL/e-mail автозаглавная не срабатывает после точки.

---

## 7. Примеры «что происходит, когда…»

### 7.1. Пользователь нажал «✨ Исправить текст»

1. `AiKeyBoardService` берёт снимок текста и вызывает `ApiClient.fixSpelling`.
2. HTTP-запрос идёт на `/api/v1/keyboard/fix-spelling` с `X-API-Key`.
3. FastAPI проверяет ключ и лимит, валидирует длину.
4. `ai_features.fix_spelling` формирует промпт и вызывает `_ai_complete`.
5. `AIRouter` проверяет breaker/семафор, идёт к провайдеру с таймаутом.
6. Ответ возвращается в JSON, клавиатура заменяет текст в поле ввода.

### 7.2. Клиент написал в бизнес-чат Telegram

1. Telegram вызывает `/bot/webhook` с секретным заголовком.
2. Вебхук проверяет секрет, пишет `telegram_updates` и сразу отвечает `200`.
3. Worker забирает update и вызывает `dp.feed_update`.
4. Бот проверяет `BotSetting.autoreply_enabled`; если выключено — молчит.
5. Если включено — отвечает клиенту от имени владельца; при AI-ответе
   используются шаблоны владельца.

### 7.3. Клиент оплатил подписку

1. Клавиатура создаёт заказ через `/keyboard/subscribe`.
2. Робокасса присылает ResultURL.
3. Сервер блокирует заказ, проверяет сумму, продлевает PRO, пишет
   `PaymentEvent`, ставит `payment_succeeded` в outbox.
4. Worker отправляет владельцу уведомление.
5. Клавиатура опрашивает `/keyboard/subscribe/status` и получает токен.

### 7.4. Сервер «упал» или Redis недоступен

* `/health` отвечает, пока жив процесс;
* `/ready` проверяет БД/Redis/AI; при `REDIS_REQUIRED=false` недоступный Redis
  не делает контейнер нездоровым — rate limit уходит в память;
* circuit breaker не даёт ждать зависший AI;
* worker при старте возвращает застрявшие задачи в очередь.

---

## 8. Как запустить локально (кратко)

```bash
cd backend
python -m venv .venv
source .venv/bin/activate        # Windows: .venv\Scripts\activate
pip install -r requirements.txt   # или requirements.lock, если он уже сгенерирован
cp .env.example .env             # заполнить BOT_TOKEN и AI_* при необходимости
alembic upgrade head             # схема БД
python -m uvicorn app.main:app --reload
```

Worker (в отдельном терминале):

```bash
python -m app.worker
```

В Docker:

```bash
docker compose up -d --build
```

`backend` сам выполняет `alembic upgrade head` перед стартом; `worker` ждёт,
пока backend станет healthy.

---

## 9. Автопроверки и выкладка

| Workflow | Что делает |
|---|---|
| `ci.yml` | pytest, flake8, `pip check`, информационный `pip-audit`, Android unit-тесты |
| `build-apk.yml` | собирает подписанный APK и публикует GitHub Release по тегу `v*` |
| `deploy.yml` | выкладывает backend+worker на VPS по SSH, ждёт healthy и проверяет worker |
| `lockfile.yml` | `pip-compile --generate-hashes` → коммит `requirements.lock` |
| `dependency-audit.yml` | weekly `pip-audit` (блокирующий) |

Тесты backend:

* API и деньги (SQLite);
* race-тест промокодов на Postgres (Testcontainers или `TEST_POSTGRES_URL`);
* property-тесты подписки (Hypothesis);
* воркер, outbox, метрики, circuit breaker.

---

## 10. Словарь терминов

* **API** — набор адресов, по которым программы общаются.
* **Эндпоинт** — конкретный адрес + метод (`POST /keyboard/stt`).
* **DTO / Pydantic-схема** — описание полей JSON и их ограничений.
* **Миграция** — версионированное изменение схемы БД (Alembic).
* **Lockfile** — файл с точными версиями и хэшами зависимостей, чтобы у всех
  были одинаковые библиотеки.
* **Outbox** — таблица событий, которые пишутся вместе с бизнес-изменением и
  доставляются фоновым воркером.
* **Worker** — отдельный процесс, который разбирает очереди.
* **Идемпотентность** — повтор операции не меняет результат (два одинаковых
  уведомления об оплате продлевают PRO один раз).
* **Circuit breaker** — «предохранитель»: после серии ошибок временно не ходит
  к сломанному провайдеру.
* **Rate limit** — ограничение числа запросов за время.
* **CORS** — правило браузера, каким сайтам разрешено читать ответы API.
* **CSP** — Content-Security-Policy: какие скрипты/стили/картинки разрешены
  на странице.
* **HSTS** — требование браузеру ходить на сайт только по HTTPS.
* **Метрика / p95** — число; p95 — значение, ниже которого укладываются 95%
  запросов.
* **Dependency Injection (DI)** — передача зависимости снаружи (например,
  функции `complete` в AI-сервис), а не создание её внутри.
* **JSON** — текстовый формат «ключ: значение».
* **IME** — клавиатура Android.
* **PRO** — платная подписка на устройство.

---

## 11. Шпаргалка при правках

| Что меняете | Куда смотреть |
|---|---|
| новый AI-промпт | `services/ai_features.py` |
| новая логика устройства/PRO | `services/devices.py`, `services/subscription.py` |
| шаблоны | `services/templates.py` |
| деньги/оплата | `services/billing.py`, `api/payments.py`, `models/database.py` |
| фоновые задачи | `worker.py`, `services/outbox.py` |
| новый эндпоинт | `api/` + Pydantic-схема + тест |
| схема БД | `migrations/versions/`, затем `alembic upgrade head` |
| метрики/логи | `core/metrics.py`, `core/logging.py` |
| провайдер AI | `.env` (`AI_*`, `WHISPER_*`) |
| зависимости | `requirements.txt` → workflow Lockfile → `requirements.lock` |
| бэкап/восстановление | `backend/scripts/backup_db.sh`, `verify_backup.sh`, runbook |
| бот | `bot/bot.py` |
| клавиатура | `keyboard/app/src/main/java/...` |
| эксплуатация | `docs/runbook.md` |
| архитектурные решения | `docs/adr/` |
