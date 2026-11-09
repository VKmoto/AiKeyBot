"""Фоновый воркер: обновления Telegram и transactional outbox.

Запускается отдельным контейнером (`python -m app.worker`). Вебхук только
складывает update в БД и сразу отвечает 200, поэтому медленный AI-ответ больше
не вызывает повторную доставку от Telegram.
"""
from __future__ import annotations

import asyncio
import json
import logging
import signal
from collections.abc import Awaitable, Callable
from datetime import timedelta
from typing import Any

from aiogram.types import Update
from sqlalchemy import select, update
from sqlalchemy.exc import IntegrityError

from app.bot.bot import bot, dp
from app.core.db import async_session
from app.core.config import settings
from app.core.logging import setup_logging
from app.models.database import OutboxMessage, TelegramUpdate, utcnow

logger = logging.getLogger("aikeybot.worker")

POLL_SECONDS = 1.0
BATCH = 10
MAX_BACKOFF_SECONDS = 300

OutboxHandler = Callable[[dict[str, Any]], Awaitable[None]]
_handlers: dict[str, OutboxHandler] = {}


def register_outbox_handler(kind: str, handler: OutboxHandler) -> None:
    _handlers[kind] = handler


def _claim_query(model, limit: int):
    stmt = (
        select(model)
        .where(model.status == "pending")
        .where((model.next_attempt_at.is_(None)) | (model.next_attempt_at <= utcnow()))
        .order_by(model.id)
        .limit(limit)
    )
    return stmt


async def process_telegram_updates(limit: int = BATCH) -> int:
    """Забирает пачку update и отдаёт их aiogram. Возвращает число обработанных."""
    async with async_session() as session:
        stmt = _claim_query(TelegramUpdate, limit).with_for_update(skip_locked=True)
        try:
            rows = (await session.execute(stmt)).scalars().all()
        except Exception:
            # SQLite/старые БД могут не поддерживать SKIP LOCKED — читаем без блокировки.
            await session.rollback()
            rows = (await session.execute(_claim_query(TelegramUpdate, limit))).scalars().all()
        for row in rows:
            row.status = "processing"
            row.attempts += 1
        await session.commit()
        claimed = [(row.id, row.update_id, row.payload, row.attempts) for row in rows]

    processed = 0
    for row_id, update_id, payload, attempts in claimed:
        try:
            data = json.loads(payload)
            update = Update.model_validate(data, context={"bot": bot})
            await dp.feed_update(bot, update)
            status, error = "done", None
        except Exception as exc:  # noqa: BLE001 — одно плохое обновление не валит воркер
            status, error = "failed", str(exc)[:2000]
            logger.exception("Не удалось обработать update %s", update_id)

        async with async_session() as session:
            row = await session.get(TelegramUpdate, row_id)
            if row is None:
                continue
            row.status = status
            row.processed_at = utcnow() if status == "done" else None
            row.last_error = error
            if status == "failed":
                delay = min(2 ** min(attempts, 8), MAX_BACKOFF_SECONDS)
                row.next_attempt_at = utcnow() + timedelta(seconds=delay)
            await session.commit()
        processed += 1
    return processed


async def process_outbox(limit: int = BATCH) -> int:
    """Забирает пачку событий outbox и вызывает зарегистрированные обработчики."""
    async with async_session() as session:
        stmt = _claim_query(OutboxMessage, limit).with_for_update(skip_locked=True)
        try:
            rows = (await session.execute(stmt)).scalars().all()
        except Exception:
            await session.rollback()
            rows = (await session.execute(_claim_query(OutboxMessage, limit))).scalars().all()
        for row in rows:
            row.status = "processing"
            row.attempts += 1
        await session.commit()
        claimed = [(row.id, row.kind, row.payload, row.attempts) for row in rows]

    processed = 0
    for row_id, kind, payload, attempts in claimed:
        handler = _handlers.get(kind)
        error: str | None = None
        if handler is None:
            error = f"нет обработчика для {kind}"
        else:
            try:
                await handler(json.loads(payload))
            except Exception as exc:  # noqa: BLE001
                error = str(exc)[:2000]
                logger.exception("Ошибка outbox %s (%s)", row_id, kind)

        async with async_session() as session:
            row = await session.get(OutboxMessage, row_id)
            if row is None:
                continue
            row.status = "done" if error is None else "failed"
            row.processed_at = utcnow() if error is None else None
            row.last_error = error
            if error is not None:
                delay = min(2 ** min(attempts, 8), MAX_BACKOFF_SECONDS)
                row.next_attempt_at = utcnow() + timedelta(seconds=delay)
            await session.commit()
        processed += 1
    return processed


async def recover_stuck() -> None:
    """Возвращает в очередь задачи, застрявшие в processing после падения воркера."""
    async with async_session() as session:
        await session.execute(
            update(TelegramUpdate)
            .where(TelegramUpdate.status == "processing")
            .values(status="pending")
        )
        await session.execute(
            update(OutboxMessage)
            .where(OutboxMessage.status == "processing")
            .values(status="pending")
        )
        await session.commit()


async def _notify_payment(payload: dict[str, Any]) -> None:
    """Уведомление владельцу об оплате; воркер может повторить — это допустимо."""
    if bot is None or not settings.MASTER_TELEGRAM_ID:
        return
    await bot.send_message(
        chat_id=settings.MASTER_TELEGRAM_ID,
        text=(
            "💳 Оплата PRO\n"
            f"Устройство: {payload.get('device_id', '?')}\n"
            f"Срок: +{payload.get('days', '?')} дней\n"
            f"Сумма: {payload.get('amount', '?')} ₽"
        ),
    )


register_outbox_handler("payment_succeeded", _notify_payment)


async def run_forever(stop: asyncio.Event | None = None) -> None:
    """Основной цикл: пачка update, пачка outbox, короткий сон."""
    stop = stop or asyncio.Event()
    while not stop.is_set():
        try:
            processed = await process_telegram_updates()
            processed += await process_outbox()
            if processed == 0:
                await asyncio.wait_for(stop.wait(), timeout=POLL_SECONDS)
        except asyncio.TimeoutError:
            continue
        except Exception:  # noqa: BLE001 — воркер не должен умирать от одной ошибки
            logger.exception("Ошибка цикла воркера")
            await asyncio.sleep(POLL_SECONDS)


async def main() -> None:
    setup_logging()
    await recover_stuck()
    logger.info("Воркер запущен")
    stop = asyncio.Event()
    loop = asyncio.get_running_loop()
    for sig in (signal.SIGTERM, signal.SIGINT):
        try:
            loop.add_signal_handler(sig, stop.set)
        except NotImplementedError:  # Windows
            pass
    try:
        await run_forever(stop)
    finally:
        if bot:
            await bot.session.close()
        logger.info("Воркер остановлен")


if __name__ == "__main__":
    asyncio.run(main())
