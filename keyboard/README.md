# AiKeyBot Android Keyboard

Системный метод ввода (IME) для Android нового поколения на **Kotlin 2.0 + Jetpack Compose** с глубокой интеграцией AI-сервисов (Whisper, LLM, Smart Reply, веб-поиск).

---

## 📱 Стек и системные требования

* **Язык:** Kotlin 2.0.21
* **UI Фреймворк:** Jetpack Compose (BOM 2024.10.01) + Material 3
* **Минимальная версия:** Android 8.0 (API Level 26, `minSdk 26`)
* **Целевая версия:** Android 15 (API Level 35, `targetSdk 35`)
* **Сетевой клиент:** OkHttp 4.12 + Gson
* **Аудиозапись:** Нативный AudioRecord (16kHz PCM WAV)

---

## 🏛 Архитектурные особенности

1. **Безопасная интеграция ComposeView в `InputMethodService`:**
   Класс `AiKeyBoardService` напрямую реализует интерфейсы `LifecycleOwner`, `ViewModelStoreOwner` и `SavedStateRegistryOwner`, привязывая их к `window?.window?.decorView`. Это гарантирует отсутствие краша `ViewTreeLifecycleOwner not found` при открытии клавиатуры.
2. **Эргономика и микро-анимации:**
   * Оптимизированный тач-таргет: горизонтальный padding клавиш 1.5dp обеспечивает комфортный набор на экранах от 360dp шириной.
   * Непрерывное удаление текста при зажатии клавиши `Backspace` (⌫): задержка 400мс, затем повторение каждые 50мс.
   * Пружинные анимации масштабирования и тактильный виброотклик с настраиваемой силой (`hapticStrength`).
3. **Умная лента действий (`SmartActionRibbon`):**
   * Быстрое исправление текста в 1 тап (`✨ Исправить текст`).
   * Контекстные чипы `💡 Smart Reply` и `🔍 Найти в интернете` при обнаружении текста.
   * Визуальная индикация записи голоса Whisper: смена чипа на `RecordingRed` со статусом «Запись... (стоп)».
4. **Контекстный сервис доступности (`MessengerAccessibilityService`):**
   * Автоматически определяет входящий текст в Telegram и VK.
   * Передаёт контекст в изолированный `IncomingContextRepository` внутри процесса приложения, не перезаписывая системный буфер обмена пользователя и не вызывая системных предупреждений Android 12+.
5. **Экран настроек (`SettingsActivity`):**
   * Автоматический запрос runtime-разрешения на микрофон (`RECORD_AUDIO`).
   * Динамическое переопределение `serverUrl` (переключение между локальным эмулятором `10.0.2.2:8000` и сервером Amvera).
   * Скрытый **Dev-Mode**: 5 тапов по шапке экрана для переключения тарифа Start/Pro.

---

## 🛠 Сборка и запуск

### Вариант 1. Сборка через Gradle Wrapper (CLI)
```bash
cd keyboard

# Запуск юнит-тестов:
./gradlew testDebugUnitTest

# Сборка Debug APK:
./gradlew assembleDebug
```
Собранный файл будет находиться по пути:  
`keyboard/app/build/outputs/apk/debug/app-debug.apk`

### Вариант 2. Запуск в Android Studio
1. Откройте Android Studio.
2. Выберите **File → Open** и укажите каталог `keyboard/`.
3. Дождитесь синхронизации Gradle и нажмите **Run ▶** (выбрав эмулятор или физическое устройство).

### Вариант 3. Автоматическая сборка в GitHub Actions
Перейдите в репозитории во вкладку **Actions** → выберите воркфлоу **«Build & Release Android APK»** → нажмите **Run workflow**. Готовый APK будет доступен для скачивания в разделе Artifacts.
