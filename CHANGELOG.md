# Журнал изменений и обновлений (Changelog)

Все заметные изменения в проекте **AiKeyBot** фиксируются в этом файле.

Формат версионирования: [SemVer](https://semver.org/lang/ru/).

---

## [0.1.1] — 2026-11-02

### 🛠 Исправления по результатам независимого технического аудита

#### CI/CD и инфраструктура
* **GitHub Actions:**
  * Исправлен воркфлоу сборки APK (`build-apk.yml`): удалён дублирующийся шаг генерации wrapper, добавлена явная версия `gradle-version: '8.7'`.
  * Исправлен воркфлоу CI (`ci.yml`): заглушка заменена на реальный запуск Gradle-тестов `gradle testDebugUnitTest --stacktrace`.
  * Сгенерирована конфигурация `gradle-wrapper.properties` (Gradle 8.7) для папки `keyboard/`.
* **Хостинг Amvera Cloud:**
  * Файл конфигурации `amvera.yml` перемещён в корень репозитория.
  * Команда запуска обновлена на `uvicorn app.main:app --host 0.0.0.0 --port 80 --app-dir backend` с корректным разрешением модулей Python.

#### Серверная часть и Telegram Business Bot (`backend/`)
* **Takeover Mode:**
  * Исправлена критическая инверсия условия авторства сообщения (`message.from_user.id == owner.telegram_id` вместо ошибочного `message.from_user.id == message.chat.id`).
  * Служебное уведомление о тихой паузе отправляется в ЛС на `owner.telegram_id`, а не на первичный ключ БД `user_id`.
* **Inline-кнопки и бизнес-логика:**
  * Добавлены обработчики `callback_query` для кнопок `takeover_pause_30`, `show_faq_list`, `show_bookings`, `generate_daily_summary`, `book_service_*`, `pay_service_*` и `slot_*` с вызовом `callback.answer()`.
  * Команды `/addr` и `/price` интегрированы с таблицей БД `FaqRule`.
  * Интерактивная запись клиентов теперь сохраняется в таблицу `Booking`.
  * Генерация счетов Робокассы переведена на целочисленный `InvId`, создаётся запись инвойса в таблице `Payment`.
  * Команда `/summary_today` буферизует реальные сообщения группы, исключая AI-галлюцинации.
* **Безопасность API:**
  * Добавлен dependency `verify_keyboard_access` для валидации заголовка `X-API-Key`.
  * В эндпоинте `/stt` устранены Path Traversal и коллизии имён файлов через `tempfile.NamedTemporaryFile`.
  * Удалены неиспользуемые импорты `aiohttp` и `re` из `ozon.py`.

#### Android AI-Клавиатура (`keyboard/`)
* **Жизненный цикл Jetpack Compose:**
  * В `AiKeyBoardService` реализованы интерфейсы `LifecycleOwner`, `ViewModelStoreOwner` и `SavedStateRegistryOwner` с привязкой к `window?.window?.decorView`, что предотвращает фатальный краш `ViewTreeLifecycleOwner not found`.
* **Сетевой стек и настройки:**
  * В `AndroidManifest.xml` включён `android:usesCleartextTraffic="true"` для локального HTTP-трафика эмулятора.
  * В `ApiClient` базовый URL синхронизируется с `SettingsManager.serverUrl`, добавлен заголовок `X-API-Key`.
  * В `KeyButton` подключен учёт `isHapticEnabled` и силы вибрации `hapticStrength`.
  * В `SettingsActivity` добавлен автоматический запрос разрешения `Manifest.permission.RECORD_AUDIO`.
* **Сервис доступности и приватность:**
  * Создан файл конфигурации `accessibility_service_config.xml`.
  * Создан внутрипроцессный репозиторий `IncomingContextRepository`, исключающий затирание системного буфера обмена пользователя сервисом `MessengerAccessibilityService`.
* **Эргономика интерфейса:**
  * Горизонтальный отступ клавиш уменьшен до 1.5dp, поля контейнера — до 2dp.
  * Добавлена непрерывная циклическая ликвидация символов при зажатии клавиши `Backspace` (⌫).
  * В тулбаре добавлена визуальная индикация активной записи Whisper (`RecordingRed`).

---

## [0.1.0] — 2026-11-02

### 🎉 Первоначальный релиз архитектуры и рабочего прототипа (MVP)

#### Бэкенд и Telegram Business Bot (`backend/`)
* **FastAPI Gateway:**
  * Реализован эндпоинт `/api/v1/keyboard/fix-spelling` (безлимитная проверка орфографии в тарифе Start).
  * Реализован эндпоинт `/api/v1/keyboard/translate` (мультиязычный перевод).
  * Реализован эндпоинт `/api/v1/keyboard/stylize` (Tone of Voice: Деловой, Дружелюбный, Краткий, Продающий).
  * Реализован эндпоинт `/api/v1/keyboard/smart-reply` (3 быстрых варианта ответа на скопированное сообщение).
  * Реализован эндпоинт `/api/v1/keyboard/marketplace-search` (поиск товаров на Ozon).
  * Реализован эндпоинт `/api/v1/keyboard/stt` (приём WAV-аудио и транскрипция через Whisper API с очисткой от паразитов и расстановкой эмодзи).
* **Telegram Business Bot (aiogram 3.15+):**
  * Поддержка события подключения бизнес-аккаунта (`business_connection`).
  * Приём клиентских сообщений (`business_message`) и отправка ответов от имени владельца.
  * Режим перехвата (**Takeover Mode**): тихая пауза на 30 минут при личном ответе владельца.
  * Быстрые команды-шаблоны: `/addr` (адрес и часы) и `/price` (прайс-лист с кнопками записи и оплаты).
  * Интерактивные формы записи со слотами времени.
  * Команда `/summary_today` для дайджеста рабочего чата за сутки.
* **Платёжный шлюз (Робокасса):**
  * Генерация защищённых платежных ссылок с цифровой подписью MD5.
  * Эндпоинты `/api/v1/payments/robokassa/result`, `/success`, `/fail` для фискализации и переключения тарифа в `paid`.
* **Тестирование и администрирование:**
  * Добавлена секретная команда переключения тарифов для владельца (`/tier start` / `/tier pro`).
  * Написаны интеграционные автотесты Pytest (`test_backend.py`).

#### Android AI-Клавиатура (`keyboard/`)
* **Метод ввода (IME):**
  * Архитектура на Kotlin + Jetpack Compose на базе системного `InputMethodService`.
  * Раскладки ЙЦУКЕН (RU), QWERTY (EN) и символы (`?123`).
  * Плавные пружинные микро-анимации клавиш и тактильный виброотклик (Haptic Feedback).
* **AI Smart Action Ribbon (Умная лента):**
  * Кнопка быстрой проверки орфографии в 1 тап.
  * Контекстные чипы при обнаружении текста в буфере обмена: `💡 Smart Reply` и `🔍 Искать на Ozon`.
* **Action Sheet (Встроенная шторка):**
  * Модальная шторка высотой 230dp поверх клавиатуры для выбора тональности, языка, быстрых реплик и товаров Ozon без перекрытия экрана мессенджера.
* **Голосовой движок (Whisper Audio Recorder):**
  * Нативная запись 16kHz PCM аудио в формат WAV и передача на сервер.
* **Экран настроек (SettingsActivity):**
  * Карточка тарифа (Start / Pro).
  * Управление тактильным откликом (слайдер силы вибрации).
  * Переключатели авто-эмодзи и трекинга буфера.
  * Скрытый **Dev-Mode**: разблокировка тумблера тарифов по 5 тапам на шапку настроек.

#### Инфраструктура и документация
* Настроен CI Pipeline GitHub Actions (`.github/workflows/ci.yml`).
* Созданы файлы проектных стандартов: `PROJECT_RULES.md`, `MANUAL.md`.
* Подготовлена конфигурация деплоя на Amvera (`amvera.yml`).
