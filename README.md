# AiKeyBot — Персональная экосистема мобильной коммуникации

> **Единая система из Android AI-клавиатуры и автономного Telegram Business секретаря, разработанная для специалистов, экспертов и селлеров.**

**[Сайт продукта → aikeybot.ru](https://aikeybot.ru/)** — возможности, FAQ, инструкция
и кнопка **«Скачать APK»** (запасной/начальный канал; основная выкладка — **RuStore**): сервер сам забирает последнюю сборку из GitHub Releases,
кэширует её у себя и отдаёт по `/download/apk`.

[![CI Pipeline](https://github.com/VKmoto/AiKeyBot/actions/workflows/ci.yml/badge.svg)](https://github.com/VKmoto/AiKeyBot/actions/workflows/ci.yml)
[![Python 3.12](https://img.shields.io/badge/Python-3.12-blue.svg)](https://www.python.org/)
[![FastAPI](https://img.shields.io/badge/FastAPI-0.162+-009688.svg)](https://fastapi.tiangolo.com)
[![aiogram 3](https://img.shields.io/badge/aiogram-3.31+-2CA5E0.svg)](https://docs.aiogram.dev/)
[![Android SDK](https://img.shields.io/badge/Android-SDK%2026..35-3DDC84.svg)](https://developer.android.com/)
[![Deploy](https://img.shields.io/badge/Deploy-VPS%20%2B%20Docker-blueviolet.svg)](https://github.com/VKmoto/AiKeyBot/actions/workflows/deploy.yml)

---

## 🎯 О проекте

AiKeyBot решает проблему фрагментации коммуникации и потери лидов:
1. **Когда вы заняты:** Telegram Business бот отвечает клиентам от вашего имени: форма записи на свободные слоты, счёт на оплату через Робокассу и AI-ответы. Автоответчик включается вручную в меню бота (по умолчанию выключен).
2. **Когда вы в диалоге лично:** Android AI-клавиатура даёт суперсилу: **мягко исправляет опечатки** (кандидат в ленте, замена — по нажатию), **подсказывает слова с учётом регистра**, понимает **свайп с прозрачным следом**, работает на **10 раскладках** (RU, EN, DE, FR, ES, IT, PT, PL, TR, UK) с акцентами на долгом нажатии. Подставляет **13 встроенных команд** на открытых API (`/crypto`, `/fiat`, `/ip`, `/tech`, `/games`…), свои шаблоны и промпты, переводит, превращает речь в чистый текст через Whisper STT, предлагает Smart Reply и ищет в интернете прямо из поля ввода.

**PRO — подписка на устройство, без аккаунта и почты:** 100 ₽ в месяц или 1000 ₽ в год, оплата через Робокассу прямо из настроек клавиатуры. Право на PRO подтверждается токеном устройства, а код восстановления переносит подписку на новый телефон. Промокод на 30 дней можно получить у владельца.

---

## 🗺 Дорожная карта и вехи развития (Roadmap)

```
[ Фаза 1: MVP ] ──► [ Фаза 2: AI-расширение ] ──► [ Фаза 3: Маркетплейсы+ ] ──► [ Фаза 4: Max (VK) ]
  (ТЕКУЩИЙ ЭТАП)
       │
       ├─ [x] ТЗ, UI/UX и исследование рынка
       ├─ [x] Архитектура монорепозитория
       ├─ [x] Android IME на Jetpack Compose
       ├─ [x] Умная лента Smart Action Ribbon
       ├─ [x] Безлимитная орфография (Start)
       ├─ [x] Telegram Business Bot (aiogram 3)
       ├─ [x] Режим перехвата Takeover Mode
       ├─ [x] Платежный шлюз (Робокасса)
       ├─ [x] Экран глубоких настроек
       ├─ [x] Подписка PRO на устройство (100 ₽/мес, 1000 ₽/год) + код восстановления
       ├─ [x] Персональные ключи устройств вместо общих API-ключей
       ├─ [x] Шаблоны из клавиатуры в ИИ автоответчика (раз в сутки + по кнопке «Сохранить»)
       ├─ [x] Переключатель PRO/START у устройства владельца
       ├─ [x] 13 встроенных команд на открытых API (`/crypto`, `/fiat`, `/ip`, `/tech`…)
       ├─ [x] 10 языковых раскладок + словари-пакеты с обновлением по ETag
       ├─ [x] Мягкая автозамена, трек свайпа, память языка по приложению
       ├─ [x] Страница продукта и раздача APK с собственного сервера
       └─ [x] CI Pipeline (GitHub Actions) + Тесты
```

* **📍 МЫ НАХОДИМСЯ ЗДЕСЬ: Завершение Фазы 1 (MVP)**  
  Создан полноценный рабочий каркас обеих подсистем, завершена интеграция API Gateway, написаны автотесты, подготовлена документация и развернут CI. Система готова к сквозному тестированию.

* **Ближайшие шаги (Фаза 1.5 — монетизация и надёжность)**
  * Второй платёжный провайдер для зарубежных пользователей (Stripe/Paddle/CryptoBot) — модель подписки на устройство не меняется.
  * Напоминание о продлении за 3 дня и, при желании, автосписание через Робокассу (нужен договор на рекуррентные платежи).
  * ~~Явное закрепление устройства владельца~~ — сделано: `OWNER_DEVICE_ID` в `.env` или код из бота (`/owner`) для перепривязки.

* **Фаза 2: AI-расширение (Следующий этап)**
  * Локальное RAG-хранилище базы знаний для бота.
  * Продвинутое суточное саммари личных диалогов с выделением горячих лидов.
  * Тонкая настройка кастомных словарей клавиатуры.

* **Фаза 3: Маркетплейсы и масштабирование**
  * Подключение Wildberries, AliExpress и Amazon к модулю поиска товаров.
  * Выгрузка аналитики продаж и конверсий в личный кабинет.

* **Фаза 4: Мульти-мессенджер экосистема**
  * Модуль бота для корпоративного мессенджера Max от VK.

---

## 🏗 Архитектура репозитория

```text
AiKeyBot/
├── backend/                  # Серверный API Gateway + Telegram Business Bot
│   ├── app/
│   │   ├── api/              # Эндпоинты клавиатуры, платежей и сайта (site.py: лендинг, /manual, /download/apk)
│   │   ├── bot/              # Бизнес-роутер aiogram 3 (Takeover Mode, автоответчик, кнопки)
│   │   ├── core/             # Конфигурация, подключение SQLite/AsyncPG, OpenAI-совместимый AI роутер
│   │   ├── models/           # SQLAlchemy модели: users, business_connections, bookings, payments,
│   │   │                     #   keyboard_templates, device_api_keys, device_links, device_tokens,
│   │   │                     #   device_orders, recovery_codes, owner_devices, device_overrides
│   │   ├── services/         # Робокасса, подписка, встроенные команды, языковые паки,
│   │                         #   лендинг (landing.py), markdown (markdown_lite.py), APK (app_release.py)
│   │   └── data/dictionaries/# 20k-словники DE/FR/ES/IT/PT/PL/TR/UK (CC BY-SA)
│   ├── Dockerfile            # Образ для VPS: python:3.12-slim + uvicorn (запуск — docker-compose.yml)
│   ├── tests/                # Интеграционные автотесты Pytest
│   └── requirements.txt      # Зависимости Python (FastAPI, aiogram 3.15+, SQLAlchemy 2.0, python-multipart)
│
├── keyboard/                 # Android AI-клавиатура (Kotlin 2.0, Jetpack Compose, IME)
│   ├── app/src/main/
│   │   ├── java/.../accessibility/ # MessengerAccessibilityService + Isolated IncomingContextRepository
│   │   ├── java/.../audio/   # Запись аудио 16kHz PCM WAV для Whisper API
│   │   ├── java/.../data/    # SettingsManager, языковые пакеты, память приложений,
│   │   │                     #   гармошки настроек, шаблоны
│   │   ├── java/.../model/   # 10 раскладок из данных, детектор языка, типографика
│   │   ├── java/.../swipe/   # свайп-движок, словарь, трек пальца
│   │   ├── java/.../network/ # OkHttp клиент: зашитый адрес сервера, персональный ключ, токен PRO
│   │   ├── java/.../ui/      # Сетка ввода (ЙЦУКЕН/QWERTY), лента SmartActionRibbon, ActionSheet
│   │   ├── res/xml/          # method.xml, accessibility_service_config.xml
│   │   └── AndroidManifest.xml # Регистрация InputMethodService, SettingsActivity и разрешений
│   └── gradle/wrapper/       # Конфигурация Gradle Wrapper 8.7
│
├── docker-compose.yml        # Прод-запуск бэкенда на VPS (Docker Compose v2)
├── .github/workflows/        # CI/CD: ci.yml (Pytest/Lint/Gradle), build-apk.yml (APK), deploy.yml (VPS)
├── tools/                    # make_signing_key.py (ключ подписи APK), make-signing-key.ps1/.bat
├── amvera.yml                # Архив: старая схема деплоя на Amvera (не используется)
├── PROJECT_RULES.md          # Правила проекта (пуш только за владельцем!)
├── USER_GUIDE.md             # Инструкция пользователя (её показывает сайт /manual)
├── legal/                    # Политика, соглашение, согласие, оплата, ИИ (сайт /legal)
├── docs/rf-ai-infrastructure.md # ИИ и STT в РФ: варианты, конфиги, переезд
├── docs/engineering-hardening.md # План инженерного укрепления (спринты, критерии)
├── docs/runbook.md              # Эксплуатация: деплой, бэкап, restore, rollback
├── docs/adr/                    # Architecture Decision Records
├── backend/scripts/             # backup/restore/verify/audit
├── MANUAL.md                 # Внутренний документ: настройка, деплой, эксплуатация (не публикуется)
└── CHANGELOG.md              # Журнал версий и обновлений
```

---

## 🚀 Быстрый старт

Пошаговая инструкция для пользователя — **[USER_GUIDE.md](USER_GUIDE.md)** (она же на
**[aikeybot.ru/manual](https://aikeybot.ru/manual)**). Внутренние заметки по настройке,
деплою и эксплуатации — в `MANUAL.md` (на сайте не публикуются).

1. **Сервер (Backend Gateway & Telegram Business Bot):**
   ```bash
   cd backend
   pip install -r requirements.txt
   cp .env.example .env  # Заполните BOT_TOKEN, AI_API_KEY, MASTER_TELEGRAM_ID, ROBOKASSA_*
   uvicorn app.main:app --reload
   ```
   * Документация OpenAPI Swagger: `http://localhost:8000/docs`.
   * Запуск автотестов: `pytest tests -v`.

2. **Android-клавиатура:**
   * **Готовый APK (запасной/начальный канал):** откройте **[aikeybot.ru](https://aikeybot.ru/)** и нажмите **«Скачать APK»**. Основная выкладка планируется в **RuStore**; сервер отдаёт APK с `/download/apk`, забирая последнюю сборку из GitHub Releases.
   * **Сборка через GitHub Actions (для разработки):** Actions → **«Build & Release Android APK»** → **Run workflow** → скачайте `AiKeyBot-Keyboard.apk` из артефактов. Тег `v*` дополнительно публикует GitHub Release с APK.
   * **Локальная разработка:** откройте папку `keyboard/` в Android Studio и нажмите **Run ▶** на устройстве или эмуляторе (либо соберите из консоли: `gradle assembleDebug` / `./gradlew assembleDebug`).

3. **Прод (VPS):**
   * Пуш в `main` с изменениями в `backend/**`, `docker-compose.yml` или `deploy.yml` → автоматическая выкладка на VPS через GitHub Actions (**Deploy to VPS**). Вручную — та же вкладка Actions → **Run workflow**.
   * Сервер, Docker-сети, секреты и `.env` — в **[MANUAL.md](MANUAL.md)**, раздел 1.2.

---

## 💳 Тарифы

| Тариф | Что входит | Где оформить |
|---|---|---|
| **START** | Автозамена и подсказки, свайп, 10 языков, встроенные команды, проверка орфографии, перевод, текстовые шаблоны | Бесплатно, сразу после установки |
| **PRO на устройство** | Голосовая диктовка Whisper, стили Tone of Voice, Smart Reply, промпт-шаблоны с ответом AI, AI-секретарь | Настройки → **Подписка PRO**: 100 ₽/мес или 1000 ₽/год |
| **PRO по промокоду** | 30 дней PRO на устройстве | Промокод выдаёт владелец в боте, вводится в карточке связи |
| **Устройство владельца** | Постоянный переключатель PRO/START в настройках | Первое зарегистрировавшееся устройство |

Аккаунт, email и Telegram для PRO **не нужны**: подписка привязана к устройству и подтверждается токеном. Если телефон сломался или система переустановлена — есть код восстановления.

---

## 🌐 Сайт и раздача APK

Боевой сервер отдаёт не только API, но и страницу продукта:

| Адрес | Что это |
|---|---|
| `/` | лендинг: возможности, «как начать», тарифы, FAQ, кнопка «Скачать APK» (появляется, когда файл уже на сервере) |
| `/manual` | инструкция пользователя: `USER_GUIDE.md` в HTML, с оглавлением |
| `/download/apk` | последняя сборка: сервер скачивает её из GitHub Releases и кэширует |
| `/legal` | юридические документы, словари и лицензии на языковые данные |
| `/bots` | машиночитаемая страница для поисковых и AI-краулеров (HTML/Markdown) |
| `/llms.txt` | краткий AI-бриф; `/llms-full.txt` — полный |
| `/robots.txt` | правила для поиска и AI; `/sitemap.xml` — карта сайта |

* Основной канал распространения — **RuStore** (`RU_STORE_URL` выводит ссылку текстом,
  без отдельной кнопки); APK с этого сервера — запасной и начальный вариант установки.
* На сайте **нет ссылок на GitHub**: единственная кнопка — «Скачать», и она показывается
  только когда APK уже лежит на сервере (иначе — текст «сборка пока недоступна»).
* Источник сборок — **GitHub Releases**, ничего на GitHub сервер не публикует и не меняет.
* Приватный репозиторий требует `GITHUB_TOKEN` (fine-grained, *Contents: Read-only*);
  для публичного токен не нужен.
* APK кэшируется на диске (том `apk-cache` в `docker-compose.yml`). Сервер забирает
  сборку сам: при старте и каждые `APK_REFRESH_HOURS` часов (по умолчанию 6), плюс
  проверяет версию при скачивании; если GitHub недоступен — отдаётся последний кэш.
* Текущие версии: **APK 0.19.1**, **backend 0.29.0**.
* Языковые данные (FrequencyWords, OpenCorpora, Leipzig) и их лицензии —
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Gboard-данные не используются.

---

## 📜 Правила и договоренности

Ознакомьтесь с **[PROJECT_RULES.md](PROJECT_RULES.md)** перед внесением изменений.  
Главное правило: **Все операции `git push` выполняются только владельцем репозитория.**

Любые файлы проекта (код, документация, конфиги, логи, скриншоты) **не публикуются
и не передаются вовне без отдельного разрешения владельца** на каждый случай.
Единственное исключение — последняя собранная версия APK. Подробности — в
`PROJECT_RULES.md`, раздел 4.2.
