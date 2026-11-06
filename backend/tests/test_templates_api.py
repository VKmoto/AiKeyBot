"""Тесты шаблонов клавиатуры: форматирование курсов, источники данных и эндпоинт /template."""
import httpx
import pytest
from httpx import ASGITransport, AsyncClient

from app.api import keyboard as kb
from app.core.ai import ai_router
from app.core.config import settings
from app.main import app
from app.services import crypto


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _testing(monkeypatch) -> None:
    monkeypatch.setattr(settings, "APP_ENV", "testing")


# ---------------------------------------------------------
# Форматирование таблицы
# ---------------------------------------------------------

def test_format_money_uses_space_thousands_and_compact_small_prices():
    assert crypto.format_money(104321.556) == "104 321.56"
    assert crypto.format_money(0.184584) == "0.184584"
    assert crypto.format_money(1.2) == "1.20"
    assert crypto.format_money(-5.5) == "-5.50"


def test_format_signed_always_shows_sign():
    assert crypto.format_signed(1234.5) == "+1 234.50"
    assert crypto.format_signed(-56.781) == "-56.78"
    assert crypto.format_signed(0) == "0.00"
    assert crypto.format_percent(-5.39824) == "-5.40%"
    assert crypto.format_percent(2) == "+2.00%"


def test_format_table_has_required_header_and_columns():
    rates = [
        crypto.CoinRate("Bitcoin", "BTC", 76000.0, -4330.99, -5.39824),
        crypto.CoinRate("Ethereum", "ETH", 2235.26, -179.27, -7.43978),
    ]

    table = crypto.format_table(rates)
    lines = table.split("\n")

    assert lines[0] == "Криптовалюта\tСтоимость (USD)\tИзменение\t% Изменение"
    assert lines[1] == "Bitcoin\t76 000.00\t-4 330.99\t-5.40%"
    assert lines[2] == "Ethereum\t2 235.26\t-179.27\t-7.44%"
    # Табуляция как разделитель: ровно 4 колонки в каждой строке.
    assert all(len(line.split("\t")) == 4 for line in lines)


# ---------------------------------------------------------
# Источники данных
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_coingecko_payload_is_parsed():
    def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.params["ids"] == crypto.COINGECKO_IDS
        return httpx.Response(
            200,
            json=[
                {
                    "name": "Bitcoin",
                    "symbol": "btc",
                    "current_price": 76000,
                    "price_change_24h": -4330.99,
                    "price_change_percentage_24h": -5.39824,
                }
            ],
        )

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        rates = await crypto._fetch_coingecko(client)

    assert len(rates) == 1
    assert rates[0].name == "Bitcoin"
    assert rates[0].price == 76000
    assert rates[0].change_24h == pytest.approx(-4330.99)
    assert rates[0].change_pct_24h == pytest.approx(-5.39824)


@pytest.mark.asyncio
async def test_coinlore_fallback_computes_absolute_change():
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={
                "data": [
                    {
                        "name": "Bitcoin",
                        "symbol": "BTC",
                        "price_usd": "76090.30",
                        "percent_change_24h": "-5.30",
                    }
                ]
            },
        )

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        rates = await crypto._fetch_coinlore(client)

    assert rates[0].price == pytest.approx(76090.30)
    # prev = price / (1 - 5.30/100); change = price - prev
    assert rates[0].change_24h == pytest.approx(76090.30 - 76090.30 / 0.947, rel=1e-6)
    assert rates[0].change_pct_24h == pytest.approx(-5.30)


@pytest.mark.asyncio
async def test_rates_are_cached_for_a_minute(monkeypatch):
    crypto.clear_cache()
    calls = {"n": 0}

    async def fake_fetch() -> list[crypto.CoinRate]:
        calls["n"] += 1
        return [crypto.CoinRate("Bitcoin", "BTC", 76000.0, -4330.99, -5.39824)]

    monkeypatch.setattr(crypto, "fetch_rates", fake_fetch)

    await crypto.get_rates()
    await crypto.get_rates()
    assert calls["n"] == 1

    await crypto.get_rates(force=True)
    assert calls["n"] == 2

    crypto.clear_cache()


# ---------------------------------------------------------
# Эндпоинт /keyboard/template
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_crypto_command_is_served_without_llm(monkeypatch):
    _testing(monkeypatch)

    async def fake_table(force: bool = False) -> str:
        return "Криптовалюта\tСтоимость (USD)\tИзменение\t% Изменение\nBitcoin\t76 000.00\t-4 330.99\t-5.40%"

    async def boom(*args, **kwargs):
        raise AssertionError("LLM не должна вызываться для /crypto")

    monkeypatch.setattr(kb.crypto, "build_crypto_table", fake_table)
    monkeypatch.setattr(ai_router, "complete", boom)

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/template", json={"command": "/crypto", "is_prompt": False}
        )

    assert response.status_code == 200
    body = response.json()
    assert body["source"] == "builtin"
    assert body["text"].startswith("Криптовалюта\tСтоимость (USD)\tИзменение\t% Изменение")


@pytest.mark.asyncio
async def test_crypto_failure_returns_502(monkeypatch):
    _testing(monkeypatch)

    async def unavailable(force: bool = False) -> str:
        raise kb.crypto.CryptoUnavailable("timeout")

    monkeypatch.setattr(kb.crypto, "build_crypto_table", unavailable)

    async with _client() as client:
        response = await client.post("/api/v1/keyboard/template", json={"command": "/crypto"})

    assert response.status_code == 502
    assert "криптовалют" in response.json()["detail"]


@pytest.mark.asyncio
async def test_prompt_template_returns_ai_answer(monkeypatch):
    _testing(monkeypatch)
    captured = {}

    async def fake_complete(*args, **kwargs):
        captured["prompt"] = kwargs.get("prompt")
        return "  Ответ нейросети  "

    monkeypatch.setattr(ai_router, "complete", fake_complete)

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/template",
            json={
                "command": "/followup",
                "prompt": "Напиши короткое напоминание клиенту о встрече",
                "is_prompt": True,
            },
        )

    assert response.status_code == 200
    body = response.json()
    assert body["source"] == "ai"
    assert body["text"] == "Ответ нейросети"
    assert captured["prompt"] == "Напиши короткое напоминание клиенту о встрече"


@pytest.mark.asyncio
async def test_plain_template_is_rejected_with_explanation(monkeypatch):
    """Тексты-заменители остаются в клавиатуре — на сервер они не ходят."""
    _testing(monkeypatch)

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/template",
            json={"command": "/hello", "prompt": "Привет!", "is_prompt": False},
        )

    assert response.status_code == 400
    assert "локально" in response.json()["detail"]


@pytest.mark.asyncio
async def test_empty_prompt_is_rejected(monkeypatch):
    _testing(monkeypatch)

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/template",
            json={"command": "/followup", "prompt": "   ", "is_prompt": True},
        )

    assert response.status_code == 400


@pytest.mark.asyncio
async def test_prompt_template_requires_pro_beyond_testing(monkeypatch):
    monkeypatch.setattr(settings, "APP_ENV", "production")
    monkeypatch.setattr(settings, "SECRET_KEY", "secret-key")
    monkeypatch.setattr(settings, "MASTER_DEV_KEY", "master-key")
    monkeypatch.setattr(settings, "RATE_LIMIT_ENABLED", False)
    kb.clear_auth_caches()

    async with _client() as client:
        response = await client.post(
            "/api/v1/keyboard/template",
            headers={"X-API-Key": "secret-key"},
            json={"command": "/followup", "prompt": "Напиши напоминание", "is_prompt": True},
        )

    assert response.status_code == 403
