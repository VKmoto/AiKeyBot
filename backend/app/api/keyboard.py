import collections
import os
import tempfile
import threading
import time
from datetime import timedelta

import aiofiles
import httpx
import openai
from fastapi import APIRouter, Depends, File, Header, HTTPException, UploadFile, status
from pydantic import BaseModel, Field
from sqlalchemy import delete, select

from app.core.ai import AIProviderError, ai_router
from app.core.config import settings
from app.core.db import async_session
from app.models.database import Device, DeviceLink, KeyboardTemplate, PairingCode, PromoCode, User, utcnow
from app.services import crypto


# ----------------------------------------------------------------------
# Rate limiting (in-memory, фиксированное окно на API-ключ)
# ----------------------------------------------------------------------
_rate_hits: dict[str, collections.deque] = {}
_rate_lock = threading.Lock()


def _rate_limit_allow(key: str) -> bool:
    now = time.monotonic()
    window = settings.RATE_LIMIT_WINDOW_SECONDS
    limit = settings.RATE_LIMIT_REQUESTS
    with _rate_lock:
        dq = _rate_hits.setdefault(key, collections.deque())
        while dq and dq[0] <= now - window:
            dq.popleft()
        if len(dq) >= limit:
            return False
        dq.append(now)
    return True


# ----------------------------------------------------------------------
# Авторизация и тарифы
# ----------------------------------------------------------------------
async def verify_keyboard_access(x_api_key: str | None = Header(None, alias="X-API-Key")):
    """
    Авторизация запросов клавиатуры + защита от расходования AI-токенов.

    В production (по умолчанию) требуется заголовок X-API-Key (SECRET_KEY или
    MASTER_DEV_KEY) и действует rate limiting. В development/testing обе проверки
    отключены для удобства локальной разработки и тестов.
    """
    if settings.APP_ENV in ("development", "testing"):
        return True

    valid_keys = {settings.SECRET_KEY, settings.MASTER_DEV_KEY}
    if not x_api_key or x_api_key not in valid_keys:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Неверный или отсутствующий ключ авторизации API клавиатуры (X-API-Key).",
        )

    if settings.RATE_LIMIT_ENABLED and not _rate_limit_allow(f"kb:{x_api_key}"):
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Слишком много запросов. Попробуйте позже.",
        )
    return True


# Небольшие TTL-кэши: тариф владельца и Pro устройства меняются редко,
# а запросы к ним идут на каждый /status, /stylize и /stt.
_TIER_TTL_SECONDS = 30.0
_DEVICE_PRO_TTL_SECONDS = 30.0
_DEVICE_PRO_CACHE_MAX = 1000

_tier_cache: tuple[float, str] | None = None
_device_pro_cache: dict[str, tuple[float, bool]] = {}


async def resolve_owner_tier() -> str:
    """Тариф владельца (по MASTER_TELEGRAM_ID). Если владелец не зарегистрирован — 'start'."""
    global _tier_cache
    if settings.MASTER_TELEGRAM_ID <= 0:
        return "start"

    now = time.monotonic()
    if _tier_cache is not None and now - _tier_cache[0] < _TIER_TTL_SECONDS:
        return _tier_cache[1]

    async with async_session() as session:
        result = await session.execute(
            select(User).where(User.telegram_id == settings.MASTER_TELEGRAM_ID)
        )
        user = result.scalar_one_or_none()
        tier = user.tier if user else "start"
    _tier_cache = (now, tier)
    return tier


async def resolve_device_pro(device_id: str | None) -> bool:
    """Активен ли Pro на устройстве (промокод на 30 дней)."""
    if not device_id:
        return False

    now = time.monotonic()
    cached = _device_pro_cache.get(device_id)
    if cached is not None and now - cached[0] < _DEVICE_PRO_TTL_SECONDS:
        return cached[1]

    async with async_session() as session:
        result = await session.execute(select(Device).where(Device.device_id == device_id))
        device = result.scalar_one_or_none()
        is_pro = bool(device and device.pro_until and device.pro_until > utcnow())

    if len(_device_pro_cache) >= _DEVICE_PRO_CACHE_MAX:
        _device_pro_cache.clear()
    _device_pro_cache[device_id] = (now, is_pro)
    return is_pro


def clear_auth_caches() -> None:
    """Сбросить TTL-кэши тарифа/Pro (используется тестами и при смене тарифа)."""
    global _tier_cache
    _tier_cache = None
    _device_pro_cache.clear()


async def require_pro(
    x_api_key: str = Header(default="", alias="X-API-Key"),
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Доступ только на тарифе Pro/business.

    - В development/testing доступ открыт (для локальной отладки).
    - Устройство с активным промо-PRO получает Pro.
    - MASTER_DEV_KEY даёт Pro без привязки к тарифу в БД (владелец/разработчик).
    - Иначе тариф берётся из записи владельца; при 'start' — 403.
    """
    if settings.APP_ENV in ("development", "testing"):
        return "pro"
    if await resolve_device_pro(x_device_id):
        return "pro"
    if x_api_key == settings.MASTER_DEV_KEY:
        return "pro"

    tier = await resolve_owner_tier()
    if tier not in ("pro", "business"):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Функция доступна только на тарифе Pro.",
        )
    return tier


router = APIRouter(
    prefix="/keyboard",
    tags=["Keyboard API"],
    dependencies=[Depends(verify_keyboard_access)],
)


# ----------------------------------------------------------------------
# DTO-модели (с лимитами длины — защита от abuse)
# ----------------------------------------------------------------------
class SpellCheckRequest(BaseModel):
    text: str = Field(..., max_length=4000)

class SpellCheckResponse(BaseModel):
    original: str
    corrected: str

class TranslateRequest(BaseModel):
    text: str = Field(..., max_length=4000)
    target_language: str = Field(..., max_length=32)

class TranslateResponse(BaseModel):
    original: str
    translated: str
    detected_source: str = "auto"

# Пользовательский стиль приходит из клавиатуры одной строкой «Название: промпт»
# (в приложении название ≤ 40 символов, промпт ≤ 500). Старый лимит 64 символа
# отбрасывал любой стиль длиннее одного предложения: запрос падал с 422, а в
# клавиатуре это выглядело как «нажал — и ничего не произошло».
MAX_STYLE_LENGTH = 600

class StylizeRequest(BaseModel):
    text: str = Field(..., max_length=4000)
    style: str = Field(..., max_length=MAX_STYLE_LENGTH)

class StylizeResponse(BaseModel):
    original: str
    stylized: str
    style_used: str

class SmartReplyRequest(BaseModel):
    context_text: str = Field(..., max_length=4000)

class SmartReplyResponse(BaseModel):
    suggestions: list[str]

class TemplateRequest(BaseModel):
    """Шаблон из клавиатуры: команда + (для промпт-шаблонов) инструкция для AI."""

    command: str = Field(..., max_length=32)
    prompt: str = Field(default="", max_length=4000)
    is_prompt: bool = False

class TemplateResponse(BaseModel):
    command: str
    text: str
    #: builtin — посчитано на сервере без LLM (/crypto), ai — ответ нейросети.
    source: str = "builtin"

class KeyboardTemplateItem(BaseModel):
    """Один шаблон из клавиатуры: команда + текст (или промпт для AI)."""

    command: str = Field(..., max_length=32)
    text: str = Field(default="", max_length=4000)
    is_prompt: bool = False

class SyncTemplatesRequest(BaseModel):
    templates: list[KeyboardTemplateItem] = Field(default_factory=list, max_length=50)

class SyncTemplatesResponse(BaseModel):
    saved: int
    #: true, если шаблоны привязаны к владельцу (по коду из бота или MASTER_TELEGRAM_ID).
    owner_linked: bool = False

class LinkRequest(BaseModel):
    """Код привязки, который бот выдал в личном чате."""

    code: str = Field(..., max_length=32)

class LinkResponse(BaseModel):
    linked: bool
    username: str | None = None

class SpeechToTextResponse(BaseModel):
    text: str


#: Встроенные команды, которые считает сервер (без токенов LLM).
BUILTIN_TEMPLATE_COMMANDS = frozenset({"/crypto"})


# ----------------------------------------------------------------------
# Endpoints
# ----------------------------------------------------------------------
async def _ai_complete(prompt: str, system_prompt: str, model: str | None = None) -> str:
    """Вызов LLM с понятной 502-ошибкой вместо 500 и стектрейса."""
    try:
        return await ai_router.complete(prompt=prompt, system_prompt=system_prompt, model=model)
    except HTTPException:
        raise
    except AIProviderError as exc:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail=f"AI-провайдер отклонил запрос ({exc.status_code}): {exc.message}",
        ) from exc
    except Exception as exc:
        # Любая неожиданная ошибка AI-слоя тоже должна быть 502, а не 500.
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail=f"AI недоступен: {exc}",
        ) from exc


@router.post("/fix-spelling", response_model=SpellCheckResponse)
async def fix_spelling(payload: SpellCheckRequest):
    """Проверка орфографии и пунктуации (доступно на тарифе Start)."""
    system = (
        "Ты — модуль проверки текста клавиатуры. Исправь только орфографические, "
        "грамматические и пунктуационные ошибки в тексте. Сохраняй исходный тон, регистр и смысл. "
        "Верни ТОЛЬКО исправленный текст без вступительных фраз и пояснений."
    )
    result = await _ai_complete(prompt=payload.text, system_prompt=system)
    return SpellCheckResponse(original=payload.text, corrected=result.strip())


@router.post("/translate", response_model=TranslateResponse)
async def translate_text(payload: TranslateRequest):
    """Базовый перевод (доступен на тарифе Start)."""
    system = (
        f"Ты — профессиональный переводчик. Переведи входящий текст на язык "
        f"'{payload.target_language}'. Сохраняй смысл и эмоциональную окраску. "
        f"Верни ТОЛЬКО перевод без лишних слов."
    )
    result = await _ai_complete(prompt=payload.text, system_prompt=system)
    return TranslateResponse(original=payload.text, translated=result.strip())


@router.post("/stylize", response_model=StylizeResponse, dependencies=[Depends(require_pro)])
async def stylize_text(payload: StylizeRequest):
    """Стилизация под Tone of Voice (тариф Pro)."""
    system = (
        f"Перепиши входящий текст строго в следующем стиле: '{payload.style}'. "
        f"Сохраняй ключевые факты и смысл исходного сообщения. Верни ТОЛЬКО итоговый текст."
    )
    result = await _ai_complete(prompt=payload.text, system_prompt=system)
    return StylizeResponse(original=payload.text, stylized=result.strip(), style_used=payload.style)


@router.post("/smart-reply", response_model=SmartReplyResponse)
async def smart_reply(payload: SmartReplyRequest):
    """Генерация 3 быстрых вариантов ответа нейросетью (доступно на любом тарифе)."""
    system = (
        "На основе входящего сообщения собеседника предложи ровно 3 кратких, естественных и вежливых варианта ответа:\n"
        "1. Позитивный (согласие/подтверждение)\n"
        "2. Нейтральный/уточняющий\n"
        "3. Вежливый перенос/отказ\n"
        "Верни каждый вариант с новой строки, без цифр и маркировки."
    )
    raw = await _ai_complete(prompt=payload.context_text, system_prompt=system)
    lines = [line.strip().lstrip("-•123. ") for line in raw.strip().split("\n") if line.strip()]
    return SmartReplyResponse(suggestions=lines[:3])


@router.post("/template", response_model=TemplateResponse)
async def run_template(
    payload: TemplateRequest,
    x_api_key: str = Header(default="", alias="X-API-Key"),
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Выполняет шаблон, набранный в клавиатуре: встроенный или AI-промпт.

    Простые шаблоны «текст на замену» клавиатура подставляет сама, без сети:
    на сервер уходят только запросы, которым нужны данные или нейросеть.
    """
    command = payload.command.strip().lower()

    # Встроенные команды: считаются на сервере без обращения к LLM (экономим токены).
    if command in BUILTIN_TEMPLATE_COMMANDS:
        try:
            text = await crypto.build_crypto_table() if command == "/crypto" else ""
        except crypto.CryptoUnavailable as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=f"Не удалось получить курс криптовалют: {exc}",
            ) from exc
        return TemplateResponse(command=command, text=text, source="builtin")

    if not payload.is_prompt:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=(
                "Это не промпт-шаблон: текст на замену клавиатура подставляет локально. "
                "На сервер отправляются только шаблоны-промпты и встроенные команды."
            ),
        )
    if not payload.prompt.strip():
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Пустой промпт шаблона.",
        )

    # Промпт-шаблоны тратят токены — только Pro/business.
    await require_pro(x_api_key=x_api_key, x_device_id=x_device_id)

    answer = await _ai_complete(
        prompt=payload.prompt.strip(),
        system_prompt=(
            "Ты — помощник владельца в переписке. Выполни инструкцию пользователя "
            "и верни ТОЛЬКО готовый текст ответа: без пояснений, без кавычек и без вступлений."
        ),
    )
    return TemplateResponse(command=command, text=answer.strip(), source="ai")


@router.post("/templates/sync", response_model=SyncTemplatesResponse)
async def sync_templates(
    payload: SyncTemplatesRequest,
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Клавиатура присылает свои шаблоны (раз в час), чтобы автоответчик мог
    использовать их в ответах ИИ. Набор устройства заменяется целиком.
    """
    device_id = (x_device_id or "").strip()
    if not device_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Не передан X-Device-Id: по нему шаблоны привязываются к устройству.",
        )

    # Шаблоны принадлежат владельцу, от имени которого отвечает бот: сначала
    # смотрим связь устройства (код из бота), затем — MASTER_TELEGRAM_ID.
    owner: User | None = None
    async with async_session() as session:
        res_link = await session.execute(
            select(User)
            .join(DeviceLink, DeviceLink.user_id == User.id)
            .where(DeviceLink.device_id == device_id)
        )
        owner = res_link.scalar_one_or_none()
        if owner is None and settings.MASTER_TELEGRAM_ID:
            res_master = await session.execute(
                select(User).where(User.telegram_id == settings.MASTER_TELEGRAM_ID)
            )
            owner = res_master.scalar_one_or_none()

    saved = 0
    async with async_session() as session:
        await session.execute(
            delete(KeyboardTemplate).where(KeyboardTemplate.device_id == device_id)
        )
        for item in payload.templates:
            command = item.command.strip().lower()
            if not command.startswith("/") or len(command) > 32:
                continue
            session.add(
                KeyboardTemplate(
                    user_id=owner.id if owner else None,
                    device_id=device_id,
                    command=command,
                    text=item.text.strip(),
                    is_prompt=item.is_prompt,
                )
            )
            saved += 1
        await session.commit()

    return SyncTemplatesResponse(saved=saved, owner_linked=owner is not None)


@router.post("/link", response_model=LinkResponse)
async def link_device(
    payload: LinkRequest,
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Привязывает клавиатуру к пользователю бота по одноразовому коду.

    Код выдаётся в боте (меню «🔗 Связать клавиатуру») и живёт 15 минут.
    После привязки шаблоны этого устройства попадают к владельцу.
    """
    device_id = (x_device_id or "").strip()
    if not device_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Не передан X-Device-Id.",
        )

    code = payload.code.strip().upper()
    if not code:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Пустой код.")

    async with async_session() as session:
        res = await session.execute(select(PairingCode).where(PairingCode.code == code))
        pairing = res.scalar_one_or_none()
        if pairing is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Код не найден.")
        if pairing.used_at is not None:
            raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Код уже использован.")
        if pairing.expires_at < utcnow():
            raise HTTPException(status_code=status.HTTP_410_GONE, detail="Код истёк.")

        res_link = await session.execute(
            select(DeviceLink).where(DeviceLink.device_id == device_id)
        )
        link = res_link.scalar_one_or_none()
        if link is None:
            session.add(DeviceLink(device_id=device_id, user_id=pairing.user_id))
        else:
            link.user_id = pairing.user_id

        pairing.used_at = utcnow()
        pairing.used_by_device = device_id
        await session.commit()

        res_user = await session.execute(select(User).where(User.id == pairing.user_id))
        user = res_user.scalar_one_or_none()

    return LinkResponse(linked=True, username=user.username if user else None)


@router.get("/link", response_model=LinkResponse)
async def link_status(
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """Связана ли эта клавиатура с пользователем бота."""
    device_id = (x_device_id or "").strip()
    if not device_id:
        return LinkResponse(linked=False)

    async with async_session() as session:
        res = await session.execute(
            select(User)
            .join(DeviceLink, DeviceLink.user_id == User.id)
            .where(DeviceLink.device_id == device_id)
        )
        user = res.scalar_one_or_none()

    return LinkResponse(linked=user is not None, username=user.username if user else None)


@router.post("/stt", response_model=SpeechToTextResponse, dependencies=[Depends(require_pro)])
async def speech_to_text(file: UploadFile = File(...)):
    """STT Whisper (тариф Pro) с ограничением размера загружаемого аудио."""
    # Безопасное создание изолированного временного файла без Path Traversal
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as temp_wav:
        temp_path = temp_wav.name

    try:
        # Чтение с жёстким ограничением размера, чтобы не исчерпать память процесса.
        max_bytes = settings.MAX_STT_UPLOAD_BYTES
        chunks: list[bytes] = []
        total = 0
        while chunk := await file.read(1024 * 1024):
            total += len(chunk)
            if total > max_bytes:
                raise HTTPException(
                    status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                    detail="Аудиофайл слишком большой.",
                )
            chunks.append(chunk)
        content = b"".join(chunks)

        async with aiofiles.open(temp_path, "wb") as out_file:
            await out_file.write(content)

        with open(temp_path, "rb") as audio:
            try:
                transcription = await ai_router.whisper_client.audio.transcriptions.create(
                    model=settings.WHISPER_MODEL,
                    file=audio,
                    language="ru",
                    prompt="Удали все звуки-паразиты (эээ, ну, типа). Расставь знаки препинания и подходящие эмодзи."
                )
            except openai.APIStatusError as exc:
                raise HTTPException(
                    status_code=status.HTTP_502_BAD_GATEWAY,
                    detail=f"STT-провайдер отклонил запрос ({exc.status_code}).",
                ) from exc
            return SpeechToTextResponse(text=transcription.text)
    finally:
        if os.path.exists(temp_path):
            try:
                os.remove(temp_path)
            except OSError:
                pass


class StatusResponse(BaseModel):
    ok: bool
    tier: str
    ai_configured: bool


class AiCheckResponse(BaseModel):
    ok: bool
    tier: str


@router.get("/status", response_model=StatusResponse)
async def keyboard_status(x_device_id: str | None = Header(default=None, alias="X-Device-Id")):
    """
    Лёгкая проверка связи и ключа — для индикатора в настройках клавиатуры.
    Тариф Pro может быть активирован на устройстве промокодом.
    """
    tier = "pro" if await resolve_device_pro(x_device_id) else await resolve_owner_tier()
    return StatusResponse(
        ok=True,
        tier=tier,
        ai_configured=bool(settings.AI_API_KEY),
    )


@router.post("/ai-check", response_model=AiCheckResponse)
async def ai_check():
    """
    Реальная проверка доступности AI: минимальный запрос к LLM.
    Возвращает 502 с причиной, если провайдер не ответил.
    """
    await _ai_complete(
        prompt="ping",
        system_prompt="Ответь одним словом: ok",
        model=settings.AI_FAST_MODEL,
    )
    return AiCheckResponse(ok=True, tier=await resolve_owner_tier())


class PlacesRequest(BaseModel):
    text: str = Field(..., max_length=1000)


class PlaceOption(BaseModel):
    name: str
    address: str
    lat: float
    lon: float
    map_url: str


class PlacesResponse(BaseModel):
    options: list[PlaceOption]


NOMINATIM_URL = "https://nominatim.openstreetmap.org/search"
NOMINATIM_HEADERS = {"User-Agent": "AiKeyBot/0.2 (support@aikeybot.ru)"}


async def _nominatim_search(query: str) -> list[PlaceOption]:
    """Поиск места через OpenStreetMap Nominatim (бесплатно, без ключа)."""
    try:
        async with httpx.AsyncClient(timeout=10.0) as client:
            response = await client.get(
                NOMINATIM_URL,
                params={
                    "q": query,
                    "format": "jsonv2",
                    "limit": 5,
                    "accept-language": "ru",
                },
                headers=NOMINATIM_HEADERS,
            )
            response.raise_for_status()
            data = response.json()
    except Exception:
        return []

    options: list[PlaceOption] = []
    for item in data:
        try:
            lat = float(item["lat"])
            lon = float(item["lon"])
        except (KeyError, TypeError, ValueError):
            continue
        display = (item.get("display_name") or "").strip()
        name = (item.get("name") or "").strip() or display.split(",")[0].strip() or query
        options.append(
            PlaceOption(
                name=name,
                address=display,
                lat=lat,
                lon=lon,
                map_url=f"https://yandex.ru/maps/?pt={lon},{lat}&z=17&l=map",
            )
        )
    return options


@router.post("/places", response_model=PlacesResponse)
async def find_places(payload: PlacesRequest):
    """
    Поиск места по тексту сообщения: LLM вытаскивает запрос, Nominatim — координаты.
    Возвращает до 3 вариантов с готовой ссылкой на карту.
    """
    text = payload.text.strip()
    if not text:
        return PlacesResponse(options=[])

    query = text
    try:
        extracted = await ai_router.complete(
            prompt=text,
            system_prompt=(
                "Извлеки из сообщения название места, заведения или адрес для поиска на карте. "
                "Верни ТОЛЬКО поисковый запрос без пояснений и кавычек."
            ),
            model=settings.AI_FAST_MODEL,
        )
        cleaned = extracted.strip().strip('"').strip()
        if cleaned and len(cleaned) <= 200:
            query = cleaned
    except Exception:
        pass

    options = await _nominatim_search(query)
    return PlacesResponse(options=options[:3])


class PromoRedeemRequest(BaseModel):
    code: str = Field(..., max_length=32)
    device_id: str = Field(..., max_length=64)


class PromoRedeemResponse(BaseModel):
    ok: bool
    pro_until: str
    detail: str = ""


@router.post("/promo/redeem", response_model=PromoRedeemResponse)
async def redeem_promo(payload: PromoRedeemRequest):
    """Активирует одноразовый промокод: Pro на 30 дней для этого устройства."""
    code = payload.code.strip().upper()
    device_id = payload.device_id.strip()
    if not code or not device_id:
        raise HTTPException(status_code=400, detail="Пустой промокод или device_id")

    async with async_session() as session:
        result = await session.execute(select(PromoCode).where(PromoCode.code == code))
        promo = result.scalar_one_or_none()
        if promo is None:
            raise HTTPException(status_code=404, detail="Промокод не найден")
        if promo.redeemed_at is not None:
            raise HTTPException(status_code=409, detail="Промокод уже использован")

        now = utcnow()
        pro_until = now + timedelta(days=30)
        promo.redeemed_at = now
        promo.redeemed_by_device = device_id
        promo.pro_until = pro_until

        device_result = await session.execute(
            select(Device).where(Device.device_id == device_id)
        )
        device = device_result.scalar_one_or_none()
        if device is None:
            session.add(Device(device_id=device_id, pro_until=pro_until))
        else:
            device.pro_until = pro_until

        await session.commit()

    return PromoRedeemResponse(ok=True, pro_until=pro_until.isoformat())


class TierRequest(BaseModel):
    tier: str = Field(..., pattern="^(start|pro)$")


class TierResponse(BaseModel):
    tier: str


@router.post("/tier", response_model=TierResponse)
async def set_tier(
    payload: TierRequest,
    x_api_key: str = Header(default="", alias="X-API-Key"),
):
    """
    Смена тарифа владельца — ТОЛЬКО по MASTER_DEV_KEY (обычный SECRET_KEY не может).
    Нужна для Dev-Mode в настройках клавиатуры, чтобы тестировать Start и Pro.
    """
    if x_api_key != settings.MASTER_DEV_KEY:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Смена тарифа доступна только по MASTER_DEV_KEY.",
        )
    if settings.MASTER_TELEGRAM_ID <= 0:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="MASTER_TELEGRAM_ID не задан на сервере.",
        )

    async with async_session() as session:
        result = await session.execute(
            select(User).where(User.telegram_id == settings.MASTER_TELEGRAM_ID)
        )
        user = result.scalar_one_or_none()
        if not user:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Владелец не найден. Отправьте /start боту.",
            )
        user.tier = payload.tier
        await session.commit()

    return TierResponse(tier=payload.tier)