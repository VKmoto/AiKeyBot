"""Устройства и тарифы: ключи, PRO-кэш, токены и коды восстановления.

Вынесено из `api/keyboard.py`. Здесь нет FastAPI: только БД и доменные правила.
HTTP-зависимость `require_pro` осталась в API и использует эти функции.
"""
from __future__ import annotations

import time
from datetime import datetime

from sqlalchemy import select

from app.core.config import settings
from app.core.db import async_session
from app.models.database import (
    Device,
    DeviceApiKey,
    DeviceOverride,
    DeviceToken,
    OwnerDevice,
    RecoveryCode,
    utcnow,
)
from app.services import subscription

_DEVICE_PRO_TTL_SECONDS = 30.0
_DEVICE_PRO_CACHE_MAX = 1000

_device_pro_cache: dict[str, tuple[float, bool]] = {}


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
    """Устройство владельца — первое зарегистрировавшееся."""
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
    if device_id:
        _device_pro_cache.pop(device_id, None)


def clear_auth_caches() -> None:
    """Сбросить TTL-кэш PRO устройства (тесты и после оплаты)."""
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
) -> tuple[bool, datetime | None]:
    """Есть ли у устройства активный PRO и до какого числа."""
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


async def grant_pro(session, device_id: str, days: int):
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


async def issue_device_token(session, device_id: str) -> str:
    """Выдаёт новый токен устройства (в базе — только хэш)."""
    token = subscription.new_secret()
    session.add(DeviceToken(device_id=device_id, token_hash=subscription.hash_secret(token)))
    return token


async def issue_recovery_code(session, device_id: str) -> str:
    """Выдаёт код восстановления подписки на новое устройство."""
    code = subscription.new_recovery_code()
    session.add(RecoveryCode(device_id=device_id, code_hash=subscription.hash_secret(code)))
    return code
