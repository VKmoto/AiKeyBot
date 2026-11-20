"""Страница продукта, инструкция и раздача APK с нашего сервера."""
from __future__ import annotations

import html
import logging
import re
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import FileResponse, HTMLResponse, PlainTextResponse, RedirectResponse, Response

from app.api import security
from app.core.config import settings
from app.services import app_release, geo, landing, markdown_lite

logger = logging.getLogger("aikeybot.site")

#: Страницы сайта (без префикса /api).
router = APIRouter(tags=["Site"])

#: AI-агенты, которым удобнее Markdown, чем HTML. Поисковые боты (Googlebot,
#: Bingbot, YandexBot) сюда не входят — им отдаём обычный HTML для индексации.
_AI_USER_AGENT = re.compile(
    r"(gptbot|chatgpt-user|oai-searchbot|perplexitybot|perplexity-user|"
    r"claudebot|claude-web|claude-user|claude-searchbot|anthropic-ai|"
    r"ccbot|bytespider|amazonbot|applebot-extended|meta-externalagent|"
    r"cohere-ai|youbot)",
    re.IGNORECASE,
)


def _site_url() -> str:
    return (settings.SITE_URL or "https://aikeybot.ru").rstrip("/")


def _canonical(path: str) -> str:
    return _site_url() + path


def _cached_version() -> str | None:
    release = app_release.cached_release()
    return release.version if release is not None else None


def _wants_markdown(request: Request) -> bool:
    accept = request.headers.get("accept", "").lower()
    user_agent = request.headers.get("user-agent", "")
    return "text/markdown" in accept or bool(_AI_USER_AGENT.search(user_agent))


def _bot_headers() -> dict[str, str]:
    return {
        "Vary": "Accept, User-Agent",
        "Link": '</bots.md>; rel="alternate"; type="text/markdown", </llms.txt>; rel="alternate"; type="text/plain"',
        "X-Robots-Tag": "all",
    }


def guide_path() -> Path | None:
    """Ищем USER_GUIDE.md: настройка, путь в контейнере, корень репозитория."""
    candidates: list[Path] = []
    if settings.GUIDE_PATH.strip():
        candidates.append(Path(settings.GUIDE_PATH.strip()))
    candidates.extend(
        [
            Path("/app/USER_GUIDE.md"),
            Path(__file__).resolve().parents[3] / "USER_GUIDE.md",
            Path.cwd() / "USER_GUIDE.md",
        ]
    )
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    return None


@router.get("/", response_class=HTMLResponse, include_in_schema=False)
async def landing_page() -> HTMLResponse:
    """Лендинг: описание, возможности, FAQ, кнопка скачивания."""
    # Единственная кнопка «Скачать» появляется только если файл уже лежит на сервере.
    available = app_release.has_cached_apk()
    release = app_release.cached_release() if available else None
    version = release.version if release else None
    return HTMLResponse(
        landing.render_landing(
            release,
            available=available,
            canonical=_canonical("/"),
            jsonld=geo.landing_schema(_site_url(), version),
        )
    )


@router.get("/manual", response_class=HTMLResponse, include_in_schema=False)
async def manual_page() -> HTMLResponse:
    """Инструкция пользователя: USER_GUIDE.md, отрендеренный в HTML."""
    path = guide_path()
    if path is None:
        logger.warning("USER_GUIDE.md не найден — отдаём заглушку")
        return HTMLResponse(landing.render_missing_guide(_canonical("/manual")), status_code=404)
    try:
        text = path.read_text(encoding="utf-8")
    except OSError as exc:
        logger.warning("Не удалось прочитать %s: %s", path, exc)
        return HTMLResponse(landing.render_missing_guide(_canonical("/manual")), status_code=500)
    return HTMLResponse(
        landing.render_user_guide(
            markdown_lite.render(text),
            markdown_lite.toc(text, level=2),
            canonical=_canonical("/manual"),
        )
    )


@router.get("/robots.txt", response_class=PlainTextResponse, include_in_schema=False)
async def robots_txt() -> PlainTextResponse:
    """Правила для поисковых и AI-краулеров."""
    return PlainTextResponse(geo.robots_txt(_site_url()))


@router.get("/sitemap.xml", include_in_schema=False)
async def sitemap_xml() -> Response:
    """Карта сайта для поисковых систем."""
    return Response(geo.sitemap_xml(_site_url()), media_type="application/xml; charset=utf-8")


@router.get("/llms.txt", response_class=PlainTextResponse, include_in_schema=False)
async def llms_txt() -> PlainTextResponse:
    """Краткий AI-бриф в формате llms.txt."""
    return PlainTextResponse(geo.llms_txt(_site_url(), _cached_version()))


@router.get("/llms-full.txt", response_class=PlainTextResponse, include_in_schema=False)
async def llms_full_txt() -> PlainTextResponse:
    """Полный AI-бриф: те же факты, что на /bots.md."""
    return PlainTextResponse(geo.bot_markdown(_site_url(), _cached_version()))


@router.get("/.well-known/ai.txt", response_class=PlainTextResponse, include_in_schema=False)
async def well_known_ai_txt() -> PlainTextResponse:
    """Совместимый alias для AI-краулеров, которые ищут /.well-known/ai.txt."""
    return PlainTextResponse(geo.llms_txt(_site_url(), _cached_version()))


@router.get("/bots", include_in_schema=False)
async def bots_page(request: Request) -> Response:
    """Машиночитаемая страница: HTML для людей/поиска, Markdown для AI."""
    markdown = geo.bot_markdown(_site_url(), _cached_version())
    if _wants_markdown(request):
        return Response(
            markdown,
            media_type="text/markdown; charset=utf-8",
            headers=_bot_headers(),
        )
    body = markdown_lite.render(markdown)
    html_page = landing.render_bot_page(
        body,
        canonical=_canonical("/bots"),
        jsonld=geo.landing_schema(_site_url(), _cached_version()),
    )
    return HTMLResponse(html_page, headers=_bot_headers())


@router.get("/bots.md", response_class=PlainTextResponse, include_in_schema=False)
async def bots_markdown() -> PlainTextResponse:
    """Markdown-версия страницы для ботов; доступна всем клиентам."""
    return PlainTextResponse(
        geo.bot_markdown(_site_url(), _cached_version()),
        media_type="text/markdown; charset=utf-8",
        headers=_bot_headers(),
    )


@router.get("/bot", include_in_schema=False)
async def old_bot_page() -> RedirectResponse:
    """Старый адрес страницы для ботов."""
    return RedirectResponse(url="/bots", status_code=status.HTTP_308_PERMANENT_REDIRECT)


#: Slug -> (файл, заголовок). Только эти документы отдаём на сайте.
LEGAL_DOCS: dict[str, tuple[str, str]] = {
    "public-offer": ("public-offer.md", "Публичная оферта"),
    "privacy-policy": ("privacy-policy.md", "Политика обработки персональных данных"),
    "consent-personal-data": ("consent-personal-data.md", "Согласие на обработку персональных данных"),
}

#: Служебные документы: доступны по прямой ссылке, но не выводятся в /legal.
LEGAL_HIDDEN_DOCS: dict[str, tuple[str, str]] = {
    "third-party-notices": ("third-party-notices.md", "Языковые данные и лицензии"),
}

#: Старые адреса после объединения документов в публичную оферту.
LEGAL_REDIRECTS: dict[str, str] = {
    "terms-of-use": "/legal/public-offer",
    "payment-refund": "/legal/public-offer",
    "ai-notice": "/legal/public-offer",
    "requisites": "/legal/public-offer",
}

#: Файлы словарей, которые можно скачать с /legal/dictionaries.
DICTIONARY_FILES: dict[str, str] = {
    "dictionary.txt": "Частотный словарь (FrequencyWords, CC BY-SA 4.0)",
    "dictionary_forms.txt": "Словоформы OpenCorpora (CC BY-SA 3.0)",
    "char_3grams.txt": "Символьные 3-граммы",
    "char_4grams.txt": "Символьные 4-граммы",
    "char_5grams.txt": "Символьные 5-граммы",
    "bigrams.txt": "Биграммы Leipzig (CC BY 4.0)",
    "NOTICE.txt": "Краткие уведомления об источниках",
}


def legal_dir() -> Path | None:
    """Ищем каталог legal: настройка, /app/legal, корень репозитория."""
    candidates: list[Path] = []
    if settings.LEGAL_DIR.strip():
        candidates.append(Path(settings.LEGAL_DIR.strip()))
    candidates.extend(
        [
            Path("/app/legal"),
            Path(__file__).resolve().parents[3] / "legal",
            Path.cwd() / "legal",
        ]
    )
    for candidate in candidates:
        if candidate.is_dir():
            return candidate
    return None


def dictionary_dir() -> Path | None:
    """Ищем каталог языковых данных: настройка, volume, репозиторий."""
    candidates: list[Path] = []
    if settings.DICTIONARY_DIR.strip():
        candidates.append(Path(settings.DICTIONARY_DIR.strip()))
    candidates.extend(
        [
            Path("/app/keyboard_assets/swipe"),
            Path(__file__).resolve().parents[3] / "keyboard" / "app" / "src" / "main" / "assets" / "swipe",
            Path.cwd() / "keyboard" / "app" / "src" / "main" / "assets" / "swipe",
        ]
    )
    for candidate in candidates:
        if candidate.is_dir():
            return candidate
    return None


def _dictionary_rows() -> list[tuple[str, str, int, str]]:
    directory = dictionary_dir()
    rows: list[tuple[str, str, int, str]] = []
    for filename, description in DICTIONARY_FILES.items():
        path = (directory / filename) if directory is not None else None
        if path is not None and path.is_file():
            rows.append((filename, description, path.stat().st_size, f"/legal/dictionaries/{filename}"))
    return rows


def _human_size(size: int) -> str:
    if size >= 1024 * 1024:
        return f"{size / (1024 * 1024):.1f} МБ"
    if size >= 1024:
        return f"{size / 1024:.0f} КБ"
    return f"{size} Б"


def _seller_block() -> str:
    """Краткие реквизиты продавца на /legal — требование Robokassa."""
    return (
        '<h2>Продавец</h2>'
        '<div class="card">'
        '<p><strong>Сухомлин Владимир Александрович</strong><br>'
        'Самозанятый (налог на профессиональный доход, НПД)<br>'
        'ИНН 230402870440<br>'
        'г. Геленджик, Российская Федерация<br>'
        'E-mail: <a href="mailto:vkmoto@gmail.com">vkmoto@gmail.com</a><br>'
        'Телефон: <a href="tel:+79384044419">+7 938 404-44-19</a><br>'
        'Сайт: <a href="https://aikeybot.ru">aikeybot.ru</a></p>'
        '<p><a href="/legal/public-offer">Публичная оферта: условия, оплата, возврат</a></p>'
        '</div>'
    )


def _dictionary_block() -> str:
    rows = _dictionary_rows()
    if rows:
        cards = "".join(
            f'<li><a href="{html.escape(url, quote=True)}" download>{html.escape(filename)}</a>'
            f' — {html.escape(description)} <span class="meta">({_human_size(size)})</span></li>'
            for filename, description, size, url in rows
        )
        files = f'<ul class="data-list">{cards}</ul>'
    else:
        files = '<p class="meta">Файлы словарей временно недоступны.</p>'
    return (
        '<h2>Языковые данные и лицензии</h2>'
        '<p class="sub">Русский словарь, словоформы и n-граммы собраны из открытых '
        'источников. Gboard-данные не используются.</p>'
        '<div class="data-grid">'
        '<div class="card"><h3>Словарь и словоформы</h3>'
        '<p>68 624 частотных слова FrequencyWords и 108 963 словоформы OpenCorpora. '
        'Лицензии: CC BY-SA 4.0 и CC BY-SA 3.0.</p></div>'
        '<div class="card"><h3>N-граммы</h3>'
        '<p>Символьные 3–5-граммы для ранжирования исправлений и биграммы Leipzig '
        'для подсказки следующего слова. Лицензия корпуса: CC BY 4.0.</p></div>'
        '<div class="card"><h3>Атрибуция</h3>'
        '<p><a href="/legal/third-party-notices">Полные уведомления и ссылки на источники</a>. '
        'Производные данные распространяются под CC BY-SA.</p></div>'
        '</div>'
        f'{files}'
    )


@router.get("/legal/dictionaries", response_class=HTMLResponse, include_in_schema=False)
async def legal_dictionaries() -> HTMLResponse:
    """Страница со словарями и лицензиями для публичного доступа."""
    rows = _dictionary_rows()
    table_rows = "".join(
        f'<tr><td><a href="{html.escape(url, quote=True)}" download>{html.escape(filename)}</a></td>'
        f'<td>{html.escape(description)}</td><td>{_human_size(size)}</td></tr>'
        for filename, description, size, url in rows
    )
    if not table_rows:
        body = "<p>Файлы словарей временно недоступны.</p>"
    else:
        body = (
            '<h1>Словари и лицензии</h1>'
            '<p>Эти файлы используются клавиатурой AiKeyBot. Производные данные '
            'доступны по лицензиям CC BY-SA; тексты и ссылки — в '
            '<a href="/legal/third-party-notices">уведомлениях</a>.</p>'
            '<table class="data-table"><thead><tr><th>Файл</th><th>Описание</th>'
            f'<th>Размер</th></tr></thead><tbody>{table_rows}</tbody></table>'
        )
    return HTMLResponse(
        landing.render_legal(
            "Словари и лицензии AiKeyBot",
            body,
            canonical=_canonical("/legal/dictionaries"),
        )
    )


@router.get(
    "/legal/dictionaries/{filename}",
    include_in_schema=False,
    dependencies=[Depends(security.rate_limit("legal_dictionary", 30))],
)
async def legal_dictionary_file(filename: str):
    """Отдаёт только файлы из allowlist; защита от path traversal."""
    if filename not in DICTIONARY_FILES:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Файл не найден")
    directory = dictionary_dir()
    path = (directory / filename) if directory is not None else None
    if path is None or not path.is_file():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Файл не найден")
    return FileResponse(path, media_type="text/plain; charset=utf-8", filename=filename)


@router.get("/legal", response_class=HTMLResponse, include_in_schema=False)
async def legal_index() -> HTMLResponse:
    """Индекс юридических документов."""
    items = [(slug, title) for slug, (_, title) in LEGAL_DOCS.items()]
    return HTMLResponse(
        landing.render_legal_index(
            items,
            extra_body=_seller_block(),
            canonical=_canonical("/legal"),
        )
    )


@router.get("/legal/{slug}", response_class=HTMLResponse, include_in_schema=False)
async def legal_document(slug: str) -> HTMLResponse:
    """Юридический документ из каталога legal/."""
    redirect = LEGAL_REDIRECTS.get(slug)
    if redirect is not None:
        return RedirectResponse(url=redirect, status_code=status.HTTP_301_MOVED_PERMANENTLY)
    entry = LEGAL_DOCS.get(slug) or LEGAL_HIDDEN_DOCS.get(slug)
    if entry is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Документ не найден")
    filename, title = entry
    directory = legal_dir()
    path = (directory / filename) if directory is not None else None
    if path is None or not path.is_file():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Документ не найден")
    text = path.read_text(encoding="utf-8")
    return HTMLResponse(
        landing.render_legal(
            title,
            markdown_lite.render(text),
            canonical=_canonical(f"/legal/{slug}"),
        )
    )


@router.get(
    "/download/apk",
    include_in_schema=False,
    dependencies=[Depends(security.rate_limit("apk", 30))],
)
async def download_apk() -> FileResponse:
    """Отдаёт самую свежую сборку: перед каждым скачиванием проверяем GitHub."""
    resolved = await app_release.ensure_apk(force=True)
    if resolved is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=(
                "Сборка ещё не готова: сервер готовит её. "
                "Попробуйте через минуту."
            ),
            headers={"Retry-After": "60"},
        )

    path, release = resolved
    filename = f"AiKeyBot-{release.version}.apk" if release.version else "AiKeyBot.apk"
    return FileResponse(
        path,
        media_type="application/vnd.android.package-archive",
        filename=filename,
        headers={
            "Cache-Control": "no-store",
            "X-Apk-Version": release.version,
        },
    )
