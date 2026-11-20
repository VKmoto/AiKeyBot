"""Тесты платёжного ResultURL Робокассы (деньги — критичный участок)."""
from decimal import Decimal

import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import func, select

from app.core.db import async_session
from app.main import app
from app.models.database import Device, DeviceOrder, OutboxMessage, Payment, PaymentEvent, User, utcnow
from app.services.payments import robokassa
from tests.helpers import reset_db


def _valid_signature(inv_id: str, out_sum: str) -> str:
    return robokassa._sign(f"{out_sum}:{inv_id}:{robokassa.password_2}")


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


async def _add_payment(inv_id: str, amount: Decimal) -> None:
    async with async_session() as session:
        user = User(telegram_id=555, tier="pro")
        session.add(user)
        await session.flush()
        session.add(
            Payment(
                user_id=user.id,
                invoice_id=inv_id,
                client_tg_id=555,
                amount=amount,
                currency="RUB",
                provider="robokassa",
                status="pending",
            )
        )
        await session.commit()


async def _payment_status(inv_id: str) -> str:
    async with async_session() as session:
        result = await session.execute(select(Payment).where(Payment.invoice_id == inv_id))
        return result.scalar_one().status


@pytest.mark.asyncio
async def test_result_valid_signature_marks_paid():
    await reset_db()
    await _add_payment("1001", Decimal("300.00"))
    out_sum = "300.000000"
    async with _client() as client:
        response = await client.post(
            "/api/v1/payments/robokassa/result",
            data={"OutSum": out_sum, "InvId": "1001", "SignatureValue": _valid_signature("1001", out_sum)},
        )
    assert response.status_code == 200
    assert response.text == "OK1001"
    assert await _payment_status("1001") == "paid"


@pytest.mark.asyncio
async def test_result_bad_signature_rejected():
    await reset_db()
    await _add_payment("1002", Decimal("300.00"))
    async with _client() as client:
        response = await client.post(
            "/api/v1/payments/robokassa/result",
            data={"OutSum": "300.00", "InvId": "1002", "SignatureValue": "bad"},
        )
    assert response.status_code == 400
    assert "Bad Signature" in response.text
    assert await _payment_status("1002") == "pending"


@pytest.mark.asyncio
async def test_result_unknown_invoice_returns_404():
    await reset_db()
    out_sum = "300.00"
    async with _client() as client:
        response = await client.post(
            "/api/v1/payments/robokassa/result",
            data={"OutSum": out_sum, "InvId": "9999", "SignatureValue": _valid_signature("9999", out_sum)},
        )
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_result_amount_mismatch_rejected():
    await reset_db()
    await _add_payment("1003", Decimal("300.00"))
    out_sum = "299.99"
    async with _client() as client:
        response = await client.post(
            "/api/v1/payments/robokassa/result",
            data={"OutSum": out_sum, "InvId": "1003", "SignatureValue": _valid_signature("1003", out_sum)},
        )
    assert response.status_code == 400
    assert "Amount mismatch" in response.text
    assert await _payment_status("1003") == "pending"


@pytest.mark.asyncio
async def test_result_is_idempotent():
    await reset_db()
    await _add_payment("1004", Decimal("300.00"))
    out_sum = "300.00"
    signature = _valid_signature("1004", out_sum)
    payload = {"OutSum": out_sum, "InvId": "1004", "SignatureValue": signature}
    async with _client() as client:
        first = await client.post("/api/v1/payments/robokassa/result", data=payload)
        second = await client.post("/api/v1/payments/robokassa/result", data=payload)
    assert first.status_code == second.status_code == 200
    assert first.text == second.text == "OK1004"


@pytest.mark.asyncio
async def test_success_and_fail_pages():
    async with _client() as client:
        success = await client.get("/api/v1/payments/robokassa/success", params={"InvId": "42"})
        fail = await client.get("/api/v1/payments/robokassa/fail", params={"InvId": "42"})
    assert success.status_code == 200 and "42" in success.text
    assert fail.status_code == 200 and "42" in fail.text
    assert "aikeybot://open" in success.text
    assert "aikeybot://open" in fail.text


async def _add_device_order(inv_id: str, days: int = 30) -> None:
    async with async_session() as session:
        session.add(
            DeviceOrder(
                invoice_id=inv_id,
                device_id="dev-pay",
                plan="month",
                days=days,
                amount=Decimal("100.00"),
                currency="RUB",
                status="pending",
                claim_hash="claim-hash",
                created_at=utcnow(),
            )
        )
        await session.commit()


async def _device_pro_until(device_id: str):
    async with async_session() as session:
        device = (
            await session.execute(select(Device).where(Device.device_id == device_id))
        ).scalar_one()
        return device.pro_until


@pytest.mark.asyncio
async def test_device_order_result_extends_pro_only_once():
    await reset_db()
    await _add_device_order("2001")
    out_sum = "100.00"
    payload = {
        "OutSum": out_sum,
        "InvId": "2001",
        "SignatureValue": _valid_signature("2001", out_sum),
    }
    async with _client() as client:
        first = await client.post("/api/v1/payments/robokassa/result", data=payload)
        extended_at = await _device_pro_until("dev-pay")
        second = await client.post("/api/v1/payments/robokassa/result", data=payload)
        after_second = await _device_pro_until("dev-pay")

    assert first.status_code == second.status_code == 200
    assert first.text == second.text == "OK2001"
    assert extended_at is not None
    # Повторное уведомление не должно продлить подписку второй раз.
    assert after_second == extended_at

    async with async_session() as session:
        events = await session.scalar(
            select(func.count()).select_from(PaymentEvent).where(PaymentEvent.invoice_id == "2001")
        )
        outbox_rows = await session.scalar(
            select(func.count()).select_from(OutboxMessage).where(
                OutboxMessage.dedupe_key == "payment:2001"
            )
        )
    assert events == 1
    # Уведомление об оплате поставлено в outbox один раз.
    assert outbox_rows == 1
