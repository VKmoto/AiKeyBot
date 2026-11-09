"""Наблюдаемость: request_id, JSON-логи, метрики RED."""
import json
import logging

import pytest
from httpx import ASGITransport, AsyncClient

from app.core import metrics
from app.core.config import settings
from app.core.logging import JsonFormatter, request_id_var
from app.core.db import async_session
from app.main import app
from app.models.database import OutboxMessage, TelegramUpdate
from tests.helpers import reset_db


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def test_json_formatter_includes_request_id():
    token = request_id_var.set("req-123")
    try:
        record = logging.LogRecord(
            "test", logging.INFO, __file__, 1, "hello", None, None
        )
        payload = json.loads(JsonFormatter().format(record))
    finally:
        request_id_var.reset(token)

    assert payload["message"] == "hello"
    assert payload["request_id"] == "req-123"


@pytest.mark.asyncio
async def test_response_has_request_id_header():
    async with _client() as client:
        response = await client.get("/health")

    assert response.status_code == 200
    assert response.headers["X-Request-ID"]


@pytest.mark.asyncio
async def test_metrics_require_token_when_configured(monkeypatch):
    monkeypatch.setattr(settings, "METRICS_TOKEN", "secret")
    metrics.reset_metrics()

    async with _client() as client:
        denied = await client.get("/metrics")
        allowed = await client.get("/metrics", headers={"X-Metrics-Token": "secret"})
        await client.get("/health")
        with_requests = await client.get("/metrics", headers={"X-Metrics-Token": "secret"})

    assert denied.status_code == 404
    assert allowed.status_code == 200
    assert "aikeybot_http_requests_total" in with_requests.text
    assert 'path="/health"' in with_requests.text


@pytest.mark.asyncio
async def test_metrics_include_queue_state(monkeypatch):
    await reset_db()
    async with async_session() as session:
        session.add(TelegramUpdate(update_id=9901, payload="{}"))
        session.add(OutboxMessage(kind="test", payload="{}", dedupe_key="obs-1"))
        await session.commit()

    monkeypatch.setattr(settings, "METRICS_TOKEN", "secret")
    async with _client() as client:
        response = await client.get("/metrics", headers={"X-Metrics-Token": "secret"})

    assert response.status_code == 200
    assert 'aikeybot_queue_pending{queue="telegram_updates",status="pending"} 1' in response.text
    assert 'aikeybot_queue_pending{queue="outbox_messages",status="pending"} 1' in response.text
    assert 'aikeybot_queue_oldest_seconds{queue="telegram_updates"}' in response.text
