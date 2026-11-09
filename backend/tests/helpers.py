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
    OwnerClaimCode,
    OwnerDevice,
    DeviceOrder,
    DeviceOverride,
    DeviceToken,
    RecoveryCode,
    DeviceLink,
    KeyboardTemplate,
    PairingCode,
    Payment,
    PaymentEvent,
    PromoCode,
    TelegramUpdate,
    OutboxMessage,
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
            TelegramUpdate,
            OutboxMessage,
            Payment,
            PaymentEvent,
            Booking,
            DeviceApiKey,
            OwnerClaimCode,
            OwnerDevice,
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


async def issue_device_key(device_id: str = "test-device") -> str:
    """
    Регистрирует устройство напрямую в БД и возвращает его персональный ключ.

    Нужно тестам production-режима: общих ключей больше нет, каждый запрос
    должен идти с ключом конкретного устройства.
    """
    from app.models.database import DeviceApiKey
    from app.services import subscription

    plain = subscription.new_secret()
    async with async_session() as session:
        session.add(
            DeviceApiKey(device_id=device_id, key_hash=subscription.hash_secret(plain))
        )
        await session.commit()
    return plain
