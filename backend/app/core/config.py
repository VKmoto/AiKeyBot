from typing import Optional
from urllib.parse import quote

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    # По умолчанию приложение работает в боевом режиме (авторизация X-API-Key ВКЛЮЧЕНА).
    # Для локальной разработки явно задайте APP_ENV=development в .env.
    APP_ENV: str = "production"
    APP_HOST: str = "0.0.0.0"
    APP_PORT: int = 8000
    # Telegram Bot
    BOT_TOKEN: str = ""
    WEBHOOK_URL: Optional[str] = None
    WEBHOOK_PATH: str = "/api/v1/bot/webhook"
    WEBHOOK_SECRET: str = "default_secret"
    #: SOCKS5-прокси для трафика бота к api.telegram.org, напр.
    #: ``socks5://host.docker.internal:18888``. Пусто — прямое соединение.
    #: Нужен на RU-сервере, где Telegram API блокируется; ходит через
    #: SSH-туннель на зарубежный VPS (см. tg-tunnel.service).
    BOT_PROXY: str = ""

    # AI Configuration (OpenAI-compatible)
    AI_BASE_URL: str = "https://api.deepseek.com/v1"
    AI_API_KEY: str = ""
    AI_DEFAULT_MODEL: str = "deepseek-chat"
    AI_FAST_MODEL: str = "deepseek-chat"
    #: Потолок ответа: reasoning-модели тратят его на размышление до content.
    AI_MAX_TOKENS: int = 1024
    #: Суффикс «без reasoning» у провайдера (NeuralDeep: -noreason).
    #: Если content пуст, клиент один раз повторяет запрос с этим суффиксом.
    AI_REASONING_SUFFIX: str = "-noreason"
    # Резервная модель: отдельный провайдер (напрямую DeepSeek), свой URL и ключ.
    # Используется, если основная модель вернула 401/403/429/5xx.
    AI_FALLBACK_BASE_URL: str = "https://api.deepseek.com/v1"
    AI_FALLBACK_API_KEY: str = ""
    AI_FALLBACK_MODEL: str = "deepseek-chat"
    # Уровень рассуждений для резервной модели (low/medium/high); пусто — не передавать.
    AI_FALLBACK_REASONING_EFFORT: str = "low"
    #: Жёсткие таймауты AI/STT: зависший провайдер не должен держать воркер.
    AI_CONNECT_TIMEOUT_SECONDS: float = 5.0
    AI_TIMEOUT_SECONDS: float = 30.0
    AI_STT_TIMEOUT_SECONDS: float = 60.0
    #: Сколько AI-запросов одновременно пускаем к провайдеру (bulkhead).
    AI_MAX_CONCURRENCY: int = 8
    #: Circuit breaker AI/STT: сколько подряд ошибок и сколько секунд не ходить.
    AI_BREAKER_FAILURES: int = 5
    AI_BREAKER_RECOVERY_SECONDS: float = 30.0
    #: Токен для /metrics. Пусто — эндпоинт доступен только с localhost.
    #: Security-заголовки и CORS. Для API CORS не нужен, но лендинг/доки — браузерные.
    SECURITY_HEADERS_ENABLED: bool = True
    HSTS_MAX_AGE_SECONDS: int = 31536000
    CORS_ORIGINS: str = "https://aikeybot.ru,https://www.aikeybot.ru"
    METRICS_TOKEN: str = ""

    # STT Whisper (OpenAI-совместимый эндпоинт, например OpenAI или Groq).
    # Если WHISPER_BASE_URL не задан — используется AI_BASE_URL (можно держать одного провайдера).
    WHISPER_BASE_URL: str = ""
    WHISPER_API_KEY: str = ""
    WHISPER_MODEL: str = "whisper-1"

    # Master Owner & Developer Settings (Тестовый режим)
    MASTER_TELEGRAM_ID: int = 0  # Твой Telegram User ID (будет Pro навсегда и иметь админ-команды)
    #: Явное устройство владельца (device_id): переопределяет «первое подключившееся».
    #: Проще всего скопировать device_id из настроек клавиатуры.
    OWNER_DEVICE_ID: str = ""

    # Payment Gateways (Robokassa & YooKassa)
    ROBOKASSA_MERCHANT_LOGIN: str = ""
    ROBOKASSA_PASSWORD_1: str = ""
    ROBOKASSA_PASSWORD_2: str = ""
    ROBOKASSA_IS_TEST: bool = True
    # Алгоритм подписи должен совпадать с настройками магазина в ЛК Robokassa.
    # Поддерживаются "md5" (по умолчанию) и "sha256".
    ROBOKASSA_HASH_ALGORITHM: str = "md5"
    #: Передавать ли Receipt в Robokassa. Для самозанятого с решением
    #: «Самозанятые ФНС» чек формирует Robokassa — оставьте false.
    #: Для облачной кассы/Робочеков включите true.
    ROBOKASSA_RECEIPT_ENABLED: bool = False
    #: Фискальный чек 54-ФЗ. Для самозанятого (НПД) НДС нет: tax=none.
    #: Поля payment_method/payment_object можно переопределить в .env.
    ROBOKASSA_RECEIPT_TAX: str = "none"
    ROBOKASSA_RECEIPT_PAYMENT_METHOD: str = "full_payment"
    ROBOKASSA_RECEIPT_PAYMENT_OBJECT: str = "service"
    #: Пусто — СНО берётся из ЛК Robokassa (для НПД отдельной СНО нет).
    ROBOKASSA_RECEIPT_SNO: str = ""
    ROBOKASSA_RECEIPT_ITEM_NAME: str = "Доступ к AiKeyBot PRO"

    YOOKASSA_SHOP_ID: str = ""
    YOOKASSA_SECRET_KEY: str = ""

    # Rate limiting и лимиты размера для клавиатурных AI-эндпоинтов
    RATE_LIMIT_ENABLED: bool = True
    RATE_LIMIT_REQUESTS: int = 30      # запросов на ключ в окне
    RATE_LIMIT_WINDOW_SECONDS: int = 60
    MAX_STT_UPLOAD_BYTES: int = 25 * 1024 * 1024  # 25 МБ на WAV-аудио

    # Database & Redis
    # Готовая строка подключения имеет приоритет. Если не задана — собирается из
    # POSTGRES_* ниже; при их отсутствии используется локальный SQLite (для разработки).
    DATABASE_URL: str = ""
    POSTGRES_HOST: str = ""
    POSTGRES_PORT: int = 5432
    POSTGRES_USER: str = ""
    POSTGRES_PASSWORD: str = ""
    POSTGRES_DB: str = ""

    #: Пул Postgres и таймауты запросов (защита от зависших запросов).
    DB_POOL_SIZE: int = 5
    DB_MAX_OVERFLOW: int = 10
    DB_POOL_TIMEOUT_SECONDS: float = 10.0
    DB_POOL_RECYCLE_SECONDS: int = 1800
    DB_STATEMENT_TIMEOUT_MS: int = 5000
    REDIS_URL: str = ""
    #: Если true — /ready падает при недоступном Redis. По умолчанию false:
    #: без Redis rate limit уходит в память, сервис продолжает работать.
    REDIS_REQUIRED: bool = False
    REDIS_HOST: str = "localhost"
    REDIS_PORT: int = 6379
    REDIS_PASSWORD: str = ""
    REDIS_DB: int = 0

    # Сайт и раздача APK: последний релиз забираем с GitHub и кэшируем на сервере.
    GITHUB_REPO: str = "VKmoto/AiKeyBot"
    #: Токен не обязателен: публичный репозиторий читается без него, но с токеном
    #: выше лимит GitHub API (60 запросов в час на IP).
    GITHUB_TOKEN: str = ""
    #: Имя APK-ассета в релизе.
    APK_ASSET_NAME: str = "AiKeyBot-Keyboard.apk"
    #: Каталог кэша APK; пусто — backend/app/data/apk.
    APK_CACHE_DIR: str = ""
    #: Путь к USER_GUIDE.md; пусто — ищем /app/USER_GUIDE.md и корень репозитория.
    GUIDE_PATH: str = ""
    #: Каталог юридических документов; пусто — /app/legal или legal/ рядом с репозиторием.
    LEGAL_DIR: str = ""
    #: Публичный адрес сайта для canonical/sitemap/llms.txt.
    SITE_URL: str = "https://aikeybot.ru"
    #: Каталог языковых данных для /legal/dictionaries; пусто — volume или репозиторий.
    DICTIONARY_DIR: str = ""
    #: Ссылка на страницу приложения в RuStore (основной канал). Пусто — «скоро в RuStore».
    RU_STORE_URL: str = ""
    #: Как часто сервер сам перепроверяет и обновляет APK (часы).
    APK_REFRESH_HOURS: int = 6

    @property
    def database_url(self) -> str:
        """Итоговый URL БД: явная строка → дискретные POSTGRES_* → SQLite по умолчанию."""
        if self.DATABASE_URL:
            return self.DATABASE_URL
        if self.POSTGRES_HOST:
            creds = f"{self.POSTGRES_USER}:{self.POSTGRES_PASSWORD}" if self.POSTGRES_USER else ""
            at = "@" if creds else ""
            return f"postgresql+asyncpg://{creds}{at}{self.POSTGRES_HOST}:{self.POSTGRES_PORT}/{self.POSTGRES_DB}"
        return "sqlite+aiosqlite:///./aikeybot.db"

    @property
    def redis_url(self) -> str:
        """Итоговый URL Redis: явная строка → дискретные REDIS_* → локальный по умолчанию.

        Убираем кавычки, которые часто попадают в `.env` вместе со значением
        (`REDIS_URL="redis://..."`), и собираем URL из частей без дублирования
        порта, если хост записан как ``redis:6379``. Пароль кодируется: символы
        `@ : /` иначе ломают разбор URL и дают «порт не число».
        """
        explicit = self.REDIS_URL.strip().strip('"').strip("'")
        if explicit:
            return explicit

        host = self.REDIS_HOST.strip().strip('"').strip("'")
        port = self.REDIS_PORT
        if host.startswith(("redis://", "rediss://")):
            return host
        # Хост мог быть записан вместе с портом: redis:6379.
        if host.count(":") == 1:
            host_part, port_part = host.rsplit(":", 1)
            if port_part.isdigit():
                host, port = host_part, int(port_part)

        auth = f":{quote(self.REDIS_PASSWORD, safe='')}@" if self.REDIS_PASSWORD else ""
        return f"redis://{auth}{host}:{port}/{self.REDIS_DB}"

    @property
    def cors_origins_list(self) -> list[str]:
        """Список origin для CORS: пустые элементы отбрасываем."""
        return [item.strip() for item in self.CORS_ORIGINS.split(",") if item.strip()]

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore"
    )


settings = Settings()