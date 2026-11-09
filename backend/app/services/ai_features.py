"""AI-фичи клавиатуры: промпты и разбор ответов.

Здесь нет FastAPI и прямого доступа к провайдеру: вызов модели передаётся
функцией `complete`, поэтому сервис тестируется без сети, а API-слой отвечает
за преобразование ошибок в HTTP-коды.
"""
from __future__ import annotations

from collections.abc import Awaitable, Callable

Complete = Callable[..., Awaitable[str]]

SPELL_SYSTEM = (
    "Ты — модуль проверки текста клавиатуры. Исправь только орфографические, "
    "грамматические и пунктуационные ошибки в тексте. Сохраняй исходный тон, регистр и смысл. "
    "Верни ТОЛЬКО исправленный текст без вступительных фраз и пояснений."
)

TRANSLATE_SYSTEM = (
    "Ты — профессиональный переводчик. Переведи входящий текст на язык "
    "'{language}'. Сохраняй смысл и эмоциональную окраску. "
    "Верни ТОЛЬКО перевод без лишних слов."
)

STYLE_SYSTEM = (
    "Перепиши входящий текст строго в следующем стиле: '{style}'. "
    "Сохраняй ключевые факты и смысл исходного сообщения. Верни ТОЛЬКО итоговый текст."
)

SMART_REPLY_SYSTEM = (
    "На основе входящего сообщения собеседника предложи ровно 3 кратких, естественных и вежливых варианта ответа:\n"
    "1. Позитивный (согласие/подтверждение)\n"
    "2. Нейтральный/уточняющий\n"
    "3. Вежливый перенос/отказ\n"
    "Верни каждый вариант с новой строки, без цифр и маркировки."
)

TEMPLATE_SYSTEM = (
    "Ты — помощник владельца в переписке. Выполни инструкцию пользователя "
    "и верни ТОЛЬКО готовый текст ответа: без пояснений, без кавычек и без вступлений."
)


async def fix_spelling(text: str, complete: Complete) -> str:
    return (await complete(prompt=text, system_prompt=SPELL_SYSTEM)).strip()


async def translate(text: str, target_language: str, complete: Complete) -> str:
    system = TRANSLATE_SYSTEM.format(language=target_language)
    return (await complete(prompt=text, system_prompt=system)).strip()


async def stylize(text: str, style: str, complete: Complete) -> str:
    system = STYLE_SYSTEM.format(style=style)
    return (await complete(prompt=text, system_prompt=system)).strip()


async def smart_reply(context_text: str, complete: Complete) -> list[str]:
    raw = await complete(prompt=context_text, system_prompt=SMART_REPLY_SYSTEM)
    lines = [
        line.strip().lstrip("-•123. ")
        for line in raw.strip().split("\n")
        if line.strip()
    ]
    return lines[:3]


async def run_prompt(prompt: str, complete: Complete) -> str:
    return (await complete(prompt=prompt.strip(), system_prompt=TEMPLATE_SYSTEM)).strip()


async def check_ai(complete: Complete, model: str | None = None) -> str:
    """Минимальный ping к модели для кнопки «Проверить AI»."""
    return await complete(
        prompt="ping",
        system_prompt="Ответь одним словом: ok",
        model=model,
    )
