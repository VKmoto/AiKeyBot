import collections
import hashlib
import os
import tempfile
import threading
import time
from datetime import datetime, timedelta

import aiofiles
import httpx
import openai
from fastapi import APIRouter, Depends, File, Header, HTTPException, Request, Response, UploadFile, status
from pathlib import Path

from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field
from sqlalchemy import delete, select, text, update

from app.core.ai import AIProviderError, ai_router
from app.core.config import settings
from app.core.db import async_session
from app.models.database import (
    Device,
    DeviceApiKey,
    DeviceLink,
    DeviceOrder,
    DeviceOverride,
    DeviceToken,
    OwnerClaimCode,
    OwnerDevice,
    KeyboardTemplate,
    PairingCode,
    PromoCode,
    RecoveryCode,
    User,
    utcnow,
)
from app.services import billing, builtins, crypto, ratelimit, subscription
from app.services.payments import robokassa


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


#: Отдельный лимит на выдачу персональных ключей (по IP), чтобы не «наплодить» их.
_register_hits: dict[str, collections.deque] = {}
_REGISTER_LIMIT_PER_HOUR = 20


def _register_allowed(ip: str) -> bool:
    now = time.monotonic()
    with _rate_lock:
        dq = _register_hits.setdefault(ip, collections.deque())
        while dq and dq[0] <= now - 3600:
            dq.popleft()
        if len(dq) >= _REGISTER_LIMIT_PER_HOUR:
            return False
        dq.append(now)
    return True


# ----------------------------------------------------------------------
# Авторизация и тарифы
# ----------------------------------------------------------------------
async def device_id_from_key(api_key: str | None) -> str | None:
    """Устройство, которому выдан этот персональный ключ (в базе только хэш)."""
    key = (api_key or "").strip()
    if not key:
        return None
    async with async_session() as session:
        res = await session.execute(
            select(DeviceApiKey.device_id).where(
                DeviceApiKey.key_hash == subscription.hash_secret(key),
                DeviceApiKey.revoked_at.is_(None),
            )
        )
        return res.scalar_one_or_none()


async def owner_device_id() -> str | None:
    """
    Устройство владельца — первое зарегистрировавшееся.

    Если строки ещё нет (переход с версии без этой таблицы), владельцем считается
    единственное зарегистрированное устройство: так уже подключённый телефон
    не теряет переключатель тарифа.
    """
    # Явная настройка сервера — самый предсказуемый способ.
    configured = (settings.OWNER_DEVICE_ID or "").strip()
    if configured:
        return configured

    async with async_session() as session:
        res = await session.execute(select(OwnerDevice.device_id).order_by(OwnerDevice.id).limit(1))
        owner = res.scalar_one_or_none()
        if owner:
            return owner

        res_dev = await session.execute(
            select(DeviceApiKey.device_id)
            .where(DeviceApiKey.revoked_at.is_(None))
            .distinct()
        )
        devices = list(res_dev.scalars().all())
        return devices[0] if len(devices) == 1 else None


async def verify_keyboard_access(
    request: Request,
    x_api_key: str | None = Header(None, alias="X-API-Key"),
):
    """
    Авторизация запросов клавиатуры + защита от расходования AI-токенов.

    В production нужен персональный ключ устройства (X-API-Key), который выдаётся
    при первом запуске: он постоянный и привязан к устройству. Никаких общих ключей
    сборка больше не носит и сервер их не принимает.
    В development/testing проверки отключены для локальной отладки.

    Устройство из ключа кладём в ``request.state``: эндпоинты, принимающие
    ``X-Device-Id`` отдельно, обязаны сверить его с ключом, иначе возможен IDOR.
    """
    if settings.APP_ENV in ("development", "testing"):
        return True

    device_id = await device_id_from_key(x_api_key)
    if device_id is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Неверный или отсутствующий ключ устройства (X-API-Key).",
        )
    request.state.device_id = device_id

    if settings.RATE_LIMIT_ENABLED and not await ratelimit.allow(f"kb:{x_api_key}"):
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Слишком много запросов. Попробуйте позже.",
        )
    return True


# Небольшие TTL-кэши: тариф владельца и Pro устройства меняются редко,
# а запросы к ним идут на каждый /status, /stylize и /stt.
_DEVICE_PRO_TTL_SECONDS = 30.0
_DEVICE_PRO_CACHE_MAX = 1000

_device_pro_cache: dict[str, tuple[float, bool]] = {}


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


def invalidate_device_pro(device_id: str | None) -> None:
    """Сбрасывает кэш PRO устройства после активации подписки/промокода."""
    if device_id:
        _device_pro_cache.pop(device_id, None)


def clear_auth_caches() -> None:
    """Сбросить TTL-кэш PRO устройства (используется тестами и после оплаты)."""
    _device_pro_cache.clear()


def bearer_token(authorization: str | None) -> str | None:
    """Достаёт токен устройства из заголовка Authorization: Bearer <token>."""
    if not authorization:
        return None
    scheme, _, value = authorization.partition(" ")
    if scheme.lower() != "bearer":
        return None
    token = value.strip()
    return token or None


async def active_device_proof(
    device_id: str | None,
    token: str | None,
) -> tuple[bool, "datetime | None"]:
    """
    Есть ли у устройства активный PRO и до какого числа.

    Доказательство — токен устройства (в базе только хэш). Если токена нет,
    остаётся совместимость: промокод, активированный на этом устройстве.
    """
    now = utcnow()

    if token:
        async with async_session() as session:
            res = await session.execute(
                select(DeviceToken).where(
                    DeviceToken.token_hash == subscription.hash_secret(token),
                    DeviceToken.revoked_at.is_(None),
                )
            )
            device_token = res.scalar_one_or_none()
            if device_token is not None:
                res_dev = await session.execute(
                    select(Device).where(Device.device_id == device_token.device_id)
                )
                device = res_dev.scalar_one_or_none()
                if device is not None and subscription.is_active(device.pro_until, now):
                    return True, device.pro_until
                return False, None

    # Совместимость: промокод на устройстве (без токена).
    if await resolve_device_pro(device_id):
        async with async_session() as session:
            res = await session.execute(select(Device).where(Device.device_id == device_id))
            device = res.scalar_one_or_none()
        return True, device.pro_until if device else None

    return False, None


async def device_override_tier(device_id: str | None) -> str | None:
    """Принудительный тариф Dev-Mode для устройства: 'start' | 'pro' | None."""
    if not device_id:
        return None
    async with async_session() as session:
        res = await session.execute(
            select(DeviceOverride.tier).where(DeviceOverride.device_id == device_id)
        )
        return res.scalar_one_or_none()


async def _grant_pro(session, device_id: str, days: int):
    """Продлевает PRO устройству и возвращает новую дату окончания."""
    now = utcnow()
    res = await session.execute(select(Device).where(Device.device_id == device_id))
    device = res.scalar_one_or_none()
    if device is None:
        device = Device(device_id=device_id, pro_until=subscription.extend_until(None, days, now))
        session.add(device)
    else:
        device.pro_until = subscription.extend_until(device.pro_until, days, now)
    return device.pro_until


async def _issue_device_token(session, device_id: str) -> str:
    """Выдаёт новый токен устройства (в базе — только хэш) и возвращает его клиенту."""
    token = subscription.new_secret()
    session.add(DeviceToken(device_id=device_id, token_hash=subscription.hash_secret(token)))
    return token


async def _issue_recovery_code(session, device_id: str) -> str:
    """Выдаёт код восстановления подписки на новое устройство."""
    code = subscription.new_recovery_code()
    session.add(RecoveryCode(device_id=device_id, code_hash=subscription.hash_secret(code)))
    return code


async def require_pro(
    x_api_key: str = Header(default="", alias="X-API-Key"),
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
    authorization: str | None = Header(default=None, alias="Authorization"),
):
    """
    Доступ только с активной подпиской PRO на устройстве.

    - В development/testing доступ открыт (для локальной отладки).
    - Устройство владельца может принудительно переключить тариф (переключатель PRO/START).
    - Иначе нужен токен устройства с действующей подпиской
      (или промокод, активированный на этом устройстве).
    Общих ключей и привязки к MASTER_TELEGRAM_ID в проверке тарифа нет:
    PRO принадлежит устройству.
    """
    if settings.APP_ENV in ("development", "testing"):
        return "pro"

    # Переключатель устройства владельца сильнее всего остального: он и существует,
    # чтобы смотреть START на своём телефоне, не сбрасывая подписку.
    override = await device_override_tier(x_device_id)
    if override is not None:
        if override == "pro":
            return "pro"
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Тариф START включён переключателем на устройстве владельца.",
        )

    is_pro, _until = await active_device_proof(x_device_id, bearer_token(authorization))
    if is_pro:
        return "pro"

    raise HTTPException(
        status_code=status.HTTP_403_FORBIDDEN,
        detail="Функция доступна по подписке PRO. Оформить можно в настройках клавиатуры.",
    )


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
    #: Аргумент встроенной команды: /ip 8.8.8.8, /country Япония.
    argument: str = Field(default="", max_length=120)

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
BUILTIN_TEMPLATE_COMMANDS = frozenset({"/crypto"}) | builtins.COMMANDS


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
    authorization: str | None = Header(default=None, alias="Authorization"),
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
            if command == "/crypto":
                text = await crypto.build_crypto_table()
            else:
                text = await builtins.run(command, payload.argument)
        except crypto.CryptoUnavailable as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=f"Не удалось получить курс криптовалют: {exc}",
            ) from exc
        except builtins.BuiltinUnavailable as exc:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=f"Встроенный шаблон временно недоступен: {exc}",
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
    await require_pro(
        x_api_key=x_api_key, x_device_id=x_device_id, authorization=authorization
    )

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
    request: Request,
    payload: SyncTemplatesRequest,
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
    x_api_key: str | None = Header(default="", alias="X-API-Key"),
):
    """
    Клавиатура присылает свои шаблоны (раз в час), чтобы автоответчик мог
    использовать их в ответах ИИ. Набор устройства заменяется целиком.

    Авторизация: X-API-Key обязателен (проверяет роутер), а ``X-Device-Id``
    обязан совпадать с устройством из ключа. Иначе любой владелец ключа мог бы
    перезаписать шаблоны чужого устройства.
    """
    device_id = (x_device_id or "").strip()
    if not device_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Не передан X-Device-Id: по нему шаблоны привязываются к устройству.",
        )

    caller_device = getattr(request.state, "device_id", None)
    if settings.APP_ENV not in ("development", "testing"):
        if caller_device is None:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Нужен ключ устройства (X-API-Key).",
            )
        if caller_device != device_id:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Ключ принадлежит другому устройству.",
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
        # Блокируем ключ устройства: два параллельных sync одного устройства
        # не должны перемешать наборы (побеждает последний, но без дублей).
        await session.execute(
            select(DeviceApiKey.id)
            .where(
                DeviceApiKey.device_id == device_id,
                DeviceApiKey.revoked_at.is_(None),
            )
            .with_for_update()
        )
        await session.execute(
            delete(KeyboardTemplate).where(KeyboardTemplate.device_id == device_id)
        )
        seen: set[str] = set()
        for item in payload.templates:
            command = item.command.strip().lower()
            if not command.startswith("/") or len(command) > 32:
                continue
            if command in seen:
                continue
            seen.add(command)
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
    #: Дата окончания подписки PRO (ISO) — чтобы показать «PRO до …».
    pro_until: str | None = None
    #: Это устройство владельца: у него есть переключатель PRO/START.
    owner: bool = False


class AiCheckResponse(BaseModel):
    ok: bool
    tier: str


@router.get("/status", response_model=StatusResponse)
async def keyboard_status(
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
    x_api_key: str = Header(default="", alias="X-API-Key"),
    authorization: str | None = Header(default=None, alias="Authorization"),
):
    """
    Лёгкая проверка связи и подписки — для индикатора в настройках клавиатуры.
    Порядок: переключатель устройства владельца → подписка устройства.
    """
    caller_device = await device_id_from_key(x_api_key)
    is_owner = caller_device is not None and caller_device == await owner_device_id()

    override = await device_override_tier(x_device_id)
    if override is not None:
        return StatusResponse(
            ok=True,
            tier=override,
            ai_configured=bool(settings.AI_API_KEY),
            pro_until=None,
            owner=is_owner,
        )

    is_pro, pro_until = await active_device_proof(x_device_id, bearer_token(authorization))
    return StatusResponse(
        ok=True,
        tier="pro" if is_pro else "start",
        ai_configured=bool(settings.AI_API_KEY),
        pro_until=pro_until.isoformat() if pro_until else None,
        owner=is_owner,
    )


@router.post("/ai-check", response_model=AiCheckResponse)
async def ai_check(
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
    x_api_key: str = Header(default="", alias="X-API-Key"),
    authorization: str | None = Header(default=None, alias="Authorization"),
):
    """
    Реальная проверка доступности AI: минимальный запрос к LLM.
    Возвращает 502 с причиной, если провайдер не ответил.
    """
    await _ai_complete(
        prompt="ping",
        system_prompt="Ответь одним словом: ok",
        model=settings.AI_FAST_MODEL,
    )
    override = await device_override_tier(x_device_id)
    if override is not None:
        return AiCheckResponse(ok=True, tier=override)

    is_pro, _until = await active_device_proof(x_device_id, bearer_token(authorization))
    return AiCheckResponse(ok=True, tier="pro" if is_pro else "start")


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
    #: Токен устройства: по нему клавиатура подтверждает PRO.
    token: str = ""
    #: Код восстановления подписки на новое устройство.
    recovery_code: str = ""


@router.post("/promo/redeem", response_model=PromoRedeemResponse)
async def redeem_promo(payload: PromoRedeemRequest):
    """Активирует одноразовый промокод: Pro на 30 дней для этого устройства."""
    code = payload.code.strip().upper()
    device_id = payload.device_id.strip()
    if not code or not device_id:
        raise HTTPException(status_code=400, detail="Пустой промокод или device_id")

    async with async_session() as session:
        result = await session.execute(
            select(PromoCode).where(PromoCode.code == code).with_for_update()
        )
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

        await billing.set_device_pro_until(session, device_id, pro_until)

        token = await _issue_device_token(session, device_id)
        recovery_code = await _issue_recovery_code(session, device_id)

        await session.commit()

    invalidate_device_pro(device_id)

    return PromoRedeemResponse(
        ok=True,
        pro_until=pro_until.isoformat(),
        token=token,
        recovery_code=recovery_code,
    )


class OwnerClaimRequest(BaseModel):
    #: Код, который бот выдал владельцу командой /owner.
    code: str = Field(..., max_length=32)


class OwnerClaimResponse(BaseModel):
    owner: bool
    device_id: str


@router.post("/owner/claim", response_model=OwnerClaimResponse)
async def claim_owner_device(
    payload: OwnerClaimRequest,
    x_api_key: str = Header(default="", alias="X-API-Key"),
):
    """
    Назначает ЭТО устройство устройством владельца по одноразовому коду из бота.

    Нужно после переустановки приложения или смены телефона: device_id меняется,
    и «первое подключившееся устройство» уже не то. Код выдаёт владелец в боте
    командой `/owner` (живёт 10 минут, одноразовый).
    """
    caller_device = await device_id_from_key(x_api_key)
    if caller_device is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Неверный ключ устройства.",
        )

    code = (payload.code or "").strip().upper()
    if not code:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Пустой код.")

    now = utcnow()
    async with async_session() as session:
        res = await session.execute(
            select(OwnerClaimCode)
            .where(OwnerClaimCode.code_hash == subscription.hash_secret(code))
            .with_for_update()
        )
        claim = res.scalar_one_or_none()
        if claim is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Код не найден.")
        if claim.used_at is not None:
            raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Код уже использован.")
        if claim.expires_at < now:
            raise HTTPException(status_code=status.HTTP_410_GONE, detail="Код истёк.")

        # Владелец один: сериализуем замену advisory-локом (Postgres) и
        # блокировкой строк, чтобы два одновременных claim не создали двух владельцев.
        bind = session.get_bind()
        if bind is not None and bind.dialect.name == "postgresql":
            await session.execute(text("SELECT pg_advisory_xact_lock(918273645)"))
        existing = await session.execute(select(OwnerDevice).with_for_update())
        for row in existing.scalars().all():
            await session.delete(row)
        session.add(OwnerDevice(device_id=caller_device))

        claim.used_at = now
        claim.used_by_device = caller_device
        await session.commit()

    return OwnerClaimResponse(owner=True, device_id=caller_device)


class DevTierRequest(BaseModel):
    tier: str = Field(..., pattern="^(start|pro)$")


class DevTierResponse(BaseModel):
    tier: str


@router.post("/dev-tier", response_model=DevTierResponse)
async def set_dev_tier(
    payload: DevTierRequest,
    x_api_key: str = Header(default="", alias="X-API-Key"),
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Переключатель тарифа устройства владельца (первое подключившееся устройство).

    Нужен, чтобы смотреть START и PRO на своём телефоне, не сбрасывая оплаченную
    подписку. Доступен только тому устройству, чей персональный ключ зарегистрирован
    первым: остальные идут стандартным путём (подписка или промокод).
    """
    caller_device = await device_id_from_key(x_api_key)
    owner = await owner_device_id()
    if caller_device is None or owner is None or caller_device != owner:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Переключатель тарифа доступен только устройству владельца.",
        )

    device_id = caller_device

    async with async_session() as session:
        res = await session.execute(
            select(DeviceOverride).where(DeviceOverride.device_id == device_id)
        )
        override = res.scalar_one_or_none()
        if override is None:
            session.add(DeviceOverride(device_id=device_id, tier=payload.tier))
        else:
            override.tier = payload.tier
            override.updated_at = utcnow()
        await session.commit()

    return DevTierResponse(tier=payload.tier)


class RegisterResponse(BaseModel):
    #: Персональный ключ устройства. Хранится только на телефоне (в базе — хэш).
    api_key: str
    #: Первое устройство становится устройством владельца.
    owner: bool = False


public_router = APIRouter(prefix="/keyboard", tags=["Keyboard API"])

#: Языковые пакеты словарей: строки «слово частота», UTF-8.
DICTIONARY_DIR = Path(__file__).resolve().parent.parent / "data" / "dictionaries"
DICTIONARY_LANGUAGES = frozenset({"ru", "en", "de", "fr", "es", "it", "pt", "pl", "tr", "uk"})


@public_router.get("/dictionary/{language}")
async def keyboard_dictionary(language: str, request: Request):
    """Скачивание словаря для свайпа, подсказок и автозамены.

    Пакет — текстовый файл с частотным словарём (по строке на слово). Отдаётся без
    ключа устройства: это статические данные, а не персональная функция.
    """
    lang = language.strip().lower()
    if len(lang) != 2 or not lang.isalpha():
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Неизвестный язык словаря.",
        )
    path = DICTIONARY_DIR / f"{lang}.txt"
    if lang not in DICTIONARY_LANGUAGES or not path.exists():
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Словарь для языка «{lang}» пока не готов.",
        )
    text = path.read_text(encoding="utf-8")
    # ETag считаем от содержимого: пакет обновился — клиент это увидит.
    etag = '"' + hashlib.sha1(text.encode("utf-8")).hexdigest()[:16] + '"'
    cache_headers = {
        "Cache-Control": "public, max-age=86400",
        "X-Dictionary-Words": str(text.count("\n")),
        "ETag": etag,
    }
    if request.headers.get("if-none-match") == etag:
        return Response(status_code=status.HTTP_304_NOT_MODIFIED, headers=cache_headers)
    return PlainTextResponse(
        text,
        media_type="text/plain; charset=utf-8",
        headers=cache_headers,
    )


@public_router.post("/register", response_model=RegisterResponse)
async def register_device(
    request: Request,
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Выдаёт персональный постоянный ключ устройства (первый запуск приложения).

    Общий SECRET_KEY больше не зашивается в сборку: ключ выдаётся здесь, хранится
    на телефоне и в базе только в виде хэша. Повторный вызов (например, после
    очистки данных) отзывает прежние ключи устройства и выдаёт новый.
    """
    if settings.APP_ENV not in ("development", "testing"):
        ip = request.client.host if request.client else "unknown"
        if not _register_allowed(ip):
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail="Слишком много запросов на получение ключа. Попробуйте позже.",
            )

    device_id = (x_device_id or "").strip()
    if not device_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Не передан X-Device-Id.",
        )

    api_key = subscription.new_secret()
    now = utcnow()
    async with async_session() as session:
        # Первое зарегистрировавшееся устройство становится устройством владельца:
        # у него будет постоянный переключатель тарифа.
        owner_exists = await session.execute(select(OwnerDevice.id).limit(1))
        is_owner = owner_exists.scalar_one_or_none() is None
        if is_owner:
            session.add(OwnerDevice(device_id=device_id))

        await session.execute(
            update(DeviceApiKey)
            .where(DeviceApiKey.device_id == device_id, DeviceApiKey.revoked_at.is_(None))
            .values(revoked_at=now)
        )
        session.add(DeviceApiKey(device_id=device_id, key_hash=subscription.hash_secret(api_key)))
        await session.commit()

    return RegisterResponse(api_key=api_key, owner=is_owner)


class SubscribeRequest(BaseModel):
    """Тариф подписки: `month` (100 ₽ / 30 дней) или `year` (1000 ₽ / 365 дней)."""

    plan: str = Field(default="month", max_length=16)


class SubscribeResponse(BaseModel):
    payment_url: str
    #: Секрет заказа: по нему клавиатура заберёт токен после оплаты.
    claim_token: str
    amount: float
    days: int
    plan: str


class SubscribeStatusRequest(BaseModel):
    claim_token: str = Field(..., max_length=128)


class SubscribeStatusResponse(BaseModel):
    #: pending | paid
    status: str = "pending"
    token: str = ""
    pro_until: str = ""
    recovery_code: str = ""


class RecoverRequest(BaseModel):
    code: str = Field(..., max_length=32)


class RecoverResponse(BaseModel):
    token: str
    pro_until: str
    recovery_code: str


@router.post("/subscribe", response_model=SubscribeResponse)
async def subscribe(
    payload: SubscribeRequest,
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """Создаёт заказ подписки PRO для этого устройства и ссылку на оплату."""
    device_id = (x_device_id or "").strip()
    if not device_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Не передан X-Device-Id.",
        )

    plan = subscription.get_plan(payload.plan)
    if plan is None:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Неизвестный тариф. Доступны: month, year.",
        )

    invoice_id = robokassa.generate_invoice_id()
    claim_token = subscription.new_secret()

    async with async_session() as session:
        session.add(
            DeviceOrder(
                invoice_id=invoice_id,
                device_id=device_id,
                plan=plan.key,
                days=plan.days,
                amount=plan.amount,
                currency="RUB",
                status="pending",
                claim_hash=subscription.hash_secret(claim_token),
            )
        )
        await session.commit()

    payment_url = robokassa.generate_payment_link(
        invoice_id=invoice_id,
        amount=float(plan.amount),
        description=f"AiKeyBot PRO — {plan.title}",
    )
    return SubscribeResponse(
        payment_url=payment_url,
        claim_token=claim_token,
        amount=float(plan.amount),
        days=plan.days,
        plan=plan.key,
    )


@router.post("/subscribe/status", response_model=SubscribeStatusResponse)
async def subscribe_status(payload: SubscribeStatusRequest):
    """
    Статус заказа подписки. После оплаты один раз выдаёт токен устройства
    и код восстановления (дальше они хранятся на телефоне).
    """
    claim_hash = subscription.hash_secret(payload.claim_token)

    async with async_session() as session:
        res = await session.execute(
            select(DeviceOrder).where(DeviceOrder.claim_hash == claim_hash)
        )
        order = res.scalar_one_or_none()
        if order is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Заказ не найден.")
        if order.status != "paid":
            return SubscribeStatusResponse(status="pending")

        if order.claimed_at is not None:
            # Повторный опрос: секреты уже выданы, показываем только статус.
            return SubscribeStatusResponse(status="paid")

        token = await _issue_device_token(session, order.device_id)
        recovery_code = await _issue_recovery_code(session, order.device_id)
        order.claimed_at = utcnow()
        await session.commit()

        res_dev = await session.execute(select(Device).where(Device.device_id == order.device_id))
        device = res_dev.scalar_one_or_none()

    return SubscribeStatusResponse(
        status="paid",
        token=token,
        pro_until=device.pro_until.isoformat() if device and device.pro_until else "",
        recovery_code=recovery_code,
    )


@router.post("/recover", response_model=RecoverResponse)
async def recover_subscription(
    payload: RecoverRequest,
    x_device_id: str | None = Header(default=None, alias="X-Device-Id"),
):
    """
    Переносит подписку PRO на это устройство по коду восстановления.

    Старое устройство теряет PRO (его токены отзываются), новое получает
    остаток подписки, свой токен и новый код восстановления.
    """
    device_id = (x_device_id or "").strip()
    if not device_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Не передан X-Device-Id.",
        )

    code = subscription.normalize_recovery_code(payload.code)
    if not code:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Пустой код.")

    now = utcnow()
    async with async_session() as session:
        res = await session.execute(
            select(RecoveryCode).where(RecoveryCode.code_hash == subscription.hash_secret(code))
        )
        recovery = res.scalar_one_or_none()
        if recovery is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Код не найден.")
        if recovery.used_at is not None and (now - recovery.used_at) < timedelta(days=30):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Этот код уже использован. Новый выдаётся после следующего платежа.",
            )

        res_old = await session.execute(select(Device).where(Device.device_id == recovery.device_id))
        old_device = res_old.scalar_one_or_none()
        if old_device is None or not subscription.is_active(old_device.pro_until, now):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Подписка на устройстве, к которому привязан код, не активна.",
            )

        res_new = await session.execute(select(Device).where(Device.device_id == device_id))
        new_device = res_new.scalar_one_or_none()

        # Остаток подписки переезжает на новое устройство; если у него уже есть
        # своя подписка — берём более позднюю дату, чтобы дни не сгорали.
        candidates = [d for d in (old_device.pro_until, new_device.pro_until if new_device else None) if d]
        target_until = max(candidates) if candidates else old_device.pro_until

        if new_device is None:
            new_device = Device(device_id=device_id, pro_until=target_until)
            session.add(new_device)
        else:
            new_device.pro_until = target_until

        old_device.pro_until = now
        await session.execute(
            update(DeviceToken)
            .where(DeviceToken.device_id == old_device.device_id, DeviceToken.revoked_at.is_(None))
            .values(revoked_at=now)
        )

        token = await _issue_device_token(session, device_id)
        recovery_code = await _issue_recovery_code(session, device_id)
        recovery.used_at = now
        recovery.used_by_device = device_id

        await session.commit()

    invalidate_device_pro(device_id)
    invalidate_device_pro(recovery.device_id)

    return RecoverResponse(
        token=token,
        pro_until=target_until.isoformat(),
        recovery_code=recovery_code,
    )


