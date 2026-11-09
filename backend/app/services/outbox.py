"""Transactional outbox: поставить событие в очередь в одной транзакции с бизнес-изменением."""
from __future__ import annotations

import json
from typing import Any

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.database import OutboxMessage


async def enqueue(
    session: AsyncSession,
    kind: str,
    payload: dict[str, Any] | None = None,
    dedupe_key: str | None = None,
) -> bool:
    """Добавляет событие; при существующем dedupe_key возвращает False.

    Вызывающий коммитит транзакцию вместе со своим бизнес-изменением — событие
    либо появится вместе с ним, либо не появится вовсе.
    """
    if dedupe_key:
        exists = await session.scalar(
            select(OutboxMessage.id).where(OutboxMessage.dedupe_key == dedupe_key)
        )
        if exists is not None:
            return False
    session.add(
        OutboxMessage(
            kind=kind,
            payload=json.dumps(payload or {}, ensure_ascii=False, default=str),
            dedupe_key=dedupe_key,
        )
    )
    return True
