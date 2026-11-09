"""Синхронизация шаблонов клавиатуры с сервером.

Вынесено из `api/keyboard.py`: здесь нет FastAPI и HTTP-кодов, только доменная
операция «заменить набор шаблонов устройства». Транзакцию коммитит вызывающий.
"""
from __future__ import annotations

from collections.abc import Iterable
from typing import Any

from sqlalchemy import delete, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.database import DeviceApiKey, DeviceLink, KeyboardTemplate, User


async def _owner_for_device(session: AsyncSession, device_id: str, master_tg_id: int | None) -> User | None:
    result = await session.execute(
        select(User)
        .join(DeviceLink, DeviceLink.user_id == User.id)
        .where(DeviceLink.device_id == device_id)
    )
    owner = result.scalar_one_or_none()
    if owner is None and master_tg_id:
        result = await session.execute(select(User).where(User.telegram_id == master_tg_id))
        owner = result.scalar_one_or_none()
    return owner


async def sync_device_templates(
    session: AsyncSession,
    device_id: str,
    templates: Iterable[Any],
    master_tg_id: int | None = None,
) -> tuple[int, bool]:
    """Заменяет набор шаблонов устройства, возвращает (saved, owner_linked).

    Блокировка ключа устройства сериализует параллельные sync одного телефона:
    побеждает последний, но частичного набора не остаётся.
    """
    owner = await _owner_for_device(session, device_id, master_tg_id)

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

    saved = 0
    seen: set[str] = set()
    for item in templates:
        command = item.command.strip().lower()
        if not command.startswith("/") or len(command) > 32 or command in seen:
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
    return saved, owner is not None
