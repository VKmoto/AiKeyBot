"""Тесты персональных ключей устройства и переключателя тарифа владельца."""
from datetime import timedelta

import pytest
from httpx import ASGITransport, AsyncClient

from app.api import keyboard as kb
from app.core.ai import ai_router
from app.core.config import settings
from app.core.db import async_session
from app.main import app
from app.models.database import OwnerClaimCode, utcnow
from app.services import subscription
from tests.helpers import reset_db


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


async def _post(path: str, json=None, headers=None):
    async with _client() as client:
        return await client.post(path, json=json, headers=headers)


async def _get(path: str, headers=None):
    async with _client() as client:
        return await client.get(path, headers=headers)


def _production(monkeypatch) -> None:
    monkeypatch.setattr(settings, "APP_ENV", "production")
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", False)
    kb.clear_auth_caches()


async def _register(device_id: str) -> dict:
    response = await _post("/api/v1/keyboard/register", headers={"X-Device-Id": device_id})
    assert response.status_code == 200, response.text
    return response.json()


async def _status(key: str, device_id: str) -> dict:
    response = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": device_id, "X-API-Key": key},
    )
    assert response.status_code == 200, response.text
    return response.json()


async def _template(key: str, device_id: str):
    async def fake_complete(*args, **kwargs):
        return "ответ"

    async with _client() as client:
        return await client.post(
            "/api/v1/keyboard/template",
            headers={"X-Device-Id": device_id, "X-API-Key": key},
            json={"command": "/followup", "prompt": "напиши", "is_prompt": True},
        )


# ---------------------------------------------------------
# Персональный ключ устройства
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_first_registered_device_becomes_owner(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    first = await _register("dev-1")
    second = await _register("dev-2")

    assert first["owner"] is True
    assert second["owner"] is False
    assert len(first["api_key"]) >= 32

    # Статус: владелец только у первого устройства.
    assert (await _status(first["api_key"], "dev-1"))["owner"] is True
    assert (await _status(second["api_key"], "dev-2"))["owner"] is False


@pytest.mark.asyncio
async def test_registered_key_unlocks_api_and_unknown_key_is_rejected(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    registered = await _register("dev-1")

    ok = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "X-API-Key": registered["api_key"]},
    )
    assert ok.status_code == 200
    assert ok.json()["tier"] == "start"

    denied = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "X-API-Key": "not-a-real-key"},
    )
    assert denied.status_code == 401

    missing = await _get("/api/v1/keyboard/status", headers={"X-Device-Id": "dev-1"})
    assert missing.status_code == 401


@pytest.mark.asyncio
async def test_reregistration_rotates_key_and_keeps_owner(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    first = await _register("dev-1")
    second = await _register("dev-1")

    assert second["api_key"] != first["api_key"]
    old = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "X-API-Key": first["api_key"]},
    )
    assert old.status_code == 401

    fresh = await _status(second["api_key"], "dev-1")
    assert fresh["owner"] is True  # владелец не «переезжает» при смене ключа


@pytest.mark.asyncio
async def test_register_requires_device_id(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    assert (await _post("/api/v1/keyboard/register")).status_code == 400


# ---------------------------------------------------------
# Переключатель PRO/START у устройства владельца
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_owner_can_switch_tier(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    async def fake_complete(*args, **kwargs):
        return "ответ"

    monkeypatch.setattr(ai_router, "complete", fake_complete)
    owner = await _register("dev-1")

    switched = await _post(
        "/api/v1/keyboard/dev-tier",
        headers={"X-Device-Id": "dev-1", "X-API-Key": owner["api_key"]},
        json={"tier": "start"},
    )
    assert switched.status_code == 200
    assert (await _status(owner["api_key"], "dev-1"))["tier"] == "start"
    assert (await _template(owner["api_key"], "dev-1")).status_code == 403

    await _post(
        "/api/v1/keyboard/dev-tier",
        headers={"X-Device-Id": "dev-1", "X-API-Key": owner["api_key"]},
        json={"tier": "pro"},
    )
    assert (await _status(owner["api_key"], "dev-1"))["tier"] == "pro"
    assert (await _template(owner["api_key"], "dev-1")).status_code == 200


@pytest.mark.asyncio
async def test_other_devices_cannot_switch_tier(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    await _register("dev-1")
    other = await _register("dev-2")

    response = await _post(
        "/api/v1/keyboard/dev-tier",
        headers={"X-Device-Id": "dev-2", "X-API-Key": other["api_key"]},
        json={"tier": "pro"},
    )
    assert response.status_code == 403
    assert (await _status(other["api_key"], "dev-2"))["tier"] == "start"


# ---------------------------------------------------------
# Назначение устройства владельца по коду из бота
# ---------------------------------------------------------

async def _seed_claim_code(code: str = "CLAIM123", ttl_minutes: int = 10) -> None:
    async with async_session() as session:
        session.add(
            OwnerClaimCode(
                code_hash=subscription.hash_secret(code),
                expires_at=utcnow() + timedelta(minutes=ttl_minutes),
            )
        )
        await session.commit()


@pytest.mark.asyncio
async def test_owner_claim_moves_owner_to_the_calling_device(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    first = await _register("dev-1")
    second = await _register("dev-2")
    # Пока владельцем остаётся первое устройство.
    assert (await _status(first["api_key"], "dev-1"))["owner"] is True

    await _seed_claim_code()
    claimed = await _post(
        "/api/v1/keyboard/owner/claim",
        headers={"X-API-Key": second["api_key"]},
        json={"code": "claim123"},
    )
    assert claimed.status_code == 200
    assert claimed.json() == {"owner": True, "device_id": "dev-2"}

    assert (await _status(second["api_key"], "dev-2"))["owner"] is True
    assert (await _status(first["api_key"], "dev-1"))["owner"] is False

    # Код одноразовый.
    again = await _post(
        "/api/v1/keyboard/owner/claim",
        headers={"X-API-Key": first["api_key"]},
        json={"code": "CLAIM123"},
    )
    assert again.status_code == 409


@pytest.mark.asyncio
async def test_owner_claim_rejects_unknown_and_expired_codes(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    device = await _register("dev-1")
    await _seed_claim_code("OLDCODE1", ttl_minutes=-1)

    unknown = await _post(
        "/api/v1/keyboard/owner/claim",
        headers={"X-API-Key": device["api_key"]},
        json={"code": "NOSUCH12"},
    )
    expired = await _post(
        "/api/v1/keyboard/owner/claim",
        headers={"X-API-Key": device["api_key"]},
        json={"code": "OLDCODE1"},
    )
    assert unknown.status_code == 404
    assert expired.status_code == 410


@pytest.mark.asyncio
async def test_owner_device_env_override(monkeypatch):
    _production(monkeypatch)
    monkeypatch.setattr(settings, "OWNER_DEVICE_ID", "chosen-device")
    await reset_db()

    first = await _register("dev-1")
    chosen = await _register("chosen-device")

    assert (await _status(chosen["api_key"], "chosen-device"))["owner"] is True
    assert (await _status(first["api_key"], "dev-1"))["owner"] is False
