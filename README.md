# AiKeyBot — Персональная экосистема мобильной коммуникации

> **Единая система из Android AI-клавиатуры и автономного Telegram Business секретаря, разработанная для специалистов, экспертов и селлеров.**

[![CI Pipeline](https://github.com/VKmoto/AiKeyBot/actions/workflows/ci.yml/badge.svg)](https://github.com/VKmoto/AiKeyBot/actions/workflows/ci.yml)
[![Python 3.12](https://img.shields.io/badge/Python-3.12-blue.svg)](https://www.python.org/)
[![FastAPI](https://img.shields.io/badge/FastAPI-0.115+-009688.svg)](https://fastapi.tiangolo.com)
[![aiogram 3](https://img.shields.io/badge/aiogram-3.15+-2CA5E0.svg)](https://docs.aiogram.dev/)
[![Android SDK](https://img.shields.io/badge/Android-SDK%2026..35-3DDC84.svg)](https://developer.android.com/)
[![Deploy](https://img.shields.io/badge/Deploy-VPS%20%2B%20Docker-blueviolet.svg)](https://github.com/VKmoto/AiKeyBot/actions/workflows/deploy.yml)

---

## 🎯 О проекте

AiKeyBot решает проблему фрагментации коммуникации и потери лидов:
1. **Когда вы заняты:** Telegram Business бот отвечает клиентам от вашего имени: шаблоны-команды (`/addr`, `/price` и любые свои), FAQ, прайс-листы, запись на свободные слоты и ссылки на оплату через Робокассу. Автоответчик включается вручную в меню бота (по умолчанию выключен), а шаблоны команд можно добавлять и переопределять прямо в Telegram.
2. **Когда вы в диалоге лично:** Android AI-клавиатура даёт суперсилу: за доли секунды исправляет орфографию, переводит на любой язык, превращает сбивчивую речь в чистый текст через Whisper STT, предлагает готовые реплики Smart Reply и ищет в интернете прямо из поля ввода.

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
       ├─ [x] Экран глубоких настроек + Dev-Mode
       └─ [x] CI Pipeline (GitHub Actions) + Тесты
```

* **📍 МЫ НАХОДИМСЯ ЗДЕСЬ: Завершение Фазы 1 (MVP)**  
  Создан полноценный рабочий каркас обеих подсистем, завершена интеграция API Gateway, написаны автотесты, подготовлена документация и развернут CI. Система готова к сквозному тестированию.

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
│   │   ├── api/              # Эндпоинты клавиатуры (с авторизацией X-API-Key) и вебхуки Робокассы
│   │   ├── bot/              # Бизнес-роутер aiogram 3 (Takeover Mode, шаблоны, интерактивные кнопки)
│   │   ├── core/             # Конфигурация, подключение SQLite/AsyncPG, OpenAI-совместимый AI роутер
│   │   ├── models/           # SQLAlchemy модели (users, business_connections, faq_rules, bookings, payments)
│   │   └── services/         # Сервисы Робокассы и Whisper STT
│   ├── Dockerfile            # Образ для VPS: python:3.12-slim + uvicorn (запуск — docker-compose.yml)
│   ├── tests/                # Интеграционные автотесты Pytest
│   └── requirements.txt      # Зависимости Python (FastAPI, aiogram 3.15+, SQLAlchemy 2.0, python-multipart)
│
├── keyboard/                 # Android AI-клавиатура (Kotlin 2.0, Jetpack Compose, IME)
│   ├── app/src/main/
│   │   ├── java/.../accessibility/ # MessengerAccessibilityService + Isolated IncomingContextRepository
│   │   ├── java/.../audio/   # Запись аудио 16kHz PCM WAV для Whisper API
│   │   ├── java/.../data/    # SettingsManager и репозиторий входящего контекста
│   │   ├── java/.../network/ # OkHttp клиент с динамическим serverUrl и X-API-Key
│   │   ├── java/.../ui/      # Сетка ввода (ЙЦУКЕН/QWERTY), лента SmartActionRibbon, ActionSheet
│   │   ├── res/xml/          # method.xml, accessibility_service_config.xml
│   │   └── AndroidManifest.xml # Регистрация InputMethodService, SettingsActivity и разрешений
│   └── gradle/wrapper/       # Конфигурация Gradle Wrapper 8.7
│
├── docker-compose.yml        # Прод-запуск бэкенда на VPS (Docker Compose v2)
├── .github/workflows/        # CI/CD: ci.yml (Pytest/Lint/Gradle), build-apk.yml (APK), deploy.yml (VPS)
├── amvera.yml                # Архив: старая схема деплоя на Amvera (не используется)
├── PROJECT_RULES.md          # Правила проекта (пуш только за владельцем!)
├── MANUAL.md                 # Пошаговое руководство по настройке, деплою и запуску
└── CHANGELOG.md              # Журнал версий и обновлений
```

---

## 🚀 Быстрый старт

Подробная пошаговая инструкция доступна в файле **[MANUAL.md](MANUAL.md)**.

1. **Сервер (Backend Gateway & Telegram Business Bot):**
   ```bash
   cd backend
   pip install -r requirements.txt
   cp .env.example .env  # Настройте BOT_TOKEN, AI_API_KEY и MASTER_TELEGRAM_ID
   uvicorn app.main:app --reload
   ```
   * Документация OpenAPI Swagger: `http://localhost:8000/docs`.
   * Запуск автотестов: `pytest tests -v`.

2. **Android-клавиатура:**
   * **Готовый APK:** перейдите в GitHub Actions → выберите запуск **«Build & Release Android APK»** → скачайте готовый `AiKeyBot-Keyboard.apk` из артефактов.
   * **Локальная разработка:** откройте папку `keyboard/` в Android Studio и нажмите **Run ▶** на устройстве или эмуляторе (либо соберите из консоли: `gradle assembleDebug` / `./gradlew assembleDebug`).

3. **Прод (VPS):**
   * Пуш в `main` с изменениями в `backend/**`, `docker-compose.yml` или `deploy.yml` → автоматическая выкладка на VPS через GitHub Actions (**Deploy to VPS**). Вручную — та же вкладка Actions → **Run workflow**.
   * Сервер, Docker-сети, секреты и `.env` — в **[MANUAL.md](MANUAL.md)**, раздел 1.2.

---

## 📜 Правила и договоренности

Ознакомьтесь с **[PROJECT_RULES.md](PROJECT_RULES.md)** перед внесением изменений.  
Главное правило: **Все операции `git push` выполняются только владельцем репозитория.**
