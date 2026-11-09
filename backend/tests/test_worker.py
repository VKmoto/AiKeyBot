"""Воркер: обработка Telegram updates и transactional outbox."""
from types import SimpleNamespace

import pytest
from sqlalchemy import select

import app.worker as worker
from app.core.db import async_session
from app.models.database import OutboxMessage, TelegramUpdate
from app.services import outbox
from tests.helpers import reset_db


@pytest.mark.asyncio
async def test_worker_processes_telegram_update(monkeypatch):
    await reset_db()
    calls = []

    async def fake_feed(bot, update):
        calls.append(update.update_id)

    monkeypatch.setattr(worker, "bot", object())
    monkeypatch.setattr(worker, "dp", SimpleNamespace(feed_update=fake_feed))

    async with async_session() as session:
        session.add(TelegramUpdate(update_id=8001, payload='{"update_id": 8001}'))
        await session.commit()

    processed = await worker.process_telegram_updates()

    assert processed == 1
    assert calls == [8001]
    async with async_session() as session:
        row = (await session.execute(select(TelegramUpdate))).scalar_one()
    assert row.status == "done"
    assert row.processed_at is not None


@pytest.mark.asyncio
async def test_worker_marks_failed_update_for_retry(monkeypatch):
    await reset_db()

    async def boom(bot, update):
        raise RuntimeError("boom")

    monkeypatch.setattr(worker, "bot", object())
    monkeypatch.setattr(worker, "dp", SimpleNamespace(feed_update=boom))

    async with async_session() as session:
        session.add(TelegramUpdate(update_id=8002, payload='{"update_id": 8002}'))
        await session.commit()

    assert await worker.process_telegram_updates() == 1
    async with async_session() as session:
        row = (await session.execute(select(TelegramUpdate))).scalar_one()
    assert row.status == "failed"
    assert row.attempts == 1
    assert row.next_attempt_at is not None
    assert "boom" in (row.last_error or "")


@pytest.mark.asyncio
async def test_outbox_handler_runs_once(monkeypatch):
    await reset_db()
    received = []

    async def handler(payload):
        received.append(payload["order"])

    worker.register_outbox_handler("test-kind", handler)
    async with async_session() as session:
        assert await outbox.enqueue(session, "test-kind", {"order": 42}, dedupe_key="order-42")
        assert not await outbox.enqueue(session, "test-kind", {"order": 42}, dedupe_key="order-42")
        await session.commit()

    assert await worker.process_outbox() == 1
    assert received == [42]
    async with async_session() as session:
        row = (await session.execute(select(OutboxMessage))).scalar_one()
    assert row.status == "done"
    assert row.dedupe_key == "order-42"
