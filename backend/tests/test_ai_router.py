"""Тесты резервной модели AI-роутера."""
import pytest

from app.core.ai import AIRouter, AIProviderError
from app.core.config import settings


@pytest.mark.asyncio
async def test_fallback_used_when_primary_denied(monkeypatch):
    router = AIRouter()
    router.fallback_client = object()
    calls = []

    async def fake_call(client, model, messages, reasoning_effort=None):
        calls.append((model, reasoning_effort))
        if model == "primary-model":
            raise AIProviderError(403, "denied")
        return "ok"

    monkeypatch.setattr(router, "_call", fake_call)
    monkeypatch.setattr(settings, "AI_DEFAULT_MODEL", "primary-model")
    monkeypatch.setattr(settings, "AI_FALLBACK_MODEL", "deepseek/deepseek-chat")
    monkeypatch.setattr(settings, "AI_FALLBACK_REASONING_EFFORT", "low")

    result = await router.complete("ping")

    assert result == "ok"
    assert calls[0][0] == "primary-model"
    assert calls[1] == ("deepseek/deepseek-chat", "low")


@pytest.mark.asyncio
async def test_no_fallback_when_not_configured(monkeypatch):
    router = AIRouter()
    router.fallback_client = None

    async def fake_call(client, model, messages, reasoning_effort=None):
        raise AIProviderError(403, "denied")

    monkeypatch.setattr(router, "_call", fake_call)
    monkeypatch.setattr(settings, "AI_DEFAULT_MODEL", "primary-model")
    monkeypatch.setattr(settings, "AI_FALLBACK_MODEL", "")

    with pytest.raises(AIProviderError):
        await router.complete("ping")
