"""Circuit breaker: открывается после серии ошибок и закрывается после успеха."""
import pytest

from app.core.breaker import CircuitBreaker, CircuitOpenError


@pytest.mark.asyncio
async def test_breaker_opens_and_fails_fast():
    breaker = CircuitBreaker("test", failure_threshold=2, recovery_seconds=60)

    async def fail():
        raise RuntimeError("provider down")

    for _ in range(2):
        with pytest.raises(RuntimeError):
            await breaker.call(fail)

    with pytest.raises(CircuitOpenError):
        await breaker.call(fail)


@pytest.mark.asyncio
async def test_breaker_closes_after_successful_probe():
    breaker = CircuitBreaker("test", failure_threshold=1, recovery_seconds=0.01)

    async def fail():
        raise RuntimeError("down")

    async def ok():
        return "ok"

    with pytest.raises(RuntimeError):
        await breaker.call(fail)
    breaker._open_until = 0  # эмулируем истёкший таймаут

    assert await breaker.call(ok) == "ok"
    assert breaker.is_open is False
