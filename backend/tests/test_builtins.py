"""Тесты встроенных шаблонов: форматирование, кэш и диспетчеризация.

Живые API не вызываются: проверяются чистые форматтеры на небольших выборках
и диспетчер с подменёнными загрузчиками.
"""
import pytest

from app.api import keyboard as kb
from app.services import builtins


@pytest.fixture(autouse=True)
def _clear_cache():
    builtins.clear_cache()
    yield
    builtins.clear_cache()


# ---------------------------------------------------------
# Форматтеры
# ---------------------------------------------------------

def test_format_fiat_shows_rate_and_delta():
    text = builtins.format_fiat(
        {
            "Date": "2026-11-07T11:30:00+03:00",
            "Valute": {
                "USD": {"Name": "Доллар США", "Value": 82.14, "Previous": 81.8},
                "EUR": {"Name": "Евро", "Value": 92.19, "Previous": 92.5},
            },
        }
    )
    assert "Курсы ЦБ РФ" in text
    assert "82,14 ₽  ▲ +0,34" in text
    assert "92,19 ₽  ▼ −0,31" in text


def test_format_fiat_without_rates_raises():
    with pytest.raises(builtins.BuiltinUnavailable):
        builtins.format_fiat({"Valute": {}})


def test_format_launch_renders_three_items():
    text = builtins.format_launch(
        {
            "results": [
                {
                    "name": "Falcon 9 Block 5 | Starlink",
                    "net": "2026-11-08T00:15:00Z",
                    "status": {"abbrev": "Go"},
                    "pad": {"name": "Cape Canaveral SLC-40"},
                    "mission": {"description": "Очередная партия спутников."},
                }
            ]
        }
    )
    assert "1. Falcon 9 Block 5 | Starlink" in text
    assert "08.11 03:15 МСК" in text  # UTC+3
    assert "Cape Canaveral SLC-40" in text


def test_format_launch_empty_schedule():
    assert "нет в расписании" in builtins.format_launch({"results": []})


def test_format_orbit_groups_people_and_iss():
    text = builtins.format_orbit(
        {
            "number": 3,
            "people": [
                {"name": "Alice", "location": "International Space Station"},
                {"name": "Bob", "location": "International Space Station"},
                {"name": "Li", "location": "Tiangong Space Station"},
            ],
        },
        {"latitude": 52.1, "longitude": 4.3, "altitude": 419.5, "velocity": 27580.2},
    )
    assert "Сейчас на орбите: 3" in text
    assert "International Space Station: 2" in text
    assert "• Li" in text
    assert "МКС: 52.1°, 4.3°" in text


def test_format_quake_lists_magnitude_place_and_depth():
    text = builtins.format_quake(
        {
            "features": [
                {
                    "properties": {"mag": 5.2, "place": "Южная Калифорния", "time": 1_760_000_000_000},
                    "geometry": {"coordinates": [-116.5, 33.1, 8.4]},
                }
            ]
        }
    )
    assert "M 5,2" in text
    assert "Южная Калифорния · глубина 8 км" in text


def test_format_games_hides_na_values():
    text = builtins.format_games(
        [
            {
                "title": "Game",
                "worth": "N/A",
                "platforms": "PC",
                "end_date": "N/A",
                "open_giveaway_url": "https://example.com/game",
            }
        ]
    )
    assert "Game — бесплатно" in text
    assert "бессрочно" in text
    assert "https://example.com/game" in text


def test_format_games_formats_end_date():
    text = builtins.format_games(
        [{"title": "Game", "worth": "29.99", "platforms": "Steam", "end_date": "2026-11-12 23:59:00"}]
    )
    assert "было 29,99 $" in text
    assert "до 12.11.2026" in text


def test_format_history_shows_year_and_text():
    text = builtins.format_history(
        {"selected": [{"year": 1917, "text": "Октябрьская революция"}]}
    )
    assert "1917 — Октябрьская революция" in text


def test_format_tech_numbers_and_links():
    text = builtins.format_tech(
        [{"id": 1, "title": "Story", "score": 523, "descendants": 210, "url": "https://example.com"}]
    )
    assert "1. Story" in text
    assert "523 баллов · 210 комментариев" in text
    # Ссылка идёт отдельной строкой, а не в одной строке с баллами.
    assert "\n   https://example.com" in text
    assert "210 комментариев · https://" not in text


def test_format_recipe_lists_ingredients():
    text = builtins.format_recipe(
        {
            "strMeal": "Beef pho",
            "strCategory": "Beef",
            "strArea": "Vietnamese",
            "strIngredient1": "Beef",
            "strMeasure1": "400 г",
            "strIngredient2": "Noodles",
            "strMeasure2": "200 г",
            "strInstructions": "Варим бульон.",
            "strYoutube": "https://youtube.com/watch?v=1",
        }
    )
    assert "🍳 Beef pho" in text
    assert "• 400 г Beef" in text
    assert "Видео: https://youtube.com/watch?v=1" in text


def test_format_cocktail_lists_ingredients():
    text = builtins.format_cocktail(
        {
            "strDrink": "Mojito",
            "strCategory": "Cocktail",
            "strGlass": "Highball glass",
            "strAlcoholic": "Alcoholic",
            "strIngredient1": "Rum",
            "strMeasure1": "2 oz",
            "strInstructions": "Смешать.",
        }
    )
    assert "🍸 Mojito" in text
    assert "• 2 oz Rum" in text


def test_format_country_aggregates_fields():
    row = {
        "name": {"value": "Япония"},
        "capitalLabel": {"value": "Токио"},
        "pop": {"value": "123802000"},
        "area": {"value": "377973.68"},
        "currencyLabel": {"value": "японская иена"},
        "code": {"value": "+81"},
        "coord": {"value": "Point(138 36)"},
        "flag": {"value": "http://example.com/flag.svg"},
    }
    text = builtins.format_country(row, ("Asia/Tokyo", "UTC+9"), ("Китай",))
    assert "🌍 Япония" in text
    assert "Население: 123 802 000" in text
    assert "Площадь: 377 973 км²" in text
    assert "Часовые пояса: Asia/Tokyo" in text
    assert "Границы: Китай" in text
    assert "Карта: https://maps.google.com/?q=36,138" in text


def test_format_country_empty_hint():
    assert "не найдена" in builtins.format_country_empty("zzz")


def test_format_holiday_lists_dates():
    text = builtins.format_holiday(
        [{"date": "2026-11-07", "localName": "День", "countryCode": "BY"}]
    )
    assert "2026-11-07 · День (BY)" in text


def test_format_ip_full_and_missing():
    text = builtins.format_ip(
        {
            "ip": "8.8.8.8",
            "success": True,
            "country": "United States",
            "city": "Mountain View",
            "connection": {"isp": "Google LLC", "asn": 15169},
            "timezone": {"id": "America/Los_Angeles", "utc": "-08:00"},
            "latitude": 37.4,
            "longitude": -122.1,
            "flag": {"emoji": "🇺🇸"},
        }
    )
    assert "🌐 8.8.8.8" in text
    assert "Google LLC (AS15169)" in text
    assert "🇺🇸" in text
    assert "https://maps.google.com/?q=37.4,-122.1" in text

    failed = builtins.format_ip({"ip": "1.1.1.1", "success": False, "message": "reserved range"})
    assert "IP не найден" in failed


# ---------------------------------------------------------
# Диспетчер и кэш
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_ip_without_argument_returns_hint(monkeypatch):
    async def boom(*args, **kwargs):  # сеть не должна вызываться
        raise AssertionError("сеть не нужна")

    monkeypatch.setattr(builtins, "_get_json", boom)
    text = await builtins.run("/ip", "")
    assert "Укажите IP" in text


@pytest.mark.asyncio
async def test_run_dispatches_and_caches(monkeypatch):
    calls = {"count": 0}

    async def fake_json(url, **kwargs):
        calls["count"] += 1
        return {
            "Date": "2026-11-07T11:30:00+03:00",
            "Valute": {"USD": {"Name": "Доллар США", "Value": 82.14, "Previous": 82.14}},
        }

    monkeypatch.setattr(builtins, "_get_json", fake_json)

    first = await builtins.run("/fiat")
    second = await builtins.run("/fiat")

    assert first == second
    assert calls["count"] == 1  # второй вызов обслужен кэшем


@pytest.mark.asyncio
async def test_unknown_command_raises():
    with pytest.raises(builtins.BuiltinUnavailable):
        await builtins.run("/nope")


def test_template_endpoint_lists_new_builtins():
    expected = {"/crypto", "/fiat", "/launch", "/orbit", "/quake", "/games",
                "/history", "/tech", "/recipe", "/cocktail", "/country",
                "/holiday", "/ip"}
    assert expected == set(kb.BUILTIN_TEMPLATE_COMMANDS)
