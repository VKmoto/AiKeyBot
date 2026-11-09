from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession

from app.core.config import settings
from app.models.database import Base

engine = create_async_engine(settings.database_url, echo=False)
async_session = async_sessionmaker(engine, expire_on_commit=False, class_=AsyncSession)


async def init_db():
    """Схему в production создают Alembic-миграции (см. migrations/).

    В development/testing таблицы создаём автоматически, чтобы не требовать
    `alembic upgrade` на каждом локальном запуске. Никаких DROP TABLE на старте.
    """
    if settings.APP_ENV in ("development", "testing"):
        async with engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)


async def get_db():
    async with async_session() as session:
        yield session
