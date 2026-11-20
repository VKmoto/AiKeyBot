"""Общие фикстуры тестов.

Robokassa проверяет наличие MerchantLogin/Password#1/Password#2 и не принимает
пустые значения. В тестах подставляем фиктивные реквизиты, чтобы проверять
подпись и платёжный поток без боевых секретов.
"""
import pytest

from app.services.payments import robokassa


@pytest.fixture(autouse=True)
def robokassa_test_credentials(monkeypatch):
    monkeypatch.setattr(robokassa, "merchant_login", "test-merchant")
    monkeypatch.setattr(robokassa, "password_1", "test-password-1")
    monkeypatch.setattr(robokassa, "password_2", "test-password-2")
