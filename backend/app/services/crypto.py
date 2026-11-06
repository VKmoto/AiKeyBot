"""Курсы криптовалют из открытых API — без ключей и без токенов LLM.

Источник по умолчанию — CoinGecko (отдаёт и абсолютное изменение за 24 часа),
запасной — CoinLore (там есть цена и процент, абсолютное изменение считаем сами).
Ответ кэшируется на минуту: публичные API лимитируют запросы, а шаблон /crypto
могут нажимать часто.

Модуль не зависит от FastAPI и БД: форматирование таблицы покрыто unit-тестами.
"""
from __future__ import annotations

import asyncio
import time
from dataclasses import dataclass

import httpx

COINGECKO_URL = "https://api.coingecko.com/api/v3/coins/markets"
COINLORE_URL = "https://api.coinlore.net/api/tickers/"

#: Состав таблицы: узнаваемые монеты, чтобы ответ влезал в одно сообщение.
COINGECKO_IDS = "bitcoin,ethereum,binancecoin,solana,ripple,cardano"
TOP_N = 6
CACHE_TTL_SECONDS = 60
REQUEST_TIMEOUT_SECONDS = 6.0

TABLE_HEADER = "Криптовалюта\tСтоимость (USD)\tИзменение\t% Изменение"


class CryptoUnavailable(RuntimeError):
    """Ни один источник курсов не ответил."""


@dataclass(frozen=True)
class CoinRate:
    name: str
    symbol: str
    price: float
    change_24h: float
    change_pct_24h: float


_cache: tuple[float, list[CoinRate]] | None = None
_lock = asyncio.Lock()


def clear_cache() -> None:
    """Сброс кэша (используется тестами)."""
    global _cache
    _cache = None


# ---------------------------------------------------------
# Форматирование
# ---------------------------------------------------------

def format_money(value: float) -> str:
    """104321.55 -> «104 321.55»; 0.184584 -> «0.184584»."""
    decimals = 2 if abs(value) >= 1 else 6
    text = f"{abs(value):,.{decimals}f}".replace(",", " ")
    if decimals == 6:
        text = text.rstrip("0").rstrip(".") or "0"
    return ("-" if value < 0 else "") + text


def format_signed(value: float, decimals: int = 2) -> str:
    """+1 234.56 / -56.78 / 0.00 — знак всегда виден."""
    body = f"{abs(value):,.{decimals}f}".replace(",", " ")
    if value > 0:
        return f"+{body}"
    if value < 0:
        return f"-{body}"
    return body


def format_percent(value: float) -> str:
    return f"{format_signed(value, 2)}%"


def format_table(rates: list[CoinRate]) -> str:
    """Таблица с колонками из шапки; разделитель — табуляция."""
    rows = [TABLE_HEADER]
    for rate in rates:
        rows.append(
            "\t".join(
                [
                    rate.name,
                    format_money(rate.price),
                    format_signed(rate.change_24h),
                    format_percent(rate.change_pct_24h),
                ]
            )
        )
    return "\n".join(rows)


# ---------------------------------------------------------
# Источники данных
# ---------------------------------------------------------

async def _fetch_coingecko(client: httpx.AsyncClient) -> list[CoinRate]:
    response = await client.get(
        COINGECKO_URL,
        params={
            "vs_currency": "usd",
            "ids": COINGECKO_IDS,
            "price_change_percentage": "24h",
            "per_page": TOP_N,
            "page": 1,
        },
    )
    response.raise_for_status()
    payload = response.json()

    rates: list[CoinRate] = []
    for item in payload[:TOP_N]:
        price = float(item.get("current_price") or 0.0)
        rates.append(
            CoinRate(
                name=str(item.get("name") or item.get("symbol") or "?"),
                symbol=str(item.get("symbol") or "").upper(),
                price=price,
                change_24h=float(item.get("price_change_24h") or 0.0),
                change_pct_24h=float(item.get("price_change_percentage_24h") or 0.0),
            )
        )
    return rates


async def _fetch_coinlore(client: httpx.AsyncClient) -> list[CoinRate]:
    response = await client.get(COINLORE_URL, params={"start": 0, "limit": TOP_N})
    response.raise_for_status()
    payload = response.json().get("data") or []

    rates: list[CoinRate] = []
    for item in payload[:TOP_N]:
        price = float(item.get("price_usd") or 0.0)
        pct = float(item.get("percent_change_24h") or 0.0)
        # Процент дан относительно вчерашней цены: prev = price / (1 + pct/100).
        change = price - price / (1 + pct / 100) if pct > -100 else 0.0
        rates.append(
            CoinRate(
                name=str(item.get("name") or item.get("symbol") or "?"),
                symbol=str(item.get("symbol") or "").upper(),
                price=price,
                change_24h=change,
                change_pct_24h=pct,
            )
        )
    return rates


async def fetch_rates() -> list[CoinRate]:
    """Пробует CoinGecko, затем CoinLore. Если оба недоступны — CryptoUnavailable."""
    errors: list[str] = []
    async with httpx.AsyncClient(timeout=REQUEST_TIMEOUT_SECONDS) as client:
        for fetch in (_fetch_coingecko, _fetch_coinlore):
            try:
                rates = await fetch(client)
            except Exception as exc:  # сеть, таймаут, 429, битый JSON — пробуем дальше
                errors.append(f"{fetch.__name__}: {exc}")
                continue
            if rates:
                return rates
            errors.append(f"{fetch.__name__}: пустой ответ")
    raise CryptoUnavailable("; ".join(errors) or "нет данных")


async def get_rates(force: bool = False) -> list[CoinRate]:
    """Курсы с кэшем на CACHE_TTL_SECONDS."""
    global _cache
    now = time.monotonic()
    if not force and _cache and now - _cache[0] < CACHE_TTL_SECONDS:
        return _cache[1]

    async with _lock:
        # Пока ждали блокировку, кэш мог обновиться другим запросом.
        now = time.monotonic()
        if not force and _cache and now - _cache[0] < CACHE_TTL_SECONDS:
            return _cache[1]
        rates = await fetch_rates()
        _cache = (now, rates)
        return rates


async def build_crypto_table(force: bool = False) -> str:
    return format_table(await get_rates(force=force))
