"""Circuit breaker: не долбить упавший провайдер.

Closed -> Open после N ошибок; через recovery_seconds один пробный запрос
(Half-open): успех закрывает цепь, ошибка снова открывает.
"""
from __future__ import annotations

import asyncio
import time
from collections.abc import Awaitable, Callable
from typing import Any


class CircuitOpenError(RuntimeError):
    """Цепь разомкнута — запрос не выполнялся."""


class CircuitBreaker:
    def __init__(
        self,
        name: str,
        failure_threshold: int = 5,
        recovery_seconds: float = 30.0,
    ):
        self.name = name
        self.failure_threshold = max(1, failure_threshold)
        self.recovery_seconds = max(1.0, recovery_seconds)
        self._failures = 0
        self._open_until = 0.0
        self._half_open_in_flight = False
        self._lock = asyncio.Lock()

    @property
    def is_open(self) -> bool:
        return self._open_until > time.monotonic()

    async def call(
        self,
        func: Callable[[], Awaitable[Any]],
        *,
        count_error: Callable[[Exception], bool] | None = None,
    ) -> Any:
        async with self._lock:
            now = time.monotonic()
            if self._open_until > now:
                raise CircuitOpenError(f"{self.name}: circuit open")
            if self._open_until and self._open_until <= now:
                if self._half_open_in_flight:
                    raise CircuitOpenError(f"{self.name}: half-open probe in flight")
                self._half_open_in_flight = True

        try:
            result = await func()
        except Exception as exc:  # noqa: BLE001
            if count_error is None or count_error(exc):
                async with self._lock:
                    self._failures += 1
                    if self._failures >= self.failure_threshold:
                        self._open_until = time.monotonic() + self.recovery_seconds
                        self._failures = 0
                    self._half_open_in_flight = False
            raise
        else:
            async with self._lock:
                self._failures = 0
                self._open_until = 0.0
                self._half_open_in_flight = False
            return result
