"""Security headers, CORS и отдельные rate limit-зависимости."""
import pytest
from fastapi import HTTPException
from httpx import ASGITransport, AsyncClient
from starlette.requests import Request

from app.api import security
from app.core.config import settings
from app.main import app


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _request() -> Request:
    return Request(
        {
            "type": "http",
            "method": "GET",
            "path": "/",
            "headers": [],
            "client": ("127.0.0.1", 12345),
            "server": ("test", 80),
            "scheme": "http",
            "query_string": b"",
        }
    )


@pytest.mark.asyncio
async def test_security_headers_on_health():
    async with _client() as client:
        response = await client.get("/health")

    assert response.headers["X-Content-Type-Options"] == "nosniff"
    assert response.headers["X-Frame-Options"] == "DENY"
    assert "Content-Security-Policy" in response.headers
    assert "default-src 'self'" in response.headers["Content-Security-Policy"]


@pytest.mark.asyncio
async def test_hsts_only_behind_https_proxy():
    async with _client() as client:
        plain = await client.get("/health")
        secure = await client.get("/health", headers={"X-Forwarded-Proto": "https"})

    assert "Strict-Transport-Security" not in plain.headers
    assert "Strict-Transport-Security" in secure.headers


@pytest.mark.asyncio
async def test_swagger_is_exempt_from_csp():
    async with _client() as client:
        response = await client.get("/docs")

    assert response.status_code == 200
    assert "Content-Security-Policy" not in response.headers


@pytest.mark.asyncio
async def test_cors_allows_configured_origin_and_rejects_foreign():
    headers = {
        "Origin": "https://aikeybot.ru",
        "Access-Control-Request-Method": "GET",
    }
    async with _client() as client:
        allowed = await client.options("/health", headers=headers)
        denied = await client.options(
            "/health",
            headers={"Origin": "https://evil.example", "Access-Control-Request-Method": "GET"},
        )

    assert allowed.status_code == 200
    assert allowed.headers["access-control-allow-origin"] == "https://aikeybot.ru"
    assert "access-control-allow-origin" not in denied.headers


@pytest.mark.asyncio
async def test_rate_limit_dependency_returns_429_with_retry_after(monkeypatch):
    async def deny(*args, **kwargs):
        return False

    monkeypatch.setattr(security.ratelimit, "allow", deny)
    dependency = security.rate_limit("unit", 1)

    with pytest.raises(HTTPException) as exc:
        await dependency(_request(), None)

    assert exc.value.status_code == 429
    assert exc.value.headers["Retry-After"] == "60"


@pytest.mark.asyncio
async def test_rate_limit_dependency_skips_when_disabled(monkeypatch):
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", False)
    dependency = security.rate_limit("unit-disabled", 1)
    await dependency(_request(), None)
