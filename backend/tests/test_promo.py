"""Тесты промокодов: активация Pro на устройстве и одноразовость."""
import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import select

from app.core.db import async_session
from app.main import app
from app.models.database import Device, PromoCode
from tests.helpers import reset_db


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


@pytest.mark.asyncio
async def test_redeem_unknown_code_returns_404():
    await reset_db()
    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/promo/redeem",
            json={"code": "NOPE", "device_id": "dev-1"},
        )
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_redeem_activates_pro_and_is_single_use():
    await reset_db()
    async with async_session() as session:
        session.add(PromoCode(code="AIKEY-TEST", created_by=1))
        await session.commit()

    async with _client() as client:
        first = await client.post(
            "/api/v1/keyboard/promo/redeem",
            json={"code": "AIKEY-TEST", "device_id": "dev-1"},
        )
        second = await client.post(
            "/api/v1/keyboard/promo/redeem",
            json={"code": "AIKEY-TEST", "device_id": "dev-2"},
        )

    assert first.status_code == 200
    assert first.json()["ok"] is True
    assert second.status_code == 409

    async with async_session() as session:
        device = (await session.execute(select(Device).where(Device.device_id == "dev-1"))).scalar_one()
    assert device.pro_until is not None


@pytest.mark.asyncio
async def test_status_reports_pro_for_redeemed_device():
    await reset_db()
    async with async_session() as session:
        session.add(PromoCode(code="AIKEY-STATUS", created_by=1))
        await session.commit()

    async with _client() as client:
        await client.post(
            "/api/v1/keyboard/promo/redeem",
            json={"code": "AIKEY-STATUS", "device_id": "dev-3"},
        )
        status = await client.get(
            "/api/v1/keyboard/status",
            headers={"X-Device-Id": "dev-3"},
        )

    assert status.status_code == 200
    assert status.json()["tier"] == "pro"
