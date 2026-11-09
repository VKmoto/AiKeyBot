"""Таймауты и ограничение параллельности AI-клиента."""
import asyncio

import pytest

from app.core.ai import AIRouter
from app.core.config import settings


def test_ai_client_has_timeouts_and_no_builtin_retries():
    router = AIRouter()

    assert router.client.max_retries == 0
    assert router.client.timeout.read == settings.AI_TIMEOUT_SECONDS
    assert router.client.timeout.connect == settings.AI_CONNECT_TIMEOUT_SECONDS
    assert router.whisper_client.timeout.read == settings.AI_STT_TIMEOUT_SECONDS


@pytest.mark.asyncio
async def test_ai_semaphore_limits_parallel_calls(monkeypatch):
    monkeypatch.setattr(settings, "AI_MAX_CONCURRENCY", 2)
    router = AIRouter()
    active = 0
    maximum = 0

    async def fake_call(client, model, messages, reasoning_effort=None):
        nonlocal active, maximum
        active += 1
        maximum = max(maximum, active)
        await asyncio.sleep(0.01)
        active -= 1
        return "ok"

    monkeypatch.setattr(router, "_call", fake_call)
    results = await asyncio.gather(*(router.complete("ping") for _ in range(8)))

    assert results == ["ok"] * 8
    assert maximum <= 2
