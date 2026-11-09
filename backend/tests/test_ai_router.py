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


class _Message:
    def __init__(self, content: str, reasoning_content: str = ""):
        self.content = content
        self.reasoning_content = reasoning_content


class _Choice:
    def __init__(self, message: _Message):
        self.message = message


class _Response:
    def __init__(self, content: str, reasoning_content: str = ""):
        self.choices = [_Choice(_Message(content, reasoning_content))]


class _Completions:
    def __init__(self, responses, calls):
        self._responses = responses
        self._calls = calls

    async def create(self, **kwargs):
        self._calls.append(kwargs)
        return self._responses.pop(0)


class _Chat:
    def __init__(self, completions: _Completions):
        self.completions = completions


class _StubClient:
    def __init__(self, responses):
        self.calls: list[dict] = []
        self.chat = _Chat(_Completions(list(responses), self.calls))


@pytest.mark.asyncio
async def test_empty_reasoning_content_retries_with_noreason(monkeypatch):
    router = AIRouter()
    monkeypatch.setattr(settings, "AI_REASONING_SUFFIX", "-noreason")
    client = _StubClient(
        [
            _Response("", "думаю..."),
            _Response("готовый ответ"),
        ]
    )

    result = await router._call(client, "qwen3.6-35b-a3b", [{"role": "user", "content": "x"}])

    assert result == "готовый ответ"
    assert client.calls[0]["model"] == "qwen3.6-35b-a3b"
    assert client.calls[1]["model"] == "qwen3.6-35b-a3b-noreason"
    assert client.calls[0]["max_tokens"] == settings.AI_MAX_TOKENS


@pytest.mark.asyncio
async def test_empty_content_twice_raises_provider_error(monkeypatch):
    router = AIRouter()
    monkeypatch.setattr(settings, "AI_REASONING_SUFFIX", "-noreason")
    client = _StubClient([_Response("", "a"), _Response("", "b")])

    with pytest.raises(AIProviderError) as exc:
        await router._call(client, "qwen3.6-35b-a3b", [{"role": "user", "content": "x"}])

    assert "reasoning" in str(exc.value)
