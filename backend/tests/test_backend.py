import pytest
from httpx import AsyncClient, ASGITransport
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
    """Тест генерации ссылки на оплату с контрольной MD5-подписью"""
    link = robokassa.generate_payment_link(
        invoice_id="inv_test_123",
        amount=390.0,
        description="AiKeyBot Pro Subscription"
    )
    assert "https://auth.robokassa.ru/Merchant/Index.aspx" in link
    assert "InvId=inv_test_123" in link
    assert "OutSum=390.00" in link
    assert "SignatureValue=" in link


def test_robokassa_signature_validation():
    """Тест проверки сигнатуры входящего ResultURL вебхука"""
    # Валидация метода
    is_valid = robokassa.check_result_signature(
        invoice_id="123",
        amount="390.00",
        received_signature="invalid_signature_hash"
    )
    assert is_valid is False
