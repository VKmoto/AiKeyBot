"""Тесты персональных ключей устройства и Dev-Mode переключения тарифа."""
import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import select

from app.api import keyboard as kb
from app.core.ai import ai_router
from app.core.config import settings
from app.core.db import async_session
from app.main import app
from app.models.database import DeviceApiKey, DeviceOverride
from tests.helpers import reset_db

MASTER_KEY = "master-key"
LEGACY_KEY = "legacy-secret"


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


async def _post(path: str, json=None, headers=None):
    async with _client() as client:
        return await client.post(path, json=json, headers=headers)


async def _get(path: str, headers=None):
    async with _client() as client:
        return await client.get(path, headers=headers)


def _production(monkeypatch, legacy: bool = True) -> None:
    monkeypatch.setattr(settings, "APP_ENV", "production")
    monkeypatch.setattr(settings, "SECRET_KEY", LEGACY_KEY)
    monkeypatch.setattr(settings, "MASTER_DEV_KEY", MASTER_KEY)
    monkeypatch.setattr(settings, "ALLOW_LEGACY_API_KEY", legacy)
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", False)
    kb.clear_auth_caches()


async def _register(device_id: str = "dev-1") -> str:
    response = await _post("/api/v1/keyboard/register", headers={"X-Device-Id": device_id})
    assert response.status_code == 200, response.text
    return response.json()["api_key"]


# ---------------------------------------------------------
# Персональный ключ устройства
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_register_issues_key_that_unlocks_the_api(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    api_key = await _register()
    assert len(api_key) >= 32

    status = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "X-API-Key": api_key},
    )
    assert status.status_code == 200
    assert status.json()["tier"] == "start"

    # Чужой/старый общий ключ больше не подходит (legacy выключен).
    monkeypatch.setattr(settings, "ALLOW_LEGACY_API_KEY", False)
    denied = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "X-API-Key": LEGACY_KEY},
    )
    assert denied.status_code == 401

    async with async_session() as session:
        rows = (await session.execute(select(DeviceApiKey))).scalars().all()
    assert len(rows) == 1
    assert rows[0].device_id == "dev-1"


@pytest.mark.asyncio
async def test_register_rotates_key_on_reinstall(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    first = await _register()
    second = await _register()

    assert second != first
    old = await _get(
        "/api/v1/keyboard/status", headers={"X-Device-Id": "dev-1", "X-API-Key": first}
    )
    assert old.status_code == 401

    new = await _get(
        "/api/v1/keyboard/status", headers={"X-Device-Id": "dev-1", "X-API-Key": second}
    )
    assert new.status_code == 200


@pytest.mark.asyncio
async def test_legacy_key_works_during_transition(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    response = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "X-API-Key": LEGACY_KEY},
    )
    assert response.status_code == 200


@pytest.mark.asyncio
async def test_register_requires_device_id(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    response = await _post("/api/v1/keyboard/register")
    assert response.status_code == 400


# ---------------------------------------------------------
# Dev-Mode: переключение тарифа на своём устройстве
# ---------------------------------------------------------

async def _template(headers):
    async def fake_complete(*args, **kwargs):
        return "ответ"

    return await _post(
        "/api/v1/keyboard/template",
        headers=headers,
        json={"command": "/followup", "prompt": "напиши", "is_prompt": True},
    )


@pytest.mark.asyncio
async def test_master_key_is_pro_until_dev_tier_is_set(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    status = await _get(
        "/api/v1/keyboard/status", headers={"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY}
    )
    assert status.json()["tier"] == "pro"


@pytest.mark.asyncio
async def test_dev_tier_switches_between_start_and_pro(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    async def fake_complete(*args, **kwargs):
        return "ответ"

    monkeypatch.setattr(ai_router, "complete", fake_complete)

    # START: PRO-функции закрыты даже с мастер-ключом.
    switched = await _post(
        "/api/v1/keyboard/dev-tier",
        headers={"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY},
        json={"tier": "start"},
    )
    assert switched.json()["tier"] == "start"

    status = await _get(
        "/api/v1/keyboard/status", headers={"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY}
    )
    assert status.json()["tier"] == "start"
    assert (await _template({"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY})).status_code == 403

    # PRO: снова всё открыто.
    await _post(
        "/api/v1/keyboard/dev-tier",
        headers={"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY},
        json={"tier": "pro"},
    )
    status = await _get(
        "/api/v1/keyboard/status", headers={"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY}
    )
    assert status.json()["tier"] == "pro"
    assert (await _template({"X-Device-Id": "dev-1", "X-API-Key": MASTER_KEY})).status_code == 200

    async with async_session() as session:
        override = (await session.execute(select(DeviceOverride))).scalars().one()
    assert override.tier == "pro"


@pytest.mark.asyncio
async def test_dev_tier_requires_master_key(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    api_key = await _register()
    response = await _post(
        "/api/v1/keyboard/dev-tier",
        headers={"X-Device-Id": "dev-1", "X-API-Key": api_key},
        json={"tier": "pro"},
    )
    assert response.status_code == 403
