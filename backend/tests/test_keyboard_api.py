"""Тесты Keyboard API: авторизация, тариф, rate-limit, лимиты и проверка AI."""
import pytest
from httpx import ASGITransport, AsyncClient

from app.api import keyboard as kb
from app.core.ai import ai_router
from app.core.config import settings
from app.main import app


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _testing(monkeypatch) -> None:
    monkeypatch.setattr(settings, "APP_ENV", "testing")


def _production(monkeypatch, key: str = "secret-key") -> None:
    monkeypatch.setattr(settings, "APP_ENV", "production")
    monkeypatch.setattr(settings, "SECRET_KEY", key)
    monkeypatch.setattr(settings, "MASTER_DEV_KEY", "master-key")
    monkeypatch.setattr(settings, "MASTER_TELEGRAM_ID", 0)


@pytest.mark.asyncio
async def test_status_ok_in_testing(monkeypatch):
    _testing(monkeypatch)
    async with _client() as client:
        response = await client.get("/api/v1/keyboard/status")
    assert response.status_code == 200
    body = response.json()
    assert body["ok"] is True
    assert body["tier"] in ("start", "pro", "business")


@pytest.mark.asyncio
async def test_missing_api_key_returns_401(monkeypatch):
    _production(monkeypatch)
    async with _client() as client:
        response = await client.get("/api/v1/keyboard/status")
    assert response.status_code == 401


@pytest.mark.asyncio
async def test_valid_api_key_passes(monkeypatch):
    _production(monkeypatch, key="secret-key")
    async with _client() as client:
        response = await client.get(
            "/api/v1/keyboard/status", headers={"X-API-Key": "secret-key"}
        )
    assert response.status_code == 200


@pytest.mark.asyncio
async def test_rate_limit_returns_429(monkeypatch):
    _production(monkeypatch, key="secret-key")
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", True)
    monkeypatch.setattr(settings, "RATE_LIMIT_REQUESTS", 2)
    kb._rate_hits.clear()
    headers = {"X-API-Key": "secret-key"}
    async with _client() as client:
        first = await client.get("/api/v1/keyboard/status", headers=headers)
        second = await client.get("/api/v1/keyboard/status", headers=headers)
        third = await client.get("/api/v1/keyboard/status", headers=headers)
    assert first.status_code == 200
    assert second.status_code == 200
    assert third.status_code == 429


@pytest.mark.asyncio
async def test_stylize_forbidden_for_start_tier(monkeypatch):
    _production(monkeypatch, key="secret-key")
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/stylize",
            headers={"X-API-Key": "secret-key"},
            json={"text": "привет", "style": "деловой"},
        )
    assert response.status_code == 403


@pytest.mark.asyncio
async def test_fix_spelling_returns_trimmed_text(monkeypatch):
    _testing(monkeypatch)

    async def fake_complete(*args, **kwargs):
        return "  исправлено  "

    monkeypatch.setattr(ai_router, "complete", fake_complete)
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/fix-spelling", json={"text": "исправленно"}
        )
    assert response.status_code == 200
    assert response.json()["corrected"] == "исправлено"


@pytest.mark.asyncio
async def test_smart_reply_returns_three_suggestions(monkeypatch):
    _testing(monkeypatch)

    async def fake_complete(*args, **kwargs):
        return "1. Да\n2. Нет\n3. Позже"

    monkeypatch.setattr(ai_router, "complete", fake_complete)
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/smart-reply", json={"context_text": "Привет"}
        )
    assert response.status_code == 200
    assert response.json()["suggestions"] == ["Да", "Нет", "Позже"]


@pytest.mark.asyncio
async def test_text_too_long_returns_422(monkeypatch):
    _testing(monkeypatch)
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/fix-spelling", json={"text": "x" * 4001}
        )
    assert response.status_code == 422


@pytest.mark.asyncio
async def test_stt_too_large_returns_413(monkeypatch):
    _testing(monkeypatch)
    monkeypatch.setattr(settings, "MAX_STT_UPLOAD_BYTES", 10)
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/stt",
            files={"file": ("audio.wav", b"x" * 20, "audio/wav")},
        )
    assert response.status_code == 413


@pytest.mark.asyncio
async def test_ai_check_ok(monkeypatch):
    _testing(monkeypatch)

    async def fake_complete(*args, **kwargs):
        return "ok"

    monkeypatch.setattr(ai_router, "complete", fake_complete)
    async with _client() as client:
        response = await client.post("/api/v1/keyboard/ai-check")
    assert response.status_code == 200
    assert response.json()["ok"] is True


@pytest.mark.asyncio
async def test_ai_check_reports_unavailable(monkeypatch):
    _testing(monkeypatch)

    async def failing_complete(*args, **kwargs):
        raise RuntimeError("AI down")

    monkeypatch.setattr(ai_router, "complete", failing_complete)
    async with _client() as client:
        response = await client.post("/api/v1/keyboard/ai-check")
    assert response.status_code == 502
