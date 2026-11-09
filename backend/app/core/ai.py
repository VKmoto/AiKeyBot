import asyncio
from functools import partial

import httpx
import openai
from openai import AsyncOpenAI

from app.core.breaker import CircuitBreaker, CircuitOpenError
from app.core.config import settings


class AIProviderError(RuntimeError):
    """Ошибка AI-провайдера с кодом ответа (403 — нет доступа к модели, 429 — лимит и т.п.)."""

    def __init__(self, status_code: int, message: str):
        self.status_code = status_code
        self.message = message
        super().__init__(f"{status_code}: {message}")


class AIRouter:
    def __init__(self):
        chat_timeout = httpx.Timeout(
            settings.AI_TIMEOUT_SECONDS,
            connect=settings.AI_CONNECT_TIMEOUT_SECONDS,
        )
        stt_timeout = httpx.Timeout(
            settings.AI_STT_TIMEOUT_SECONDS,
            connect=settings.AI_CONNECT_TIMEOUT_SECONDS,
        )
        # max_retries=0: повторы делает наш код (с fallback и circuit breaker),
        # иначе один зависший провайдер незаметно держит воркер минутами.
        self.client = AsyncOpenAI(
            api_key=settings.AI_API_KEY or "dummy-key",
            base_url=settings.AI_BASE_URL,
            timeout=chat_timeout,
            max_retries=0,
        )
        # STT-клиент: если отдельный WHISPER_BASE_URL не задан, используется тот же
        # провайдер/адрес, что и для чата (AI_BASE_URL), иначе ключ уходил бы на
        # OpenAI, а URL — на другого провайдера. Ключ также откатывается на AI_API_KEY.
        self.whisper_client = AsyncOpenAI(
            api_key=settings.WHISPER_API_KEY or settings.AI_API_KEY or "dummy-key",
            base_url=settings.WHISPER_BASE_URL or settings.AI_BASE_URL,
            timeout=stt_timeout,
            max_retries=0,
        )
        # Резервный клиент — отдельный провайдер (напрямую DeepSeek): свой URL и ключ.
        # Если ключ не задан, fallback отключён, чтобы не отправить чужой ключ.
        self.fallback_client = (
            AsyncOpenAI(
                api_key=settings.AI_FALLBACK_API_KEY,
                base_url=settings.AI_FALLBACK_BASE_URL,
                timeout=chat_timeout,
                max_retries=0,
            )
            if settings.AI_FALLBACK_API_KEY
            else None
        )
        self._semaphore = asyncio.Semaphore(max(1, settings.AI_MAX_CONCURRENCY))
        self.primary_breaker = CircuitBreaker(
            "ai-primary",
            settings.AI_BREAKER_FAILURES,
            settings.AI_BREAKER_RECOVERY_SECONDS,
        )
        self.fallback_breaker = CircuitBreaker(
            "ai-fallback",
            settings.AI_BREAKER_FAILURES,
            settings.AI_BREAKER_RECOVERY_SECONDS,
        )
        self.stt_breaker = CircuitBreaker(
            "stt",
            settings.AI_BREAKER_FAILURES,
            settings.AI_BREAKER_RECOVERY_SECONDS,
        )

    @staticmethod
    def _count_error(exc: Exception) -> bool:
        """4xx (кроме 429) — ошибка запроса, а не провайдера: цепь не открываем."""
        if isinstance(exc, AIProviderError):
            return exc.status_code == 429 or exc.status_code >= 500
        return True

    async def _guarded(self, client, model, messages, reasoning_effort=None, breaker=None) -> str:
        """Ограничивает число одновременных запросов к провайдеру (bulkhead)."""
        async with self._semaphore:
            if breaker is None:
                return await self._call(client, model, messages, reasoning_effort)
            try:
                return await breaker.call(
                    partial(self._call, client, model, messages, reasoning_effort),
                    count_error=self._count_error,
                )
            except CircuitOpenError as exc:
                raise AIProviderError(503, f"провайдер временно отключён ({breaker.name})") from exc

    async def complete(self, prompt: str, system_prompt: str = "", model: str = None) -> str:
        """Вызов LLM с резервной моделью при 401/403/429/5xx у основной."""
        messages = []
        if system_prompt:
            messages.append({"role": "system", "content": system_prompt})
        messages.append({"role": "user", "content": prompt})

        primary = model or settings.AI_DEFAULT_MODEL
        try:
            return await self._guarded(self.client, primary, messages, breaker=self.primary_breaker)
        except AIProviderError as exc:
            fallback_model = (settings.AI_FALLBACK_MODEL or "").strip()
            if not fallback_model or fallback_model == primary or self.fallback_client is None:
                raise
            try:
                return await self._guarded(
                    self.fallback_client,
                    fallback_model,
                    messages,
                    reasoning_effort=(settings.AI_FALLBACK_REASONING_EFFORT or "").strip() or None,
                    breaker=self.fallback_breaker,
                )
            except AIProviderError as fallback_exc:
                raise AIProviderError(
                    fallback_exc.status_code,
                    f"{exc.message}; fallback {fallback_model}: {fallback_exc.message}",
                ) from fallback_exc

    async def transcribe(self, audio, language: str = "ru", prompt: str = "") -> str:
        """STT через circuit breaker и общий bulkhead; возвращает текст."""
        async with self._semaphore:
            try:
                transcription = await self.stt_breaker.call(
                    partial(
                        self.whisper_client.audio.transcriptions.create,
                        model=settings.WHISPER_MODEL,
                        file=audio,
                        language=language,
                        prompt=prompt,
                    ),
                    count_error=self._count_error,
                )
                return transcription.text
            except CircuitOpenError as exc:
                raise AIProviderError(503, "STT временно отключён") from exc
            except openai.APIStatusError as exc:
                raise AIProviderError(exc.status_code, str(exc)) from exc
            except openai.OpenAIError as exc:
                raise AIProviderError(502, str(exc)) from exc

    async def _call(
        self,
        client: AsyncOpenAI,
        model: str,
        messages: list[dict],
        reasoning_effort: str | None = None,
    ) -> str:
        """Вызов LLM с защитой от пустого content у reasoning-моделей.

        Некоторые провайдеры (например, NeuralDeep с Qwen) по умолчанию тратят
        max_tokens на reasoning и возвращают пустой `content`, а саму «мысль» —
        в `reasoning_content`. Для клавиатуры это выглядит как «AI не работает»,
        хотя запрос вернул 200. Поэтому: поднимаем max_tokens и, если content
        пуст, один раз повторяем запрос с суффиксом `-noreason`.
        """
        use_reasoning_effort = bool(reasoning_effort)
        tried_suffix = False
        while True:
            kwargs: dict = {
                "model": model,
                "messages": messages,
                "temperature": 0.3,
                "max_tokens": settings.AI_MAX_TOKENS,
            }
            if use_reasoning_effort:
                kwargs["reasoning_effort"] = reasoning_effort
            try:
                response = await client.chat.completions.create(**kwargs)
            except openai.BadRequestError as exc:
                # Провайдер не знает reasoning_effort — повторяем без него.
                if use_reasoning_effort:
                    use_reasoning_effort = False
                    continue
                raise AIProviderError(exc.status_code, _provider_message(exc)) from exc
            except openai.APIStatusError as exc:
                raise AIProviderError(exc.status_code, _provider_message(exc)) from exc
            except Exception as exc:
                raise AIProviderError(502, str(exc)) from exc

            content = (response.choices[0].message.content or "").strip()
            if content:
                return content

            suffix = settings.AI_REASONING_SUFFIX.strip()
            if not tried_suffix and suffix and not model.endswith(suffix):
                model = f"{model}{suffix}"
                tried_suffix = True
                continue
            raise AIProviderError(
                502,
                "провайдер вернул пустой ответ: модель потратила токены на reasoning",
            )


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
