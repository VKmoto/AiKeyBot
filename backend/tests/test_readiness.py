"""Readiness и rate limiting: проверки живости и общий счётчик."""
from types import SimpleNamespace

import pytest
from httpx import ASGITransport, AsyncClient

import app.main as main_module
from app.core.config import settings
from app.main import app
from app.services import ratelimit


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


class _BrokenContext:
    async def __aenter__(self):
        raise RuntimeError("database down")

    async def __aexit__(self, exc_type, exc, tb):
        return False


class _BrokenEngine:
    def connect(self):
        return _BrokenContext()


@pytest.mark.asyncio
async def test_ready_reports_ok_and_checks_database(monkeypatch):
    # В тестах не должно быть реального Redis: readiness не должен ходить в сеть.
    monkeypatch.setattr(
        main_module,
        "settings",
        SimpleNamespace(redis_url="", REDIS_REQUIRED=False, AI_API_KEY="", APP_ENV="testing"),
    )
    async with _client() as client:
        response = await client.get("/ready")

    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "ok"
    assert body["checks"]["database"] == "ok"


@pytest.mark.asyncio
async def test_ready_returns_503_when_database_is_down(monkeypatch):
    monkeypatch.setattr(
        main_module,
        "settings",
        SimpleNamespace(redis_url="", REDIS_REQUIRED=False, AI_API_KEY="", APP_ENV="testing"),
    )
    monkeypatch.setattr(main_module, "engine", _BrokenEngine())

    async with _client() as client:
        response = await client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"]["database"] == "error"


@pytest.mark.asyncio
async def test_rate_limit_falls_back_to_memory_without_redis(monkeypatch):
    monkeypatch.setattr(settings, "REDIS_URL", "")
    monkeypatch.setattr(settings, "RATE_LIMIT_REQUESTS", 2)
    ratelimit.reset_memory()

    assert await ratelimit.allow("unit-test") is True
    assert await ratelimit.allow("unit-test") is True
    assert await ratelimit.allow("unit-test") is False

    ratelimit.reset_memory()


@pytest.mark.asyncio
async def test_ready_tolerates_invalid_redis_url_by_default(monkeypatch):
    monkeypatch.setattr(
        main_module,
        "settings",
        SimpleNamespace(
            redis_url="redis://:secret@redis:notaport/0",
            REDIS_REQUIRED=False,
            AI_API_KEY="",
            APP_ENV="testing",
        ),
    )

    async with _client() as client:
        response = await client.get("/ready")

    assert response.status_code == 200
    assert response.json()["checks"]["redis"] == "invalid"


@pytest.mark.asyncio
async def test_ready_fails_on_invalid_redis_url_when_required(monkeypatch):
    monkeypatch.setattr(
        main_module,
        "settings",
        SimpleNamespace(
            redis_url="redis://:secret@redis:notaport/0",
            REDIS_REQUIRED=True,
            AI_API_KEY="",
            APP_ENV="testing",
        ),
    )

    async with _client() as client:
        response = await client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"]["redis"] == "invalid"
