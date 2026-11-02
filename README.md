# AiKeyBot — Персональная экосистема мобильной коммуникации

> **Единая система из Android AI-клавиатуры и автономного Telegram Business секретаря, разработанная для специалистов, экспертов и селлеров.**

[![CI Pipeline](https://github.com/VKmoto/AiKeyBot/actions/workflows/ci.yml/badge.svg)](https://github.com/VKmoto/AiKeyBot/actions/workflows/ci.yml)
[![Python 3.12](https://img.shields.io/badge/Python-3.12-blue.svg)](https://www.python.org/)
[![FastAPI](https://img.shields.io/badge/FastAPI-0.115+-009688.svg)](https://fastapi.tiangolo.com)
[![aiogram 3](https://img.shields.io/badge/aiogram-3.15+-2CA5E0.svg)](https://docs.aiogram.dev/)
[![Android SDK](https://img.shields.io/badge/Android-SDK%2026..35-3DDC84.svg)](https://developer.android.com/)
[![Amvera Cloud](https://img.shields.io/badge/Deploy-Amvera-blueviolet.svg)](https://amvera.ru)

---

## 🎯 О проекте

AiKeyBot решает проблему фрагментации коммуникации и потери лидов:
1. **Когда вы заняты:** Telegram Business бот автономно отвечает клиентам от вашего имени, предоставляет FAQ, высылает прайс-листы, записывает на свободные слоты времени и формирует ссылки на оплату через Робокассу.
2. **Когда вы в диалоге лично:** Android AI-клавиатура даёт суперсилу: за доли секунды исправляет орфографию, переводит на любой язык, превращает сбивчивую речь в чистый текст через Whisper STT, предлагает готовые реплики Smart Reply и находит товары на Ozon прямо в поле ввода.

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
│   │   ├── api/              # Эндпоинты клавиатуры и вебхуки Робокассы
│   │   ├── bot/              # Бизнес-роутер aiogram 3 (диалоги от имени владельца)
│   │   ├── core/             # Конфигурация, подключение БД, OpenAI-совместимый AI роутер
│   │   ├── models/           # SQLAlchemy модели (users, business_connections, bookings, payments)
│   │   └── services/         # Сервисы Робокассы, Whisper STT и парсера Ozon
│   ├── tests/                # Интеграционные автотесты Pytest
│   ├── requirements.txt      # Зависимости Python
│   └── amvera.yml            # Конфигурация деплоя на облако Amvera
│
├── keyboard/                 # Android AI-клавиатура (Kotlin, IME)
│   └── app/src/main/
│       ├── java/.../audio/   # Запись аудио 16kHz PCM WAV для Whisper API
│       ├── java/.../data/    # Менеджер локальных настроек и тарифов
│       ├── java/.../network/ # Асинхронный клиент OkHttp / Retrofit
│       ├── java/.../ui/      # Сетка ввода, умная лента SmartActionRibbon, ActionSheet
│       └── AndroidManifest.xml # Регистрация InputMethodService и SettingsActivity
│
├── .github/workflows/        # CI/CD автоматизация (Pytest, Lint, Gradle Check)
├── PROJECT_RULES.md          # Правила проекта (пуш только за владельцем!)
├── MANUAL.md                 # Пошаговое руководство по настройке и запуску
└── CHANGELOG.md              # Журнал версий и обновлений
```

---

## 🚀 Быстрый старт

Подробная пошаговая инструкция доступна в файле **[MANUAL.md](MANUAL.md)**.

1. **Сервер:**
   ```bash
   cd backend
   pip install -r requirements.txt
   cp .env.example .env  # Настройте ключи Telegram и AI
   uvicorn app.main:app --reload
   ```
2. **Android-клавиатура:**  
   Откройте папку `keyboard/` в Android Studio и нажмите **Run ▶** на устройстве или эмуляторе.

---

## 📜 Правила и договоренности

Ознакомьтесь с **[PROJECT_RULES.md](PROJECT_RULES.md)** перед внесением изменений.  
Главное правило: **Все операции `git push` выполняются только владельцем репозитория.**
