"""Денежные операции с блокировками: продление PRO и журнал событий.

Вынесено из HTTP-слоя, чтобы один и тот же код использовали ResultURL, промокоды
и (в будущем) другие платёжные провайдеры.
"""
from __future__ import annotations

import json
from datetime import datetime

from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.database import Device, PaymentEvent
from app.services import subscription


async def extend_device_pro(
    session: AsyncSession,
    device_id: str,
    days: int,
    now: datetime,
) -> Device:
    """Продлевает PRO устройству под блокировкой строки.

    Если устройства ещё нет (первая оплата), создаём его. Гонку двух первых
    оплат разводим savepoint'ом: проигравший откатывает только вставку и
    перечитывает строку, не ломая внешнюю транзакцию.
    """
    for _ in range(2):
        device = (
            await session.execute(
                select(Device).where(Device.device_id == device_id).with_for_update()
            )
        ).scalar_one_or_none()
        if device is not None:
            device.pro_until = subscription.extend_until(device.pro_until, days, now)
            return device
        try:
            async with session.begin_nested():
                device = Device(
                    device_id=device_id,
                    pro_until=subscription.extend_until(None, days, now),
                )
                session.add(device)
                await session.flush()
            return device
        except IntegrityError:
            # Параллельный запрос уже создал устройство — читаем его под блокировкой.
            continue
    raise RuntimeError(f"Не удалось создать устройство {device_id}")


async def set_device_pro_until(
    session: AsyncSession,
    device_id: str,
    pro_until: datetime,
) -> Device:
    """Устанавливает точную дату PRO (промокод), создавая устройство при необходимости."""
    for _ in range(2):
        device = (
            await session.execute(
                select(Device).where(Device.device_id == device_id).with_for_update()
            )
        ).scalar_one_or_none()
        if device is not None:
            device.pro_until = pro_until
            return device
        try:
            async with session.begin_nested():
                device = Device(device_id=device_id, pro_until=pro_until)
                session.add(device)
                await session.flush()
            return device
        except IntegrityError:
            continue
    raise RuntimeError(f"Не удалось создать устройство {device_id}")


async def record_payment_event(
    session: AsyncSession,
    invoice_id: str,
    event_type: str,
    payload: dict,
) -> None:
    """Пишет событие один раз; повтор с тем же invoice_id не создаёт дубль."""
    exists = await session.scalar(
        select(PaymentEvent.id).where(
            PaymentEvent.invoice_id == invoice_id,
            PaymentEvent.event_type == event_type,
        )
    )
    if exists is None:
        session.add(
            PaymentEvent(
                invoice_id=invoice_id,
                event_type=event_type,
                payload=json.dumps(payload, ensure_ascii=False, default=str),
            )
        )
