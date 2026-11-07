"""Тесты эндпоинта языковых словарей."""
import pytest
from httpx import ASGITransport, AsyncClient

from app.main import app


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


@pytest.mark.asyncio
async def test_german_dictionary_is_served():
    async with _client() as client:
        response = await client.get("/api/v1/keyboard/dictionary/de")

    assert response.status_code == 200
    assert response.headers["content-type"].startswith("text/plain")
    assert "max-age" in response.headers.get("cache-control", "")
    lines = response.text.splitlines()
    assert len(lines) >= 10_000
    word, frequency = lines[0].split()
    assert word == "ich"
    assert frequency.isdigit()


@pytest.mark.asyncio
@pytest.mark.parametrize("language", ["fr", "es"])
async def test_other_packs_are_served(language):
    async with _client() as client:
        response = await client.get(f"/api/v1/keyboard/dictionary/{language}")

    assert response.status_code == 200
    assert len(response.text.splitlines()) >= 10_000


@pytest.mark.asyncio
@pytest.mark.parametrize("language", ["zz", "pt", "ru-1", "toolong"])
async def test_unknown_language_returns_404(language):
    async with _client() as client:
        response = await client.get(f"/api/v1/keyboard/dictionary/{language}")

    assert response.status_code == 404


@pytest.mark.asyncio
async def test_dictionary_does_not_require_device_key():
    # Публичные данные: заголовка X-Device-Id нет, а запрос проходит.
    async with _client() as client:
        response = await client.get("/api/v1/keyboard/dictionary/de")

    assert response.status_code == 200
