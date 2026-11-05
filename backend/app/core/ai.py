import openai
from openai import AsyncOpenAI
from app.core.config import settings


class AIProviderError(RuntimeError):
    """Ошибка AI-провайдера с кодом ответа (403 — нет доступа к модели, 429 — лимит и т.п.)."""

    def __init__(self, status_code: int, message: str):
        self.status_code = status_code
        self.message = message
        super().__init__(f"{status_code}: {message}")


class AIRouter:
    def __init__(self):
        self.client = AsyncOpenAI(
            api_key=settings.AI_API_KEY or "dummy-key",
            base_url=settings.AI_BASE_URL
        )
        # STT-клиент: если отдельный WHISPER_BASE_URL не задан, используется тот же
        # провайдер/адрес, что и для чата (AI_BASE_URL), иначе ключ уходил бы на
        # OpenAI, а URL — на другого провайдера. Ключ также откатывается на AI_API_KEY.
        self.whisper_client = AsyncOpenAI(
            api_key=settings.WHISPER_API_KEY or settings.AI_API_KEY or "dummy-key",
            base_url=settings.WHISPER_BASE_URL or settings.AI_BASE_URL
        )

    async def complete(self, prompt: str, system_prompt: str = "", model: str = None) -> str:
        """Базовый вызов LLM с поддержкой любого OpenAI-совместимого провайдера."""
        messages = []
        if system_prompt:
            messages.append({"role": "system", "content": system_prompt})
        messages.append({"role": "user", "content": prompt})

        try:
            response = await self.client.chat.completions.create(
                model=model or settings.AI_DEFAULT_MODEL,
                messages=messages,
                temperature=0.3
            )
        except openai.APIStatusError as exc:
            raise AIProviderError(exc.status_code, _provider_message(exc)) from exc
        except Exception as exc:
            raise AIProviderError(502, str(exc)) from exc
        return response.choices[0].message.content or ""


def _provider_message(exc: openai.APIStatusError) -> str:
    """Достаёт человекочитаемую причину из тела ответа провайдера."""
    try:
        payload = exc.response.json()
        error = payload.get("error") if isinstance(payload, dict) else None
        if isinstance(error, dict):
            return str(error.get("message") or error.get("code") or "").strip()
        if isinstance(payload, dict):
            return str(payload.get("detail") or "").strip()
    except Exception:
        pass
    return str(exc)


ai_router = AIRouter()
