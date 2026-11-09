"""Security-заголовки, CORS и точечные rate limit-зависимости."""
from __future__ import annotations

from fastapi import Header, HTTPException, Request, status

from app.core.config import settings
from app.services import ratelimit

CSP = (
    "default-src 'self'; "
    "style-src 'self' 'unsafe-inline'; "
    "img-src 'self' data:; "
    "font-src 'self'; "
    "script-src 'none'; "
    "connect-src 'self'; "
    "frame-ancestors 'none'; "
    "base-uri 'self'; "
    "form-action 'self'"
)

#: Страницы, где нужны скрипты (Swagger/ReDoc), CSP не ставим.
_CSP_EXEMPT = ("/docs", "/redoc", "/openapi.json")


def client_ip(request: Request) -> str:
    """IP клиента с учётом прокси Nginx (X-Forwarded-For — первый адрес)."""
    forwarded = (request.headers.get("X-Forwarded-For") or "").split(",")[0].strip()
    if forwarded:
        return forwarded
    return request.client.host if request.client else "unknown"


def apply_security_headers(request: Request, response) -> None:
    """Добавляет заголовки, не перетирая то, что уже выставил обработчик."""
    if not settings.SECURITY_HEADERS_ENABLED:
        return
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("X-Frame-Options", "DENY")
    response.headers.setdefault("Referrer-Policy", "strict-origin-when-cross-origin")
    response.headers.setdefault(
        "Permissions-Policy", "geolocation=(), microphone=(), camera=()"
    )
    if request.url.path not in _CSP_EXEMPT:
        response.headers.setdefault("Content-Security-Policy", CSP)
    forwarded_proto = (request.headers.get("X-Forwarded-Proto") or "").lower()
    if request.url.scheme == "https" or forwarded_proto == "https":
        response.headers.setdefault(
            "Strict-Transport-Security",
            f"max-age={settings.HSTS_MAX_AGE_SECONDS}; includeSubDomains",
        )


def rate_limit(scope: str, limit: int, window_seconds: int = 60):
    """Зависимость FastAPI: отдельный лимит на дорогую или чувствительную ручку."""

    async def dependency(
        request: Request,
        x_api_key: str | None = Header(default=None, alias="X-API-Key"),
    ) -> None:
        if not settings.RATE_LIMIT_ENABLED:
            return
        identity = (x_api_key or client_ip(request)).strip()
        if not await ratelimit.allow(
            f"{scope}:{identity}", limit=limit, window=window_seconds
        ):
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail="Слишком много запросов. Попробуйте позже.",
                headers={"Retry-After": str(window_seconds)},
            )

    return dependency
