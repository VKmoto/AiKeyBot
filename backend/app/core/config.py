from pydantic_settings import BaseSettings, SettingsConfigDict
from typing import Optional


class Settings(BaseSettings):
    APP_ENV: str = "development"
    APP_HOST: str = "0.0.0.0"
    APP_PORT: int = 8000
    SECRET_KEY: str = "insecure-default-secret-key"

    # Telegram Bot
    BOT_TOKEN: str = ""
    WEBHOOK_URL: Optional[str] = None
    WEBHOOK_PATH: str = "/api/v1/bot/webhook"
    WEBHOOK_SECRET: str = "default_secret"

    # AI Configuration (OpenAI-compatible)
    AI_BASE_URL: str = "https://api.deepseek.com/v1"
    AI_API_KEY: str = ""
    AI_DEFAULT_MODEL: str = "deepseek-chat"
    AI_FAST_MODEL: str = "deepseek-chat"

    # STT Whisper
    WHISPER_BASE_URL: str = "https://api.openai.com/v1"
    WHISPER_API_KEY: str = ""

    # Master Owner & Developer Settings (Тестовый режим)
    MASTER_TELEGRAM_ID: int = 0  # Твой Telegram User ID (будет Pro навсегда и иметь админ-команды)
    MASTER_DEV_KEY: str = "aikeybot_dev_secret_2026"  # Мастер-ключ для моментального переключения тарифа

    # Payment Gateways (Robokassa & YooKassa)
    ROBOKASSA_MERCHANT_LOGIN: str = ""
    ROBOKASSA_PASSWORD_1: str = ""
    ROBOKASSA_PASSWORD_2: str = ""
    ROBOKASSA_IS_TEST: bool = True

    YOOKASSA_SHOP_ID: str = ""
    YOOKASSA_SECRET_KEY: str = ""

    # Database & Redis
    DATABASE_URL: str = "sqlite+aiosqlite:///./aikeybot.db"
    REDIS_URL: str = "redis://localhost:6379/0"

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore"
    )


settings = Settings()
