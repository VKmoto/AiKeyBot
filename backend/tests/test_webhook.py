"""Вебхук: быстрый ack, durable-дедупликация update_id, обработка в воркере."""
import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import func, select

import app.main as main
from app.core.config import settings
from app.core.db import async_session
from app.main import app
from app.models.database import TelegramUpdate
from tests.helpers import reset_db


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _disable_secret(monkeypatch) -> None:
    monkeypatch.setattr(settings, "WEBHOOK_SECRET", "")
    monkeypatch.setattr(main, "bot", object())


@pytest.mark.asyncio
async def test_webhook_enqueues_update_without_processing(monkeypatch):
    await reset_db()
    calls = []

    async def fake_feed(bot, update):
        calls.append(update.update_id)

    monkeypatch.setattr(main.dp, "feed_update", fake_feed)
    _disable_secret(monkeypatch)

    async with _client() as client:
        response = await client.post(settings.WEBHOOK_PATH, json={"update_id": 7001})

    assert response.status_code == 200
    assert calls == []  # обработка — не в вебхуке
    async with async_session() as session:
        count = await session.scalar(select(func.count()).select_from(TelegramUpdate))
    assert count == 1


@pytest.mark.asyncio
async def test_duplicate_update_id_is_ignored(monkeypatch):
    await reset_db()
    _disable_secret(monkeypatch)

    async with _client() as client:
        first = await client.post(settings.WEBHOOK_PATH, json={"update_id": 7002})
        second = await client.post(settings.WEBHOOK_PATH, json={"update_id": 7002})

    assert first.status_code == second.status_code == 200
    async with async_session() as session:
        count = await session.scalar(select(func.count()).select_from(TelegramUpdate))
    assert count == 1


@pytest.mark.asyncio
async def test_webhook_returns_200_for_bad_json(monkeypatch):
    _disable_secret(monkeypatch)

    async with _client() as client:
        response = await client.post(
            settings.WEBHOOK_PATH,
            content=b"not-json",
            headers={"Content-Type": "application/json"},
        )

    assert response.status_code == 200
