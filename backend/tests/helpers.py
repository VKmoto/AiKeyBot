"""Общие хелперы для тестов: чистая тестовая БД (SQLite)."""
from sqlalchemy import delete

from app.core.db import async_session, engine
from app.models.database import (
    Base,
    Booking,
    BotMessage,
    BusinessConnection,
    Payment,
    User,
)


async def reset_db() -> None:
    """Создаёт таблицы (если их нет) и очищает данные перед тестом."""
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
    async with async_session() as session:
        for model in (BotMessage, Payment, Booking, BusinessConnection, User):
            await session.execute(delete(model))
        await session.commit()
