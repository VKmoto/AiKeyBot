import hashlib
import json
from urllib.parse import parse_qs, quote_plus, urlparse

import pytest
from httpx import ASGITransport, AsyncClient

from app.main import app
from app.services.payments import robokassa


@pytest.mark.asyncio
async def test_health_endpoint():
    """Тест эндпоинта проверки работоспособности сервиса"""
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        response = await client.get("/health")
        assert response.status_code == 200
        assert response.json()["status"] == "ok"


def test_robokassa_payment_link_generation():
    """Генерация ссылки на оплату с контрольной подписью и URL-кодированием."""
    link = robokassa.generate_payment_link(
        invoice_id="123456789",
        amount=390.0,
        description="AiKeyBot Pro Subscription"
    )
    assert "https://auth.robokassa.ru/Merchant/Index.aspx" in link
    assert "InvId=123456789" in link
    assert "OutSum=390.00" in link
    assert "SignatureValue=" in link
    # Пробелы в Description должны быть URL-закодированы (item 9)
    assert "AiKeyBot+Pro+Subscription" in link
    assert "Encoding=utf-8" in link


def test_robokassa_payment_link_includes_receipt(monkeypatch):
    """Чек 54-ФЗ, если включён Receipt: услуга, полный расчёт, без НДС."""
    monkeypatch.setattr(robokassa, "receipt_enabled", True)
    link = robokassa.generate_payment_link(
        invoice_id="123456790",
        amount=390.0,
        description="AiKeyBot PRO — 1 месяц",
        receipt_item_name="Доступ к AiKeyBot PRO, 1 месяц",
    )
    query = parse_qs(urlparse(link).query)
    receipt_raw = query["Receipt"][0]
    receipt = json.loads(receipt_raw)
    item = receipt["items"][0]

    assert item["name"] == "Доступ к AiKeyBot PRO, 1 месяц"
    assert item["quantity"] == 1
    assert item["sum"] == 390.0
    assert item["tax"] == "none"
    assert item["payment_object"] == "service"
    assert item["payment_method"] == "full_payment"

    signed = quote_plus(receipt_raw, safe="")
    raw = f"{robokassa.merchant_login}:390.00:123456790:{signed}:{robokassa.password_1}"
    assert query["SignatureValue"][0] == hashlib.md5(raw.encode("utf-8")).hexdigest()
    assert query["IsTest"][0] in ("0", "1")


def test_robokassa_signature_validation_rejects_invalid():
    """Неверная подпись ResultURL должна отклоняться."""
    is_valid = robokassa.check_result_signature(
        invoice_id="123",
        out_sum="390.00",
        received_signature="invalid_signature_hash"
    )
    assert is_valid is False


def test_robokassa_result_signature_roundtrip():
    """Подпись ResultURL считается по 'OutSum:InvId:Пароль#2'."""
    invoice_id = "123456789"
    out_sum = "3000.000000"  # в проде сумма приходит с шестью знаками
    raw = f"{out_sum}:{invoice_id}:{robokassa.password_2}"
    expected = hashlib.md5(raw.encode("utf-8")).hexdigest()
    assert robokassa.check_result_signature(invoice_id, out_sum, expected) is True


def test_robokassa_amounts_match_cents_rounding():
    """Сверка суммы устойчива к 6 знакам после запятой в уведомлении."""
    assert robokassa.amounts_match("3000.000000", 3000.0) is True
    assert robokassa.amounts_match("3000.00", 3000.0) is True
    assert robokassa.amounts_match("2999.99", 3000.0) is False
    assert robokassa.amounts_match("not_a_number", 3000.0) is False


def test_robokassa_invoice_id_is_valid_int64():
    """InvId должен быть уникальным int в допустимом диапазоне Робокассы."""
    a = robokassa.generate_invoice_id()
    b = robokassa.generate_invoice_id()
    assert a != b
    for value in (a, b):
        num = int(value)
        assert 1 <= num <= 9223372036854775807