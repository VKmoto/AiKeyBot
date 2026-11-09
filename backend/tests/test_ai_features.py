"""AI-фичи как сервис: промпты и разбор ответов без сети."""
import pytest

from app.services import ai_features


def _fake(answer: str, calls: list[dict]):
    async def complete(*, prompt: str, system_prompt: str) -> str:
        calls.append({"prompt": prompt, "system": system_prompt})
        return answer

    return complete


@pytest.mark.asyncio
async def test_fix_spelling_strips_and_uses_system_prompt():
    calls: list[dict] = []
    result = await ai_features.fix_spelling("  Текст  ", _fake(" Исправлено ", calls))

    assert result == "Исправлено"
    assert calls[0]["prompt"] == "  Текст  "
    assert "исправь" in calls[0]["system"].lower()


@pytest.mark.asyncio
async def test_translate_includes_target_language():
    calls: list[dict] = []
    result = await ai_features.translate("Привет", "English", _fake("Hello", calls))

    assert result == "Hello"
    assert "English" in calls[0]["system"]


@pytest.mark.asyncio
async def test_stylize_includes_style():
    calls: list[dict] = []
    result = await ai_features.stylize("Текст", "деловой", _fake("Текст.", calls))

    assert result == "Текст."
    assert "деловой" in calls[0]["system"]


@pytest.mark.asyncio
async def test_smart_reply_parses_three_variants():
    calls: list[dict] = []
    raw = "1. Да, конечно\n- Уточните время\n• Перенесём на завтра\nчетвёртый"
    result = await ai_features.smart_reply("Когда встреча?", _fake(raw, calls))

    assert result == ["Да, конечно", "Уточните время", "Перенесём на завтра"]


@pytest.mark.asyncio
async def test_run_prompt_strips_and_uses_template_system():
    calls: list[dict] = []
    result = await ai_features.run_prompt("  Напиши ответ  ", _fake(" Ответ ", calls))

    assert result == "Ответ"
    assert calls[0]["prompt"] == "Напиши ответ"
    assert "ТОЛЬКО готовый текст" in calls[0]["system"]


@pytest.mark.asyncio
async def test_check_ai_passes_fast_model():
    calls: list[dict] = []

    async def complete(*, prompt: str, system_prompt: str, model: str | None = None) -> str:
        calls.append({"prompt": prompt, "system": system_prompt, "model": model})
        return "ok"

    assert await ai_features.check_ai(complete, model="fast-model") == "ok"
    assert calls[0]["model"] == "fast-model"
    assert calls[0]["prompt"] == "ping"
