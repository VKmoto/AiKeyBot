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
        # Резервный клиент — отдельный провайдер (напрямую DeepSeek): свой URL и ключ.
        # Если ключ не задан, fallback отключён, чтобы не отправить чужой ключ.
        self.fallback_client = (
            AsyncOpenAI(
                api_key=settings.AI_FALLBACK_API_KEY,
                base_url=settings.AI_FALLBACK_BASE_URL,
            )
            if settings.AI_FALLBACK_API_KEY
            else None
        )

    async def complete(self, prompt: str, system_prompt: str = "", model: str = None) -> str:
        """Вызов LLM с резервной моделью при 401/403/429/5xx у основной."""
        messages = []
        if system_prompt:
            messages.append({"role": "system", "content": system_prompt})
        messages.append({"role": "user", "content": prompt})

        primary = model or settings.AI_DEFAULT_MODEL
        try:
            return await self._call(self.client, primary, messages)
        except AIProviderError as exc:
            fallback_model = (settings.AI_FALLBACK_MODEL or "").strip()
            if not fallback_model or fallback_model == primary or self.fallback_client is None:
                raise
            try:
                return await self._call(
                    self.fallback_client,
                    fallback_model,
                    messages,
                    reasoning_effort=(settings.AI_FALLBACK_REASONING_EFFORT or "").strip() or None,
                )
            except AIProviderError as fallback_exc:
                raise AIProviderError(
                    fallback_exc.status_code,
                    f"{exc.message}; fallback {fallback_model}: {fallback_exc.message}",
                ) from fallback_exc

    async def _call(
        self,
        client: AsyncOpenAI,
        model: str,
        messages: list[dict],
        reasoning_effort: str | None = None,
    ) -> str:
        # Если провайдер не знает reasoning_effort — повторяем без него.
        for attempt in range(2):
            kwargs = {"model": model, "messages": messages, "temperature": 0.3}
            if reasoning_effort and attempt == 0:
                kwargs["reasoning_effort"] = reasoning_effort
            try:
                response = await client.chat.completions.create(**kwargs)
                return response.choices[0].message.content or ""
            except openai.BadRequestError as exc:
                if reasoning_effort and attempt == 0:
                    continue
                raise AIProviderError(exc.status_code, _provider_message(exc)) from exc
            except openai.APIStatusError as exc:
                raise AIProviderError(exc.status_code, _provider_message(exc)) from exc
            except Exception as exc:
                raise AIProviderError(502, str(exc)) from exc
        raise AIProviderError(502, "AI-провайдер не ответил")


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
