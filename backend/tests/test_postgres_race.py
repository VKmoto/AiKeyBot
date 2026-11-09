"""Race-тест на реальном Postgres: два параллельных промокода.

Без Docker/`TEST_POSTGRES_URL` тест пропускается — локально и в обычном CI он не
тормозит. Запуск:
    pip install -r backend/requirements-dev.txt
    docker run -d -p 5432:5432 -e POSTGRES_PASSWORD=postgres postgres:16-alpine
    TEST_POSTGRES_URL=postgresql+asyncpg://postgres:postgres@localhost:5432/postgres \
      pytest backend/tests/test_postgres_race.py -q
"""
import asyncio
import os

import pytest
from fastapi import HTTPException
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

import app.api.keyboard as kb
from app.models.database import Base, PromoCode


def _postgres_url() -> str:
    url = os.getenv("TEST_POSTGRES_URL")
    if url:
        return url
    try:
        from testcontainers.postgres import PostgresContainer
    except Exception:  # noqa: BLE001
        pytest.skip("нет TEST_POSTGRES_URL и testcontainers")
    try:
        container = PostgresContainer("postgres:16-alpine")
        container.start()
    except Exception:  # noqa: BLE001
        pytest.skip("Docker недоступен для testcontainers")
    url = container.get_connection_url()
    return url.replace("postgresql+psycopg2://", "postgresql+asyncpg://").replace(
        "postgresql://", "postgresql+asyncpg://"
    )


@pytest.mark.asyncio
async def test_parallel_promo_redeem_redeems_once(monkeypatch):
    url = _postgres_url()
    engine = create_async_engine(url)
    session_factory = async_sessionmaker(engine, expire_on_commit=False)
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    monkeypatch.setattr(kb, "async_session", session_factory)
    async with session_factory() as session:
        session.add(PromoCode(code="RACE-CODE", created_by=1))
        await session.commit()

    async def redeem(device: str):
        return await kb.redeem_promo(
            kb.PromoRedeemRequest(code="RACE-CODE", device_id=device)
        )

    results = await asyncio.gather(
        redeem("device-a"),
        redeem("device-b"),
        return_exceptions=True,
    )
    successes = [r for r in results if not isinstance(r, Exception)]
    conflicts = [r for r in results if isinstance(r, HTTPException) and r.status_code == 409]

    assert len(successes) == 1
    assert len(conflicts) == 1
    await engine.dispose()
