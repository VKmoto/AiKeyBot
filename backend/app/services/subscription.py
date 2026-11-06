"""Подписка PRO на устройство: тарифы, секреты и расчёт срока.

Модель без аккаунтов: PRO принадлежит устройству (technical device_id) и
подтверждается токеном. Никаких персональных данных и почты — только
идентификатор устройства, платёж и срок действия.

Модуль не зависит от FastAPI и БД (кроме утилит), поэтому правила тарифов и
расчёта дат покрыты unit-тестами.
"""
from __future__ import annotations

import hashlib
import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta
from decimal import Decimal

#: Тарифы подписки. Цена — «меньше чашки кофе», срок — 30/365 дней.
@dataclass(frozen=True)
class Plan:
    key: str
    title: str
    days: int
    amount: Decimal


PLANS: dict[str, Plan] = {
    "month": Plan(key="month", title="1 месяц", days=30, amount=Decimal("100")),
    "year": Plan(key="year", title="1 год", days=365, amount=Decimal("1000")),
}

DEFAULT_PLAN = "month"

#: Алфавит кода восстановления — без похожих символов (нет O/0, I/1).
RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
RECOVERY_CODE_LENGTH = 12

#: Сколько байт энтропии в токене устройства (base64url получится ~43 символа).
TOKEN_BYTES = 32


def get_plan(key: str) -> Plan | None:
    return PLANS.get((key or "").strip().lower())


def new_secret() -> str:
    """Случайный секрет для токена устройства / claim-токена заказа."""
    return secrets.token_urlsafe(TOKEN_BYTES)


def hash_secret(value: str) -> str:
    """В базе хранятся только хэши секретов."""
    return hashlib.sha256((value or "").encode("utf-8")).hexdigest()


def new_recovery_code() -> str:
    """Код восстановления PRO, который пользователь сохраняет сам."""
    return "".join(secrets.choice(RECOVERY_ALPHABET) for _ in range(RECOVERY_CODE_LENGTH))


def normalize_recovery_code(raw: str | None) -> str:
    """Приводит ввод к верхнему регистру без пробелов и дефисов."""
    return "".join(ch for ch in (raw or "").upper() if ch.isalnum())


def extend_until(current: datetime | None, days: int, now: datetime) -> datetime:
    """
    Продлевает подписку на [days] дней.

    Если подписка ещё активна — прибавляем к её концу (оплаченные дни не сгорают),
    иначе отсчитываем от текущего момента.
    """
    base = current if current and current > now else now
    return base + timedelta(days=days)


def is_active(pro_until: datetime | None, now: datetime) -> bool:
    return bool(pro_until and pro_until > now)
