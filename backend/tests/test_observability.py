"""Наблюдаемость: request_id, JSON-логи, метрики RED."""
import json
import logging

import pytest
from httpx import ASGITransport, AsyncClient

from app.core import metrics
from app.core.config import settings
from app.core.logging import JsonFormatter, request_id_var
from app.main import app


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
