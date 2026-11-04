"""Тесты webhook-а: защита от повторной доставки и всегда 200 для Telegram."""
import pytest
from httpx import ASGITransport, AsyncClient

import app.main as main
from app.core.config import settings
from app.main import app


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _disable_secret(monkeypatch) -> None:
    monkeypatch.setattr(settings, "WEBHOOK_SECRET", "")
    monkeypatch.setattr(main, "bot", object())


@pytest.mark.asyncio
async def test_duplicate_update_id_is_ignored(monkeypatch):
    calls = []

    async def fake_feed(bot, update):
        calls.append(update.update_id)

    monkeypatch.setattr(main.dp, "feed_update", fake_feed)
    _disable_secret(monkeypatch)
    main._seen_update_ids.clear()

    async with _client() as client:
        first = await client.post(settings.WEBHOOK_PATH, json={"update_id": 7001})
        second = await client.post(settings.WEBHOOK_PATH, json={"update_id": 7001})

    assert first.status_code == 200
    assert second.status_code == 200
    assert calls == [7001]


@pytest.mark.asyncio
async def test_webhook_returns_200_on_handler_error(monkeypatch):
    async def boom(bot, update):
        raise RuntimeError("boom")

    monkeypatch.setattr(main.dp, "feed_update", boom)
    _disable_secret(monkeypatch)
    main._seen_update_ids.clear()

    async with _client() as client:
        response = await client.post(settings.WEBHOOK_PATH, json={"update_id": 7002})

    assert response.status_code == 200
