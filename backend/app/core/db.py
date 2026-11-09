from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession

from app.core.config import settings
from app.models.database import Base

_IS_POSTGRES = settings.database_url.startswith("postgresql")

_engine_kwargs: dict = {"echo": False, "pool_pre_ping": True}
if _IS_POSTGRES:
    _engine_kwargs.update(
        pool_size=settings.DB_POOL_SIZE,
        max_overflow=settings.DB_MAX_OVERFLOW,
        pool_timeout=settings.DB_POOL_TIMEOUT_SECONDS,
        pool_recycle=settings.DB_POOL_RECYCLE_SECONDS,
        connect_args={
            "server_settings": {
                "statement_timeout": str(settings.DB_STATEMENT_TIMEOUT_MS),
                "application_name": "aikeybot-backend",
            }
        },
    )

engine = create_async_engine(settings.database_url, **_engine_kwargs)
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
