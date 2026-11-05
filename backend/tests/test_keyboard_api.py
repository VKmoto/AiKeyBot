"""Тесты Keyboard API: авторизация, тариф, rate-limit, лимиты и проверка AI."""
import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import select

from app.api import keyboard as kb
from app.core.ai import ai_router
from app.core.config import settings
from app.core.db import async_session
from app.main import app
from app.models.database import User
from tests.helpers import reset_db


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _testing(monkeypatch) -> None:
    monkeypatch.setattr(settings, "APP_ENV", "testing")


def _production(monkeypatch, key: str = "secret-key") -> None:
    monkeypatch.setattr(settings, "APP_ENV", "production")
    monkeypatch.setattr(settings, "SECRET_KEY", key)
    monkeypatch.setattr(settings, "MASTER_DEV_KEY", "master-key")
    monkeypatch.setattr(settings, "MASTER_TELEGRAM_ID", 0)
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", False)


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
async def test_stylize_accepts_long_custom_style(monkeypatch):
    """Пользовательский стиль в пару предложений — штатный сценарий, а не 422.

    Регрессия: лимит поля style был 64 символа, поэтому стиль вида
    «Название: промпт» длиннее одного предложения падал с 422, и в клавиатуре
    это выглядело как «нажал — и ничего не произошло».
    """
    _testing(monkeypatch)
    captured = {}

    async def fake_complete(*args, **kwargs):
        captured["system"] = kwargs.get("system_prompt", "")
        return "  готовый текст  "

    monkeypatch.setattr(ai_router, "complete", fake_complete)
    long_style = "Дружелюбный продавец: " + "Пиши тепло и коротко, с эмодзи. " * 15
    assert 64 < len(long_style) <= kb.MAX_STYLE_LENGTH

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/stylize",
            json={"text": "привет", "style": long_style},
        )

    assert response.status_code == 200
    body = response.json()
    assert body["stylized"] == "готовый текст"
    assert body["style_used"] == long_style
    assert long_style in captured["system"]


@pytest.mark.asyncio
async def test_stylize_rejects_style_over_limit(monkeypatch):
    _testing(monkeypatch)
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/stylize",
            json={"text": "привет", "style": "я" * (kb.MAX_STYLE_LENGTH + 1)},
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


@pytest.mark.asyncio
async def test_tier_switch_requires_master_key(monkeypatch):
    _production(monkeypatch, key="secret-key")
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/tier",
            headers={"X-API-Key": "secret-key"},
            json={"tier": "pro"},
        )
    assert response.status_code == 403


@pytest.mark.asyncio
async def test_tier_switch_updates_owner(monkeypatch):
    _production(monkeypatch, key="secret-key")
    monkeypatch.setattr(settings, "MASTER_TELEGRAM_ID", 4242)
    await reset_db()
    async with async_session() as session:
        session.add(User(telegram_id=4242, tier="start"))
        await session.commit()

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/tier",
            headers={"X-API-Key": "master-key"},
            json={"tier": "pro"},
        )

    assert response.status_code == 200
    assert response.json()["tier"] == "pro"
    async with async_session() as session:
        user = (await session.execute(select(User).where(User.telegram_id == 4242))).scalar_one()
    assert user.tier == "pro"


@pytest.mark.asyncio
async def test_fix_spelling_provider_error_returns_502(monkeypatch):
    """403/429 от AI-провайдера должны превращаться в 502 с причиной, а не в 500."""
    _testing(monkeypatch)
    from app.core.ai import AIProviderError

    async def boom(*args, **kwargs):
        raise AIProviderError(403, "model not available")

    monkeypatch.setattr(kb.ai_router, "complete", boom)
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/fix-spelling",
            json={"text": "привет"},
        )

    assert response.status_code == 502
    detail = response.json()["detail"]
    assert "403" in detail
    assert "AI-провайдер" in detail
