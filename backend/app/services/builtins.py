"""Встроенные шаблоны: фактурные данные из открытых API без ключей и без LLM.

Каждая команда — один GET-запрос (или 2–3) к публичному API, который отдаёт
данные без авторизации, плюс компактное форматирование в текст сообщения.
Ответы кэшируются: публичные API не любят частые запросы, а шаблон могут
нажимать подряд.

Модуль не зависит от FastAPI и БД: форматирование покрыто unit-тестами.
"""
from __future__ import annotations

import asyncio
import html
import time
import urllib.parse
from datetime import datetime, timedelta, timezone
from typing import Any, Awaitable, Callable

import httpx

USER_AGENT = "AiKeyBot/1.0 (+https://aikeybot.ru)"
REQUEST_TIMEOUT_SECONDS = 8.0
#: Потолок текста: в Telegram сообщение до 4096 символов, оставляем запас.
TEXT_LIMIT = 3800

#: Москва живёт по фиксированному UTC+3 (перехода на летнее время нет с 2014 года).
MSK = timezone(timedelta(hours=3))

#: Сколько элементов показываем. Часть API отдаёт данные постранично — лимит
#: запроса совпадает с лимитом вывода, чтобы не тянуть лишнее.
LAUNCH_LIMIT = 5
QUAKE_LIMIT = 8
GAMES_LIMIT = 15
HISTORY_LIMIT = 10
TECH_LIMIT = 15
HOLIDAY_LIMIT = 12

#: Порядок важен: так команды показываются в списке шаблонов.
BUILTIN_COMMANDS: tuple[str, ...] = (
    "/crypto",
    "/fiat",
    "/launch",
    "/orbit",
    "/quake",
    "/games",
    "/history",
    "/tech",
    "/recipe",
    "/cocktail",
    "/country",
    "/holiday",
    "/ip",
)


class BuiltinUnavailable(RuntimeError):
    """Источник данных не ответил или вернул неожиданный формат."""


_cache: dict[str, tuple[float, str]] = {}


def clear_cache() -> None:
    """Сброс кэша (используется тестами)."""
    _cache.clear()


# ---------------------------------------------------------
# Инфраструктура: HTTP + TTL-кэш
# ---------------------------------------------------------

def _client(timeout: float = REQUEST_TIMEOUT_SECONDS) -> httpx.AsyncClient:
    return httpx.AsyncClient(timeout=timeout)


async def _get_json(
    url: str,
    *,
    headers: dict[str, str] | None = None,
    timeout: float = REQUEST_TIMEOUT_SECONDS,
    client: httpx.AsyncClient | None = None,
) -> Any:
    request_headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        request_headers.update(headers)

    async def fetch(http: httpx.AsyncClient) -> Any:
        response = await http.get(url, headers=request_headers)
        response.raise_for_status()
        return response.json()

    try:
        if client is not None:
            return await fetch(client)
        async with _client(timeout) as http:
            return await fetch(http)
    except httpx.HTTPStatusError as exc:
        raise BuiltinUnavailable(
            f"{url.split('/')[2]}: HTTP {exc.response.status_code}"
        ) from exc
    except httpx.HTTPError as exc:
        raise BuiltinUnavailable(f"{url.split('/')[2]}: {type(exc).__name__}") from exc
    except ValueError as exc:
        raise BuiltinUnavailable(f"{url.split('/')[2]}: ответ не JSON") from exc


async def _cached(key: str, ttl_seconds: int, build: Callable[[], Awaitable[str]]) -> str:
    now = time.monotonic()
    hit = _cache.get(key)
    if hit is not None and now - hit[0] < ttl_seconds:
        return hit[1]
    text = await build()
    _cache[key] = (now, text)
    return text


# ---------------------------------------------------------
# Мелкие форматтеры
# ---------------------------------------------------------

def _int(value: Any) -> str:
    try:
        return f"{int(float(value)):,}".replace(",", " ")
    except (TypeError, ValueError):
        return "—"


def _num(value: Any, decimals: int = 2) -> str:
    try:
        return f"{float(value):,.{decimals}f}".replace(",", " ").replace(".", ",")
    except (TypeError, ValueError):
        return "—"


def _clip(value: Any, limit: int) -> str:
    text = " ".join(str(value or "").split())
    if len(text) <= limit:
        return text
    return text[: limit - 1].rstrip() + "…"


def _date(value: Any) -> str:
    try:
        return datetime.fromisoformat(str(value).replace("Z", "+00:00")).astimezone(MSK).strftime("%d.%m %H:%M")
    except ValueError:
        return "—"


def _limit_text(text: str) -> str:
    if len(text) <= TEXT_LIMIT:
        return text
    return text[: TEXT_LIMIT - 1].rstrip() + "…"


# ---------------------------------------------------------
# 1. /fiat — курсы ЦБ РФ с изменением за день
# ---------------------------------------------------------

FIAT_CODES = ("USD", "EUR", "CNY", "GBP", "JPY")
CBR_URL = "https://www.cbr-xml-daily.ru/daily_json.js"


def format_fiat(data: dict[str, Any]) -> str:
    rates = data.get("Valute") or {}
    lines = ["💱 Курсы ЦБ РФ" + (f" · {_date(data.get('Date'))}" if data.get("Date") else "")]
    for code in FIAT_CODES:
        item = rates.get(code)
        if not item:
            continue
        value = item.get("Value")
        previous = item.get("Previous")
        delta = None
        try:
            delta = float(value) - float(previous)
        except (TypeError, ValueError):
            pass
        arrow = ""
        if delta is not None and abs(delta) >= 0.005:
            arrow = ("  ▲ +" if delta > 0 else "  ▼ −") + _num(abs(delta))
        name = _clip(item.get("Name"), 26)
        lines.append(f"{name}\t{_num(value)} ₽{arrow}")
    if len(lines) == 1:
        raise BuiltinUnavailable("В ответе ЦБ нет курсов валют")
    return _limit_text("\n".join(lines))


async def build_fiat() -> str:
    return format_fiat(await _get_json(CBR_URL))


# ---------------------------------------------------------
# 2. /launch — ближайшие запуски ракет (Launch Library 2)
# ---------------------------------------------------------

LAUNCH_URL = "https://ll.thespacedevs.com/2.2.0/launch/upcoming/?limit={limit}"


def format_launch(data: dict[str, Any]) -> str:
    results = data.get("results") or []
    if not results:
        return "🚀 Ближайших запусков нет в расписании."
    lines = ["🚀 Ближайшие запуски (МСК)"]
    for index, item in enumerate(results[:LAUNCH_LIMIT], start=1):
        name = _clip(item.get("name"), 60)
        status = _clip((item.get("status") or {}).get("abbrev") or (item.get("status") or {}).get("name"), 24)
        pad = _clip((item.get("pad") or {}).get("name"), 32)
        mission = _clip((item.get("mission") or {}).get("description"), 110)
        lines.append(f"{index}. {name}")
        when = _date(item.get("net"))
        lines.append(f"   {when} МСК" + (f" · {status}" if status and status != "—" else ""))
        if pad:
            lines.append(f"   {pad}")
        if mission:
            lines.append(f"   {mission}")
    return _limit_text("\n".join(lines))


async def build_launch() -> str:
    return format_launch(await _get_json(LAUNCH_URL.format(limit=LAUNCH_LIMIT)))


# ---------------------------------------------------------
# 3. /orbit — кто на орбите + положение МКС
# ---------------------------------------------------------

PEOPLE_URL = "https://www.howmanypeopleareinspacerightnow.com/peopleinspace.json"
ISS_URL = "https://api.wheretheiss.at/v1/satellites/25544"


def format_orbit(people_payload: dict[str, Any], iss: dict[str, Any]) -> str:
    people = people_payload.get("people") or []
    count = people_payload.get("number") or len(people)
    stations: dict[str, list[str]] = {}
    for person in people:
        station = _clip(person.get("location") or "Орбита", 28)
        stations.setdefault(station, []).append(_clip(person.get("name"), 26))

    lines = [f"🛰 Сейчас на орбите: {count}"]
    for station, names in stations.items():
        lines.append(f"{station}: {len(names)}")
        lines.extend(f"• {name}" for name in names)

    try:
        lat = float(iss.get("latitude"))
        lon = float(iss.get("longitude"))
        altitude = _num(iss.get("altitude"), 0)
        velocity = _num(iss.get("velocity"), 0)
        lines.append("")
        lines.append(f"МКС: {lat:.1f}°, {lon:.1f}° · {altitude} км · {velocity} км/ч")
        lines.append(f"Карта: https://maps.google.com/?q={lat:.3f},{lon:.3f}")
    except (TypeError, ValueError):
        pass
    return _limit_text("\n".join(lines))


async def build_orbit() -> str:
    async with _client() as client:
        people, iss = await asyncio.gather(
            _get_json(PEOPLE_URL, client=client),
            _get_json(ISS_URL, client=client),
            return_exceptions=True,
        )
    if isinstance(people, BaseException):
        raise BuiltinUnavailable("Список людей на орбите недоступен")
    return format_orbit(people, iss if isinstance(iss, dict) else {})


# ---------------------------------------------------------
# 4. /quake — землетрясения за сутки (USGS)
# ---------------------------------------------------------

QUAKE_URL = (
    "https://earthquake.usgs.gov/fdsnws/event/1/query"
    "?format=geojson&minmagnitude=4.5&limit={limit}&orderby=time"
)


def format_quake(data: dict[str, Any]) -> str:
    features = data.get("features") or []
    if not features:
        return "🌍 За последние сутки ощутимых землетрясений (M ≥ 4.5) нет."
    lines = [f"🌍 Землетрясения за сутки (M ≥ 4.5): {len(features)}"]
    for feature in features[:QUAKE_LIMIT]:
        props = feature.get("properties") or {}
        geometry = (feature.get("geometry") or {}).get("coordinates") or []
        depth = _num(geometry[2], 0) if len(geometry) > 2 else "—"
        lines.append(f"• M {_num(props.get('mag'), 1)} · {_date_ms(props.get('time'))}")
        lines.append(f"  {_clip(props.get('place'), 70)} · глубина {depth} км")
    return _limit_text("\n".join(lines))


def _date_ms(timestamp_ms: Any) -> str:
    try:
        return datetime.fromtimestamp(float(timestamp_ms) / 1000, tz=MSK).strftime("%d.%m %H:%M")
    except (TypeError, ValueError, OSError):
        return "—"


async def build_quake() -> str:
    return format_quake(await _get_json(QUAKE_URL.format(limit=QUAKE_LIMIT)))


# ---------------------------------------------------------
# 5. /games — бесплатные раздачи игр (GamerPower)
# ---------------------------------------------------------

GAMES_URL = "https://www.gamerpower.com/api/giveaways?type=game"


def format_games(items: list[dict[str, Any]]) -> str:
    if not items:
        return "🎮 Активных раздач игр сейчас нет."
    shown = min(len(items), GAMES_LIMIT)
    header = (
        f"🎮 Бесплатные раздачи: {shown} из {len(items)}"
        if len(items) > shown
        else f"🎮 Бесплатные раздачи: {shown}"
    )
    lines = [header]
    for item in items[:GAMES_LIMIT]:
        title = _clip(item.get("title"), 64)
        raw_worth = item.get("worth")
        try:
            worth = f"было {_num(float(raw_worth), 2)} $"
        except (TypeError, ValueError):
            worth = "бесплатно"
        platforms = _clip(item.get("platforms"), 20)
        raw_end = str(item.get("end_date") or "")
        if raw_end.upper().startswith("N/A"):
            end = "бессрочно"
        else:
            end = raw_end[:10]
            parts = end.split("-")
            end = f"до {parts[2]}.{parts[1]}.{parts[0]}" if len(parts) == 3 else _clip(raw_end, 18)
        details = " · ".join(part for part in (end, platforms) if part and part != "—")
        lines.append(f"• {title} — {worth} · {details}")
        link = item.get("open_giveaway_url")
        if link:
            lines.append(f"  {link}")
    return _limit_text("\n".join(lines))


async def build_games() -> str:
    data = await _get_json(GAMES_URL)
    if not isinstance(data, list):
        raise BuiltinUnavailable("GamerPower вернул не список")
    return format_games(data)


# ---------------------------------------------------------
# 6. /history — этот день в истории (Wikimedia, русский язык)
# ---------------------------------------------------------

def history_url() -> str:
    now = datetime.now(MSK)
    return f"https://api.wikimedia.org/feed/v1/wikipedia/ru/onthisday/selected/{now:%m}/{now:%d}"


def format_history(data: dict[str, Any]) -> str:
    events = data.get("selected") or []
    if not events:
        return "📜 На сегодня событий не нашлось."
    day = datetime.now(MSK).strftime("%d.%m")
    lines = [f"📜 {day}: этот день в истории"]
    for event in events[:HISTORY_LIMIT]:
        year = event.get("year") or "—"
        text = _clip(html.unescape(event.get("text") or ""), 150)
        lines.append(f"• {year} — {text}")
    return _limit_text("\n".join(lines))


async def build_history() -> str:
    return format_history(await _get_json(history_url()))


# ---------------------------------------------------------
# 7. /tech — топ Hacker News
# ---------------------------------------------------------

HN_TOP_URL = "https://hacker-news.firebaseio.com/v0/topstories.json"
HN_ITEM_URL = "https://hacker-news.firebaseio.com/v0/item/{id}.json"


def format_tech(items: list[dict[str, Any]]) -> str:
    items = [item for item in items if item.get("title")]
    if not items:
        raise BuiltinUnavailable("Hacker News вернул пустой список")
    lines = ["💻 Топ Hacker News"]
    for index, item in enumerate(items[:TECH_LIMIT], start=1):
        title = _clip(item.get("title"), 90)
        score = item.get("score") or 0
        comments = item.get("descendants") or 0
        link = item.get("url") or f"https://news.ycombinator.com/item?id={item.get('id')}"
        # Ссылка — отдельной строкой: по ней переходят, её должно быть видно.
        # Пустая строка между новостями, чтобы список не сливался в полотно.
        if index > 1:
            lines.append("")
        lines.append(f"{index}. {title}")
        lines.append(f"   {score} баллов · {comments} комментариев")
        lines.append(f"   {link}")
    return _limit_text("\n".join(lines))


async def build_tech() -> str:
    async with _client() as client:
        ids = await _get_json(HN_TOP_URL, client=client)
        if not isinstance(ids, list) or not ids:
            raise BuiltinUnavailable("Hacker News не отдал список")
        items = await asyncio.gather(
            *[
                _get_json(HN_ITEM_URL.format(id=story_id), client=client)
                for story_id in ids[:TECH_LIMIT]
            ],
            return_exceptions=True,
        )
    return format_tech([item for item in items if isinstance(item, dict)])


# ---------------------------------------------------------
# 8. /recipe — случайный рецепт (TheMealDB)
# ---------------------------------------------------------

MEAL_URL = "https://www.themealdb.com/api/json/v1/1/random.php"


def _ingredients(item: dict[str, Any], name_key: str, measure_key: str) -> list[str]:
    result = []
    for index in range(1, 21):
        name = (item.get(f"{name_key}{index}") or "").strip()
        measure = (item.get(f"{measure_key}{index}") or "").strip()
        if name:
            result.append(f"{measure} {name}".strip())
    return result


def format_recipe(item: dict[str, Any]) -> str:
    name = _clip(item.get("strMeal"), 60)
    category = _clip(item.get("strCategory"), 24)
    area = _clip(item.get("strArea"), 24)
    lines = [f"🍳 {name}", f"{category} · {area}"]
    ingredients = _ingredients(item, "strIngredient", "strMeasure")
    if ingredients:
        lines.append("Ингредиенты:")
        lines.extend(f"• {_clip(value, 48)}" for value in ingredients[:10])
    instructions = _clip(item.get("strInstructions"), 500)
    if instructions:
        lines.append("Готовим:")
        lines.append(instructions)
    if item.get("strYoutube"):
        lines.append(f"Видео: {item['strYoutube']}")
    return _limit_text("\n".join(lines))


async def build_recipe() -> str:
    data = await _get_json(MEAL_URL)
    meals = data.get("meals") or []
    if not meals:
        raise BuiltinUnavailable("TheMealDB не вернул рецепт")
    return format_recipe(meals[0])


# ---------------------------------------------------------
# 9. /cocktail — случайный коктейль (TheCocktailDB)
# ---------------------------------------------------------

COCKTAIL_URL = "https://www.thecocktaildb.com/api/json/v1/1/random.php"


def format_cocktail(item: dict[str, Any]) -> str:
    name = _clip(item.get("strDrink"), 44)
    lines = [f"🍸 {name}", f"{_clip(item.get('strCategory'), 24)} · {_clip(item.get('strGlass'), 24)}"]
    if item.get("strAlcoholic"):
        lines.append(_clip(item.get("strAlcoholic"), 24))
    ingredients = _ingredients(item, "strIngredient", "strMeasure")
    if ingredients:
        lines.append("Состав:")
        lines.extend(f"• {_clip(value, 44)}" for value in ingredients[:10])
    instructions = _clip(item.get("strInstructions"), 400)
    if instructions:
        lines.append(instructions)
    return _limit_text("\n".join(lines))


async def build_cocktail() -> str:
    data = await _get_json(COCKTAIL_URL)
    drinks = data.get("drinks") or []
    if not drinks:
        raise BuiltinUnavailable("TheCocktailDB не вернул рецепт")
    return format_cocktail(drinks[0])


# ---------------------------------------------------------
# 10. /country [название] — досье на страну (Wikidata, без ключа)
# ---------------------------------------------------------

RANDOM_COUNTRIES = (
    "Япония", "Исландия", "Португалия", "Канада", "Бразилия", "Кения",
    "Индия", "Испания", "Марокко", "Австралия", "Норвегия", "Перу",
)

COUNTRY_QUERY = """
SELECT ?name ?capitalLabel ?pop ?area ?flag ?currencyLabel ?code ?coord ?tzLabel ?borderLabel
WHERE {
  VALUES ?label { "%NAME%"@ru "%NAME%"@en "%CAP%"@ru "%CAP%"@en }
  ?country rdfs:label ?label .
  ?country wdt:P31 ?type .
  VALUES ?type { wd:Q6256 wd:Q3624078 }
  OPTIONAL { ?country wdt:P36 ?capital }
  OPTIONAL { ?country wdt:P1082 ?pop }
  OPTIONAL { ?country wdt:P2046 ?area }
  OPTIONAL { ?country wdt:P41 ?flag }
  OPTIONAL { ?country wdt:P38 ?currency }
  OPTIONAL { ?country wdt:P474 ?code }
  OPTIONAL { ?country wdt:P625 ?coord }
  OPTIONAL { ?country wdt:P421 ?tz . ?tz rdfs:label ?tzLabel . FILTER(LANG(?tzLabel) = "ru") }
  OPTIONAL { ?country wdt:P47 ?border . ?border rdfs:label ?borderLabel . FILTER(LANG(?borderLabel) = "ru") }
  BIND(STR(?label) AS ?name)
  SERVICE wikibase:label { bd:serviceParam wikibase:language "ru,en". }
}
LIMIT 60
"""


def country_url(name: str) -> str:
    query = (
        COUNTRY_QUERY
        .replace("%CAP%", name.capitalize())
        .replace("%NAME%", name.replace('"', "").strip()[:40])
    )
    return "https://query.wikidata.org/sparql?format=json&query=" + urllib.parse.quote(query)


def _sparql_value(row: dict[str, Any], key: str) -> str | None:
    item = row.get(key)
    return item.get("value") if isinstance(item, dict) else None


def format_country(
    row: dict[str, Any],
    timezones: tuple[str, ...] = (),
    borders: tuple[str, ...] = (),
) -> str:
    name = _sparql_value(row, "name") or "Страна"
    lines = [f"🌍 {name}"]
    if _sparql_value(row, "capitalLabel"):
        lines.append(f"Столица: {_sparql_value(row, 'capitalLabel')}")
    if _sparql_value(row, "pop"):
        lines.append(f"Население: {_int(_sparql_value(row, 'pop'))}")
    if _sparql_value(row, "area"):
        lines.append(f"Площадь: {_int(_sparql_value(row, 'area'))} км²")
    if _sparql_value(row, "currencyLabel"):
        lines.append(f"Валюта: {_sparql_value(row, 'currencyLabel')}")
    if _sparql_value(row, "code"):
        lines.append(f"Телефонный код: {_sparql_value(row, 'code')}")
    if timezones:
        # Wikidata отдаёт и IANA-имя, и текстовые синонимы — оставляем короткий список.
        short = sorted(timezones, key=lambda value: ("/" not in value, len(value)))[:2]
        lines.append("Часовые пояса: " + ", ".join(short))
    lines.append("Границы: " + (", ".join(borders) if borders else "нет"))
    coord = _sparql_value(row, "coord")
    if coord:
        parts = coord.replace("Point(", "").replace(")", "").split()
        if len(parts) == 2:
            lon, lat = parts
            lines.append(f"Карта: https://maps.google.com/?q={lat},{lon}")
    if _sparql_value(row, "flag"):
        lines.append(f"Флаг: {_sparql_value(row, 'flag')}")
    return _limit_text("\n".join(lines))


def format_country_empty(name: str) -> str:
    return (
        f"Страна «{name}» не найдена.\n"
        "Попробуйте по-русски или по-английски: /country Япония или /country Japan."
    )


async def build_country(argument: str) -> str:
    name = argument.strip() or RANDOM_COUNTRIES[int(time.time()) % len(RANDOM_COUNTRIES)]
    data = await _get_json(
        country_url(name),
        headers={"Accept": "application/sparql-results+json"},
        timeout=25.0,
    )
    rows = ((data or {}).get("results") or {}).get("bindings") or []
    if not rows:
        return format_country_empty(name)
    timezones = tuple(sorted({v for row in rows if (v := _sparql_value(row, "tzLabel"))}))
    borders = tuple(sorted({v for row in rows if (v := _sparql_value(row, "borderLabel"))}))
    return format_country(rows[0], timezones, borders)


def country_handler(argument: str) -> Awaitable[str]:
    """Страну кэшируем по названию надолго: данные меняются редко."""
    key = "/country:" + (argument.strip().lower() or "random")
    ttl = 12 * 3600 if argument.strip() else 300
    return _cached(key, ttl, lambda: build_country(argument))


# ---------------------------------------------------------
# 11. /holiday — ближайшие праздники в мире (Nager.Date)
# ---------------------------------------------------------

HOLIDAY_URL = "https://date.nager.at/api/v3/NextPublicHolidaysWorldwide"


def format_holiday(items: list[dict[str, Any]]) -> str:
    if not items:
        return "🎉 Ближайших государственных праздников не нашлось."
    lines = ["🎉 Ближайшие праздники в мире"]
    for item in items[:HOLIDAY_LIMIT]:
        local = _clip(item.get("localName"), 42)
        country = (item.get("countryCode") or "").upper() or "—"
        date = _clip(item.get("date"), 10)
        lines.append(f"• {date} · {local} ({country})")
    return _limit_text("\n".join(lines))


async def build_holiday() -> str:
    data = await _get_json(HOLIDAY_URL)
    if not isinstance(data, list):
        raise BuiltinUnavailable("Nager.Date вернул не список")
    return format_holiday(data)


# ---------------------------------------------------------
# 12. /ip <адрес> — справка по IP (ipwho.is)
# ---------------------------------------------------------

IP_URL = "https://ipwho.is/{ip}"
IP_ARGUMENT_HINT = "Укажите IP-адрес: /ip 8.8.8.8"


def format_ip(data: dict[str, Any]) -> str:
    if not data.get("success", True):
        return f"IP не найден: {_clip(data.get('message'), 80)}"
    flag = ((data.get("flag") or {}).get("emoji") or "").strip()
    country = _clip(data.get("country"), 30)
    lines = [f"🌐 {data.get('ip')}"]
    lines.append(f"Страна: {country} {flag}".strip())
    if data.get("city"):
        lines.append(f"Город: {_clip(data.get('city'), 40)}")
    if data.get("region"):
        lines.append(f"Регион: {_clip(data.get('region'), 40)}")
    if data.get("connection"):
        connection = data["connection"]
        provider = _clip(connection.get("isp") or connection.get("org"), 50)
        asn = connection.get("asn")
        lines.append(f"Провайдер: {provider}" + (f" (AS{asn})" if asn else ""))
    if data.get("timezone"):
        tz = data["timezone"]
        offset = tz.get("utc")
        lines.append("Часовой пояс: " + _clip(tz.get("id"), 40) + (f" (UTC{offset})" if offset else ""))
    if data.get("latitude") is not None and data.get("longitude") is not None:
        lines.append(f"Координаты: {_num(data['latitude'])}, {_num(data['longitude'])}")
        lines.append(f"Карта: https://maps.google.com/?q={data['latitude']},{data['longitude']}")
    return _limit_text("\n".join(lines))


async def build_ip(argument: str) -> str:
    address = argument.strip()
    if not address:
        return IP_ARGUMENT_HINT
    data = await _get_json(IP_URL.format(ip=urllib.parse.quote(address, safe="")))
    if not isinstance(data, dict):
        raise BuiltinUnavailable("ipwho.is вернул не объект")
    return format_ip(data)


# ---------------------------------------------------------
# 13. Реестр и запуск
# ---------------------------------------------------------

_HANDLERS: dict[str, Callable[[str], Awaitable[str]]] = {
    "/fiat": lambda _arg: _cached("/fiat", 3600, build_fiat),
    "/launch": lambda _arg: _cached("/launch", 900, build_launch),
    "/orbit": lambda _arg: _cached("/orbit", 120, build_orbit),
    "/quake": lambda _arg: _cached("/quake", 600, build_quake),
    "/games": lambda _arg: _cached("/games", 1800, build_games),
    "/history": lambda _arg: _cached("/history", 6 * 3600, build_history),
    "/tech": lambda _arg: _cached("/tech", 600, build_tech),
    "/recipe": lambda _arg: build_recipe(),
    "/cocktail": lambda _arg: build_cocktail(),
    "/country": country_handler,
    "/holiday": lambda _arg: _cached("/holiday", 6 * 3600, build_holiday),
    "/ip": build_ip,
}

#: Команды, которые обрабатывает модуль (без /crypto — он в crypto.py).
COMMANDS = frozenset(_HANDLERS)


async def run(command: str, argument: str = "") -> str:
    """Выполняет встроенную команду и возвращает готовый текст сообщения."""
    handler = _HANDLERS.get(command)
    if handler is None:
        raise BuiltinUnavailable(f"Неизвестная встроенная команда: {command}")
    return await handler(argument.strip())
