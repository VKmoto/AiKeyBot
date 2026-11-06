from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession
from app.core.config import settings
from app.models.database import Base

engine = create_async_engine(settings.database_url, echo=False)
async_session = async_sessionmaker(engine, expire_on_commit=False, class_=AsyncSession)


async def init_db():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
        # Одноразовая уборка: таблица правил автоответчика больше не существует
        # (шаблоны переехали в клавиатуру). create_all умеет создавать таблицы,
        # но не удалять, поэтому чистим явно. Данных в ней нет.
        await conn.execute(text("DROP TABLE IF EXISTS faq_rules"))


async def get_db():
    async with async_session() as session:
        yield session
