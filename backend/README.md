# AiKeyBot Backend

Серверная часть проекта: **FastAPI Gateway + Telegram Business Bot (aiogram 3.15+) + Робокасса Webhooks**.

---

## 🚀 Архитектура и компоненты

* **FastAPI Gateway (`app/api/`):**
  * `/api/v1/keyboard/fix-spelling` — проверка орфографии и пунктуации с помощью AI.
  * `/api/v1/keyboard/translate` — мультиязычный перевод текста.
  * `/api/v1/keyboard/stylize` — адаптация под Tone of Voice (Деловой, Дружелюбный, Продающий и др.).
  * `/api/v1/keyboard/smart-reply` — генерация 3 вариантов быстрых реплик на входящее сообщение.
  * `/api/v1/keyboard/stt` — приём аудио WAV и транскрипция через Whisper API с очисткой от слов-паразитов.
  * Все эндпоинты защищены заголовком `X-API-Key` — персональным ключом устройства (`device_api_keys`, в базе только хэш). Ключ выдаёт `POST /api/v1/keyboard/register` при первом запуске; общих ключей нет.
  * `POST /api/v1/keyboard/subscribe` + `subscribe/status` — подписка PRO (100 ₽/30 дней, 1000 ₽/365), `POST /api/v1/keyboard/recover` — перенос подписки по коду.
  * `POST /api/v1/keyboard/dev-tier` — переключатель PRO/START устройства владельца (первое зарегистрировавшееся устройство).
  * `POST /api/v1/keyboard/templates/sync` — шаблоны из клавиатуры для ИИ автоответчика.
  * `POST /api/v1/keyboard/link` — привязка клавиатуры к пользователю бота по коду (нужна для шаблонов/автоответчика).
* **Telegram Business Bot (`app/bot/`):**
  * Автономный секретарь от имени владельца бизнес-аккаунта (`business_message`).
  * Режим перехвата (**Takeover Mode**): 30-минутная тихая пауза при личном ответе владельца.
  * Автоответчик включается вручную (по умолчанию выключен) и работает от имени владельца.
  * Интерактивная запись клиентов со слотами времени (сохранение в `Booking`).
  * Генерация счетов Робокассы со строгой целочисленной фискализацией `InvId` (сохранение в `Payment`).
  * Суточный дайджест `/summary_today` на базе буферизованных сообщений группы.
* **База данных (`app/models/`, `app/core/db.py`):**
  * SQLAlchemy 2.0 Async (SQLite / aiosqlite локально, PostgreSQL / asyncpg в продакшене).
  * Таблица `KeyboardTemplate` хранит шаблоны, синхронизированные с клавиатуры — их использует ИИ автоответчика.
  * Таблицы подписки: `device_api_keys`, `device_orders`, `device_tokens`, `recovery_codes`, `owner_devices`, `device_overrides`; привязка к боту: `device_links`, `pairing_codes`.
  * `faq_rules` удалена: шаблоны команд переехали в клавиатуру. `init_db` чистит эту таблицу, если она осталась от старых версий.

---

## 📚 Языковые словари

`GET /api/v1/keyboard/dictionary/{lang}` отдаёт частотный словарь (строки «слово частота»,
UTF-8) для свайпа, подсказок и автозамены. Доступные языки: `de`, `fr`, `es`, `it`, `pt`,
`pl`, `tr`, `uk` — пакеты лежат в `app/data/dictionaries/` (см. README там). `ru` и `en`
вшиты в APK.

Эндпоинт публичный (без ключа устройства): это статические данные, а не персональная
функция. Ответ кэшируется на сутки (`Cache-Control: max-age=86400`).

У ответа есть `ETag` (хеш содержимого). Если клиент присылает `If-None-Match` с текущим
значением, сервер отвечает `304 Not Modified` без тела — так приложение проверяет
обновления, не скачивая 260 КБ заново.

## 🌐 Сайт и раздача APK

* `GET /` — страница продукта: возможности, тарифы, FAQ, кнопка «Скачать APK».
* `GET /manual` — **инструкция пользователя** `USER_GUIDE.md`, отрендеренная в HTML
  с оглавлением (в Docker файл монтируется из корня репозитория). `MANUAL.md` остаётся
  внутренним документом и на сайте не публикуется.
* Основной канал распространения — RuStore (`RU_STORE_URL` включает кнопку на лендинге);
  APK с сервера — запасной/начальный вариант.
* `GET /download/apk` — последняя сборка. Сервер читает GitHub Releases
  (`GITHUB_REPO`, по умолчанию `VKmoto/AiKeyBot`), кэширует APK в `app/data/apk`
  (том `apk-cache`) и перепроверяет версию раз в 15 минут. Если GitHub недоступен —
  отдаётся кэш; если кэша нет — `503` с `Retry-After`.

Для **приватного** репозитория нужен `GITHUB_TOKEN` (fine-grained, *Contents: Read-only*):
без него GitHub API отвечает `404`, и страница честно говорит, что сборка ещё не выложена.
Для публичного репозитория токен не обязателен (но повышает лимит API).

## 🛠 Локальный запуск

1. Перейдите в папку бэкенда:
   ```bash
   cd backend
   ```
2. Создайте и активируйте виртуальное окружение:
   ```bash
   python -m venv venv
   source venv/bin/activate  # Linux/Mac
   .\venv\Scripts\activate   # Windows
   ```
3. Установите зависимости:
   ```bash
   pip install -r requirements.txt
   pip install pytest pytest-asyncio httpx python-multipart
   ```
4. Создайте `.env` файл на основе `.env.example`:
   ```bash
   cp .env.example .env
   ```
5. Запустите сервер разработки:
   ```bash
   uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
   ```
   * Документация OpenAPI Swagger: `http://localhost:8000/docs`.
   * Healthcheck: `http://localhost:8000/health`.

---

## 🧪 Запуск тестов

```bash
# Из папки backend:
pytest tests -v

# Из корня репозитория:
PYTHONPATH=backend pytest backend/tests -v
```

---

## 🖥 Развёртывание на VPS (Docker)

Боевой бэкенд запускается на **VPS в Docker**. Образ собирается из [`Dockerfile`](Dockerfile), запуск — через [`docker-compose.yml`](../docker-compose.yml) в корне репозитория:

```bash
cd ~/apps/aikeybot            # клон репозитория на сервере
cp backend/.env.example .env  # заполните переменные
docker compose up -d --build
docker compose ps             # статус и health
docker compose logs -f --tail=100 backend
```

Контейнер слушает порт `8000` внутри сетей `internal` (Postgres + Redis) и `proxy` (Nginx Proxy Manager) — наружу порт не публикуется, домен проксируется через NPM.

Выкладка автоматизирована: пуш в `main`, меняющий `backend/**`, `docker-compose.yml` или сам воркфлоу, запускает [`.github/workflows/deploy.yml`](../.github/workflows/deploy.yml); вручную — Actions → **Deploy to VPS** → **Run workflow**. Воркфлоу ждёт статус `healthy` (healthcheck бьёт в `/health`) и падает с логами, если приложение не поднялось.

Полная пошаговая инструкция (сервер, сети, секреты, `.env`, откат) — в [MANUAL.md](../MANUAL.md), раздел 1.2.

> Файл [`amvera.yml`](../amvera.yml) оставлен как архив прошлой схемы деплоя; боевой сервер сейчас — VPS.
