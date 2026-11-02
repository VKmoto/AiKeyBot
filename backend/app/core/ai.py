from openai import AsyncOpenAI
from app.core.config import settings


class AIRouter:
    def __init__(self):
        self.client = AsyncOpenAI(
            api_key=settings.AI_API_KEY or "dummy-key",
            base_url=settings.AI_BASE_URL
        )
        self.whisper_client = AsyncOpenAI(
            api_key=settings.WHISPER_API_KEY or settings.AI_API_KEY or "dummy-key",
            base_url=settings.WHISPER_BASE_URL
        )

    async def complete(self, prompt: str, system_prompt: str = "", model: str = None) -> str:
        """Базовый вызов LLM с поддержкой любого OpenAI-совместимого провайдера."""
        messages = []
        if system_prompt:
            messages.append({"role": "system", "content": system_prompt})
        messages.append({"role": "user", "content": prompt})

        response = await self.client.chat.completions.create(
            model=model or settings.AI_DEFAULT_MODEL,
            messages=messages,
            temperature=0.3
        )
        return response.choices[0].message.content or ""


ai_router = AIRouter()
