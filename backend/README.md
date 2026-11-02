# AiKeyBot Backend

Серверная часть проекта: **FastAPI Gateway + Telegram Business Bot (aiogram 3.15+) + Робокасса Webhooks**.

---

## 🚀 Архитектура и компоненты

* **FastAPI Gateway (`app/api/`):**
  * `/api/v1/keyboard/fix-spelling` — проверка орфографии и пунктуации с помощью AI.
  * `/api/v1/keyboard/translate` — мультиязычный перевод текста.
  * `/api/v1/keyboard/stylize` — адаптация под Tone of Voice (Деловой, Дружелюбный, Продающий и др.).
  * `/api/v1/keyboard/smart-reply` — генерация 3 вариантов быстрых реплик на входящее сообщение.
  * `/api/v1/keyboard/marketplace-search` — поиск товаров по каталогу Ozon.
  * `/api/v1/keyboard/stt` — приём аудио WAV и транскрипция через Whisper API с очисткой от слов-паразитов.
  * Все эндпоинты защищены проверкой заголовка `X-API-Key` (соответствует `SECRET_KEY` или `MASTER_DEV_KEY`).
* **Telegram Business Bot (`app/bot/`):**
  * Автономный секретарь от имени владельца бизнес-аккаунта (`business_message`).
  * Режим перехвата (**Takeover Mode**): 30-минутная тихая пауза при личном ответе владельца.
  * Интерактивные команды `/addr` и `/price` на базе моделей `FaqRule`.
  * Интерактивная запись клиентов со слотами времени (сохранение в `Booking`).
  * Генерация счетов Робокассы со строгой целочисленной фискализацией `InvId` (сохранение в `Payment`).
  * Суточный дайджест `/summary_today` на базе буферизованных сообщений группы.
* **База данных (`app/models/`, `app/core/db.py`):**
  * SQLAlchemy 2.0 Async (SQLite / aiosqlite локально, PostgreSQL / asyncpg в продакшене).

---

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

## ☁️ Развёртывание на Amvera Cloud

Файл конфигурации деплоя [`amvera.yml`](../amvera.yml) расположен в корне репозитория. Запуск сервиса осуществляется командой:
```bash
uvicorn app.main:app --host 0.0.0.0 --port 80 --app-dir backend
```
Хранилище SQLite базы данных монтируется на постоянный том `/data`.
