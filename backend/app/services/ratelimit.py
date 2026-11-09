"""Rate limiting: Redis как общий счётчик, память — аварийный fallback.

Один воркер или несколько — лимит должен быть общим. Если Redis недоступен,
сервис не падает: продолжаем считать в памяти процесса (хуже, но переживаемо).
"""
from __future__ import annotations

import collections
import logging
import threading
import time

from app.core.config import settings

logger = logging.getLogger("aikeybot.ratelimit")

#: Fixed-window: INCR + EXPIRE только при первом хите — атомарно в Redis.
_LUA = """
local current = redis.call('INCR', KEYS[1])
if current == 1 then
  redis.call('EXPIRE', KEYS[1], ARGV[1])
end
return current
"""

_hits: dict[str, collections.deque] = {}
_lock = threading.Lock()
_redis = None
_redis_failed_until = 0.0


async def _client():
    """Ленивое подключение к Redis с коротким таймаутом."""
    global _redis, _redis_failed_until
    if _redis is not None:
        return _redis
    if not settings.redis_url.strip():
        return None
    if time.monotonic() < _redis_failed_until:
        return None
    try:
        from redis.asyncio import Redis

        client = Redis.from_url(
            settings.redis_url,
            socket_connect_timeout=0.5,
            socket_timeout=0.5,
            decode_responses=True,
        )
        await client.ping()
        _redis = client
        return client
    except Exception:  # noqa: BLE001 — Redis не должен ронять API
        _redis_failed_until = time.monotonic() + 30.0
        logger.warning("Redis недоступен, rate limit временно в памяти процесса", exc_info=True)
        return None


def _memory_allow(key: str, limit: int, window: int) -> bool:
    now = time.monotonic()
    with _lock:
        dq = _hits.setdefault(key, collections.deque())
        while dq and dq[0] <= now - window:
            dq.popleft()
        if len(dq) >= limit:
            return False
        dq.append(now)
        return True


async def allow(key: str, limit: int | None = None, window: int | None = None) -> bool:
    """True — запрос разрешён. Ключ и параметры окна задаёт вызывающий."""
    limit = limit if limit is not None else settings.RATE_LIMIT_REQUESTS
    window = window if window is not None else settings.RATE_LIMIT_WINDOW_SECONDS
    client = await _client()
    if client is not None:
        try:
            current = await client.eval(_LUA, 1, f"rl:{key}", window)
            return int(current) <= limit
        except Exception:  # noqa: BLE001 — деградируем в память
            logger.warning("Redis rate limit упал, используем память", exc_info=True)
    return _memory_allow(key, limit, window)


def reset_memory() -> None:
    """Для тестов: очистить локальные счётчики."""
    with _lock:
        _hits.clear()
