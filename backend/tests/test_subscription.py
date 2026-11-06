"""Тесты подписки PRO на устройство: тарифы, оплата, токен, восстановление."""
import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import select

from app.api import keyboard as kb
from app.core.ai import ai_router
from app.core.config import settings
from app.core.db import async_session
from app.main import app
from app.models.database import DeviceOrder, PromoCode
from app.services.payments import robokassa
from tests.helpers import reset_db


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


async def _post(path: str, json=None, headers=None):
    async with _client() as client:
        return await client.post(path, json=json, headers=headers)


async def _get(path: str, headers=None):
    async with _client() as client:
        return await client.get(path, headers=headers)


def _testing(monkeypatch) -> None:
    monkeypatch.setattr(settings, "APP_ENV", "testing")
    kb.clear_auth_caches()


def _production(monkeypatch, key: str = "secret-key") -> None:
    monkeypatch.setattr(settings, "APP_ENV", "production")
    monkeypatch.setattr(settings, "SECRET_KEY", key)
    monkeypatch.setattr(settings, "MASTER_DEV_KEY", "master-key")
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", False)
    kb.clear_auth_caches()


async def _subscribe(plan: str, device_id: str, expect: int = 200) -> dict:
    response = await _post(
        "/api/v1/keyboard/subscribe",
        headers={"X-Device-Id": device_id},
        json={"plan": plan},
    )
    assert response.status_code == expect, response.text
    return response.json()


async def _order() -> DeviceOrder:
    """Последний созданный заказ подписки."""
    async with async_session() as session:
        res = await session.execute(select(DeviceOrder).order_by(DeviceOrder.id.desc()).limit(1))
        return res.scalars().one()


async def _pay(invoice_id: str, amount) -> str:
    """Имитирует ResultURL Робокассы с корректной подписью."""
    out_sum = robokassa.format_amount(amount)
    signature = robokassa._sign(f"{out_sum}:{invoice_id}:{robokassa.password_2}")
    async with _client() as client:
        response = await client.post(
            "/api/v1/payments/robokassa/result",
            data={"OutSum": out_sum, "InvId": invoice_id, "SignatureValue": signature},
        )
    return response.text


async def _buy(plan: str, device_id: str) -> dict:
    """Полный цикл: заказ → оплата → получение токена."""
    order = await _subscribe(plan, device_id)
    row = await _order()
    assert await _pay(row.invoice_id, row.amount) == f"OK{row.invoice_id}"
    response = await _post(
        "/api/v1/keyboard/subscribe/status", json={"claim_token": order["claim_token"]}
    )
    body = response.json()
    # Для удобства тестов возвращаем и claim-токен заказа.
    body["claim_token"] = order["claim_token"]
    return body


# ---------------------------------------------------------
# Тарифы и заказ
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_subscribe_returns_price_and_payment_link(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    month = await _subscribe("month", "dev-1")
    assert month["amount"] == 100.0
    assert month["days"] == 30
    assert month["plan"] == "month"
    assert "OutSum=100.00" in month["payment_url"]
    assert month["claim_token"]

    year = await _subscribe("year", "dev-1")
    assert year["amount"] == 1000.0
    assert year["days"] == 365
    assert "OutSum=1000.00" in year["payment_url"]


@pytest.mark.asyncio
async def test_subscribe_validates_plan_and_device(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    unknown = await _post(
        "/api/v1/keyboard/subscribe", headers={"X-Device-Id": "dev-1"}, json={"plan": "week"}
    )
    assert unknown.status_code == 400

    no_device = await _post("/api/v1/keyboard/subscribe", json={"plan": "month"})
    assert no_device.status_code == 400


# ---------------------------------------------------------
# Оплата и токен устройства
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_payment_activates_pro_and_issues_token(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    claim = await _buy("month", "dev-1")
    assert claim["status"] == "paid"
    assert claim["token"]
    assert claim["recovery_code"]
    assert claim["pro_until"]

    status = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "Authorization": f"Bearer {claim['token']}"},
    )
    assert status.json()["tier"] == "pro"
    assert status.json()["pro_until"]

    # Повторный опрос не выдаёт второй токен.
    again = await _post(
        "/api/v1/keyboard/subscribe/status", json={"claim_token": claim["claim_token"]}
    )
    assert again.json() == {"status": "paid", "token": "", "pro_until": "", "recovery_code": ""}


@pytest.mark.asyncio
async def test_paid_but_unclaimed_order_stays_pending_for_client(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    order = await _subscribe("month", "dev-1")
    row = await _order()
    # До оплаты статус pending, токена нет.
    pending = await _post(
        "/api/v1/keyboard/subscribe/status", json={"claim_token": order["claim_token"]}
    )
    assert pending.json()["status"] == "pending"
    assert pending.json()["token"] == ""

    # Чужой claim-токен не находит заказ.
    wrong = await _post(
        "/api/v1/keyboard/subscribe/status", json={"claim_token": "not-a-real-claim"}
    )
    assert wrong.status_code == 404
    await _pay(row.invoice_id, row.amount)


@pytest.mark.asyncio
async def test_year_plan_extends_subscription(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    claim = await _buy("year", "dev-1")
    status = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "dev-1", "Authorization": f"Bearer {claim['token']}"},
    )
    pro_until = status.json()["pro_until"]
    assert pro_until

    # Второй год добавляется к концу подписки, а не заменяет дату.
    first = claim["pro_until"]
    second = await _buy("year", "dev-1")
    assert second["pro_until"] > first


# ---------------------------------------------------------
# PRO закрыт без подписки
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_pro_endpoints_require_subscription_in_production(monkeypatch):
    _production(monkeypatch)
    await reset_db()

    async def fake_complete(*args, **kwargs):
        return "ответ"

    monkeypatch.setattr(ai_router, "complete", fake_complete)

    payload = {"command": "/followup", "prompt": "напиши напоминание", "is_prompt": True}
    headers = {"X-API-Key": "secret-key", "X-Device-Id": "dev-1"}

    anonymous = await _post("/api/v1/keyboard/template", headers=headers, json=payload)
    assert anonymous.status_code == 403

    # Промокод на устройстве — совместимость: PRO без токена.
    async with async_session() as session:
        session.add(PromoCode(code="AIKEY-FREE", created_by=0))
        await session.commit()
    # Промокод, как и весь API клавиатуры, требует X-API-Key.
    redeemed = await _post(
        "/api/v1/keyboard/promo/redeem",
        headers={"X-API-Key": "secret-key"},
        json={"code": "AIKEY-FREE", "device_id": "dev-1"},
    )
    assert redeemed.status_code == 200
    assert redeemed.json()["token"]

    with_promo = await _post("/api/v1/keyboard/template", headers=headers, json=payload)
    assert with_promo.status_code == 200


# ---------------------------------------------------------
# Восстановление на новое устройство
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_recovery_moves_subscription_to_new_device(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    claim = await _buy("year", "old-dev")
    recovery_code = claim["recovery_code"]

    recovered = await _post(
        "/api/v1/keyboard/recover",
        headers={"X-Device-Id": "new-dev"},
        json={"code": recovery_code},
    )
    assert recovered.status_code == 200
    new_claim = recovered.json()
    assert new_claim["token"]
    assert new_claim["recovery_code"] and new_claim["recovery_code"] != recovery_code

    old_status = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "old-dev", "Authorization": f"Bearer {claim['token']}"},
    )
    assert old_status.json()["tier"] == "start"

    new_status = await _get(
        "/api/v1/keyboard/status",
        headers={"X-Device-Id": "new-dev", "Authorization": f"Bearer {new_claim['token']}"},
    )
    assert new_status.json()["tier"] == "pro"

    # Тот же код повторно не сработает.
    again = await _post(
        "/api/v1/keyboard/recover",
        headers={"X-Device-Id": "third-dev"},
        json={"code": recovery_code},
    )
    assert again.status_code == 409


@pytest.mark.asyncio
async def test_recovery_rejects_unknown_code(monkeypatch):
    _testing(monkeypatch)
    await reset_db()

    response = await _post(
        "/api/v1/keyboard/recover",
        headers={"X-Device-Id": "dev-1"},
        json={"code": "NOSUCHCODE12"},
    )
    assert response.status_code == 404
