"""Общие хелперы для тестов: чистая тестовая БД (SQLite)."""
from sqlalchemy import delete

from app.api.keyboard import clear_auth_caches
from app.core.db import async_session, engine
from app.models.database import (
    Base,
    Booking,
    BotMessage,
    BotSetting,
    BusinessConnection,
    Device,
    DeviceApiKey,
    DeviceOrder,
    DeviceOverride,
    DeviceToken,
    RecoveryCode,
    DeviceLink,
    KeyboardTemplate,
    PairingCode,
    Payment,
    PromoCode,
    User,
)


async def reset_db() -> None:
    """Создаёт таблицы (если их нет) и очищает данные перед тестом."""
    clear_auth_caches()
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
    async with async_session() as session:
        for model in (
            BotMessage,
            DeviceLink,
            PairingCode,
            KeyboardTemplate,
            BotSetting,
            PromoCode,
            Payment,
            Booking,
            DeviceApiKey,
            DeviceOrder,
            DeviceOverride,
            DeviceToken,
            RecoveryCode,
            BusinessConnection,
            Device,
            User,
        ):
            await session.execute(delete(model))
        await session.commit()
