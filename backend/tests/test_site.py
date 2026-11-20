"""Тесты страницы продукта, инструкции и раздачи APK."""
from pathlib import Path
import xml.etree.ElementTree as ET

import pytest
from httpx import ASGITransport, AsyncClient

from app.main import app
from app.services import app_release, markdown_lite
from app.services.app_release import ApkRelease


def _client() -> AsyncClient:
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


def _release() -> ApkRelease:
    return ApkRelease(
        version="9.9.9",
        tag="v9.9.9",
        size=12_345_678,
        updated_at="2026-11-07T10:00:00Z",
        download_url="https://example.com/AiKeyBot.apk",
    )


# ---------------------------------------------------------
# Выбор ассета и метаданные релиза
# ---------------------------------------------------------

def test_pick_apk_asset_prefers_expected_name():
    assets = [
        {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt"},
        {"name": "other.apk", "browser_download_url": "https://example.com/other.apk"},
        {"name": "AiKeyBot-Keyboard.apk", "browser_download_url": "https://example.com/a.apk"},
    ]

    asset = app_release.pick_apk_asset(assets, "AiKeyBot-Keyboard.apk")

    assert asset is not None
    assert asset["name"] == "AiKeyBot-Keyboard.apk"


def test_pick_apk_asset_falls_back_to_any_apk():
    assets = [{"name": "build.apk", "browser_download_url": "https://example.com/b.apk"}]

    assert app_release.pick_apk_asset(assets, "expected.apk")["name"] == "build.apk"


def test_pick_apk_asset_returns_none_without_apk():
    assert app_release.pick_apk_asset([{"name": "readme.md"}], "x.apk") is None
    assert app_release.pick_apk_asset([], "x.apk") is None


def test_release_from_github_maps_fields():
    payload = {
        "tag_name": "v0.18.0",
        "published_at": "2026-11-07T10:00:00Z",
        "assets": [
            {
                "name": "AiKeyBot-Keyboard.apk",
                "size": 15_000_000,
                "updated_at": "2026-11-07T10:05:00Z",
                "browser_download_url": "https://example.com/AiKeyBot.apk",
            }
        ],
    }

    release = app_release.release_from_github(payload, "AiKeyBot-Keyboard.apk")

    assert release is not None
    assert release.version == "0.18.0"
    assert release.tag == "v0.18.0"
    assert release.size == 15_000_000
    assert release.download_url.endswith("AiKeyBot.apk")


def test_private_repo_uses_api_asset_url_with_token(monkeypatch):
    monkeypatch.setattr(app_release.settings, "GITHUB_TOKEN", "test-token")
    payload = {
        "tag_name": "v0.19.0",
        "assets": [
            {
                "id": 4242,
                "name": "AiKeyBot-Keyboard.apk",
                "size": 100,
                "updated_at": "2026-11-07T10:00:00Z",
                "browser_download_url": "https://github.com/private/asset",
            }
        ],
    }

    release = app_release.release_from_github(payload, "AiKeyBot-Keyboard.apk")

    assert release is not None
    assert release.asset_id == 4242
    assert "/releases/assets/4242" in release.download_url


def test_release_from_github_without_apk_is_none():
    assert app_release.release_from_github({"assets": []}, "x.apk") is None


def test_cache_freshness():
    now = 1_700_000_000.0
    assert app_release.is_fresh(now - 60, now)
    assert not app_release.is_fresh(now - app_release.CACHE_TTL_SECONDS - 1, now)


# ---------------------------------------------------------
# Страницы
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_landing_shows_download_only_when_apk_is_cached(monkeypatch):
    release = _release()
    monkeypatch.setattr(app_release, "has_cached_apk", lambda: True)
    monkeypatch.setattr(app_release, "cached_release", lambda: release)

    async with _client() as client:
        response = await client.get("/")

    assert response.status_code == 200
    assert 'href="/download/apk"' in response.text
    assert "Скачать APK" in response.text
    assert "9.9.9" in response.text
    # На сайте не должно быть ни ссылок на GitHub, ни лишних кнопок.
    assert "github.com" not in response.text.lower()
    assert "Проверить" not in response.text
    # Правовые ссылки должны быть на первом экране, а не только в подвале.
    assert "/legal/public-offer" in response.text
    assert "/legal/privacy-policy" in response.text
    assert "/legal/consent-personal-data" in response.text
    assert "vkmoto@gmail.com" in response.text
    assert "+7 938 404-44-19" in response.text
    assert "/legal/dictionaries" in response.text


@pytest.mark.asyncio
async def test_landing_has_no_download_button_without_apk(monkeypatch):
    monkeypatch.setattr(app_release, "has_cached_apk", lambda: False)
    monkeypatch.setattr(app_release, "cached_release", lambda: None)

    async with _client() as client:
        response = await client.get("/")

    assert response.status_code == 200
    # Кнопки нет: ни ссылки на файл, ни стиля основной кнопки.
    assert 'href="/download/apk"' not in response.text
    assert "btn btn-primary" not in response.text
    assert "github.com" not in response.text.lower()
    assert "Сборка пока недоступна" in response.text


@pytest.mark.asyncio
async def test_manual_page_is_rendered(monkeypatch):
    async with _client() as client:
        response = await client.get("/manual")

    assert response.status_code == 200
    assert "<h1" in response.text
    # Это инструкция пользователя, а не серверная документация.
    assert "инструкция для пользователя" in response.text
    assert "Как оплатить" in response.text
    assert "Как установить" in response.text or "Установка" in response.text
    # Оглавление страницы.
    assert 'class="toc"' in response.text
    assert "Содержание" in response.text
    # На странице инструкции тоже не должно быть ссылок на GitHub.
    assert "github.com" not in response.text.lower()


@pytest.mark.asyncio
async def test_landing_has_canonical_and_jsonld():
    async with _client() as client:
        response = await client.get("/")

    assert response.status_code == 200
    assert 'rel="canonical" href="https://aikeybot.ru/"' in response.text
    assert "application/ld+json" in response.text
    assert "SoftwareApplication" in response.text
    assert 'href="/llms.txt"' in response.text
    assert 'href="/bots.md"' in response.text


@pytest.mark.asyncio
async def test_robots_allows_search_and_ai_crawlers():
    async with _client() as client:
        response = await client.get("/robots.txt")

    assert response.status_code == 200
    assert "Sitemap: https://aikeybot.ru/sitemap.xml" in response.text
    assert "User-agent: GPTBot" in response.text
    assert "User-agent: PerplexityBot" in response.text
    assert "Disallow: /api/" in response.text


@pytest.mark.asyncio
async def test_sitemap_is_valid_and_lists_bot_page():
    async with _client() as client:
        response = await client.get("/sitemap.xml")

    assert response.status_code == 200
    root = ET.fromstring(response.text)
    assert root.tag.endswith("urlset")
    locations = [node.text for node in root.iter() if node.tag.endswith("loc")]
    assert "https://aikeybot.ru/" in locations
    assert "https://aikeybot.ru/bots" in locations
    assert "https://aikeybot.ru/llms.txt" in locations


@pytest.mark.asyncio
async def test_llms_txt_is_available():
    async with _client() as client:
        response = await client.get("/llms.txt")

    assert response.status_code == 200
    assert "# AiKeyBot" in response.text
    assert "https://aikeybot.ru/bots.md" in response.text
    assert "PRO 100 RUB/month" in response.text


@pytest.mark.asyncio
async def test_bot_page_html_for_browsers_and_search_bots():
    async with _client() as client:
        browser = await client.get("/bots")
        googlebot = await client.get("/bots", headers={"User-Agent": "Googlebot/2.1"})

    assert browser.status_code == 200
    assert browser.headers["content-type"].startswith("text/html")
    assert "AiKeyBot" in browser.text
    assert 'rel="canonical" href="https://aikeybot.ru/bots"' in browser.text
    assert googlebot.headers["content-type"].startswith("text/html")
    assert "<h1" in googlebot.text


@pytest.mark.asyncio
async def test_bot_page_markdown_for_ai_agents():
    async with _client() as client:
        by_accept = await client.get("/bots", headers={"Accept": "text/markdown"})
        by_agent = await client.get("/bots", headers={"User-Agent": "GPTBot/1.0"})
        explicit = await client.get("/bots.md")

    for response in (by_accept, by_agent, explicit):
        assert response.status_code == 200
        assert response.headers["content-type"].startswith("text/markdown")
        assert response.text.startswith("# AiKeyBot")
    assert "Accept" in by_agent.headers["vary"]
    assert "User-Agent" in by_agent.headers["vary"]


@pytest.mark.asyncio
async def test_bot_legacy_url_redirects():
    async with _client() as client:
        response = await client.get("/bot", follow_redirects=False)

    assert response.status_code == 308
    assert response.headers["location"] == "/bots"


@pytest.mark.asyncio
async def test_legal_index_lists_documents():
    async with _client() as client:
        response = await client.get("/legal")

    assert response.status_code == 200
    assert "Правовая информация" in response.text
    assert "public-offer" in response.text
    assert "privacy-policy" in response.text
    assert "consent-personal-data" in response.text
    assert "terms-of-use" not in response.text
    assert "/legal/dictionaries" not in response.text
    assert "Сухомлин Владимир Александрович" in response.text
    assert "230402870440" in response.text
    assert "vkmoto@gmail.com" in response.text
    assert "+7 938 404-44-19" in response.text


@pytest.mark.asyncio
async def test_dictionary_file_is_public():
    async with _client() as client:
        response = await client.get("/legal/dictionaries/dictionary_forms.txt")

    assert response.status_code == 200
    assert "правки" in response.text


@pytest.mark.asyncio
async def test_unknown_dictionary_file_returns_404():
    async with _client() as client:
        response = await client.get("/legal/dictionaries/passwd")

    assert response.status_code == 404


@pytest.mark.asyncio
async def test_dictionary_page_lists_files_and_licenses():
    async with _client() as client:
        response = await client.get("/legal/dictionaries")

    assert response.status_code == 200
    assert "Словари и лицензии" in response.text
    assert "dictionary_forms.txt" in response.text
    assert "third-party-notices" in response.text


@pytest.mark.asyncio
async def test_privacy_policy_is_served():
    async with _client() as client:
        response = await client.get("/legal/privacy-policy")

    assert response.status_code == 200
    assert "Политика обработки персональных данных" in response.text
    assert "152-ФЗ" in response.text


@pytest.mark.asyncio
async def test_public_offer_contains_requisites_and_refund():
    async with _client() as client:
        response = await client.get("/legal/public-offer")

    assert response.status_code == 200
    assert "Публичная оферта" in response.text
    assert "Сухомлин Владимир Александрович" in response.text
    assert "230402870440" in response.text
    assert "самозанятый" in response.text
    assert "vkmoto@gmail.com" in response.text
    assert "+7 938 404-44-19" in response.text
    assert "100 ₽" in response.text
    assert "Возврат" in response.text
    assert "Robokassa" in response.text
    assert "искусственного интеллекта" in response.text


@pytest.mark.asyncio
async def test_old_legal_urls_redirect_to_public_offer():
    async with _client() as client:
        for slug in ("terms-of-use", "payment-refund", "ai-notice", "requisites"):
            response = await client.get(f"/legal/{slug}", follow_redirects=False)
            assert response.status_code == 301
            assert response.headers["location"] == "/legal/public-offer"


@pytest.mark.asyncio
async def test_third_party_notices_is_served():
    async with _client() as client:
        response = await client.get("/legal/third-party-notices")

    assert response.status_code == 200
    assert "CC BY-SA" in response.text
    assert "OpenCorpora" in response.text


@pytest.mark.asyncio
async def test_unknown_legal_document_returns_404():
    async with _client() as client:
        response = await client.get("/legal/no-such-doc")

    assert response.status_code == 404


def test_toc_and_anchors_match():
    text = "# Заголовок\n\n## 1. Установка\n\n### Подробнее\n\n## 2. Оплата"
    items = markdown_lite.toc(text, level=2)

    assert [title for title, _ in items] == ["1. Установка", "2. Оплата"]
    body = markdown_lite.render(text)
    for _, anchor in items:
        assert f'id="{anchor}"' in body


@pytest.mark.asyncio
async def test_download_serves_cached_apk(monkeypatch):
    # Своя папка вместо tmp_path: в песочнице CI временный каталог pytest бывает недоступен.
    workdir = Path(__file__).resolve().parent / "_apk_cache_test"
    workdir.mkdir(parents=True, exist_ok=True)
    apk = workdir / "aikeybot.apk"
    apk.write_bytes(b"APK-BYTES")
    release = _release()

    seen_force = []

    async def fake_ensure(force: bool = False):
        seen_force.append(force)
        return apk, release

    monkeypatch.setattr(app_release, "ensure_apk", fake_ensure)

    try:
        async with _client() as client:
            response = await client.get("/download/apk")
    finally:
        apk.unlink(missing_ok=True)
        workdir.rmdir()

    assert response.status_code == 200
    assert response.headers["content-type"].startswith("application/vnd.android.package-archive")
    assert "attachment" in response.headers["content-disposition"]
    assert "9.9.9" in response.headers["content-disposition"]
    assert response.content == b"APK-BYTES"
    assert seen_force == [True]
    assert response.headers["cache-control"] == "no-store"


@pytest.mark.asyncio
async def test_download_reports_unavailable(monkeypatch):
    async def fake_ensure(force: bool = False):
        return None

    monkeypatch.setattr(app_release, "ensure_apk", fake_ensure)

    async with _client() as client:
        response = await client.get("/download/apk")

    assert response.status_code == 503
    assert response.headers.get("retry-after") == "60"


# ---------------------------------------------------------
# Markdown
# ---------------------------------------------------------

def test_markdown_headings_bold_links_code():
    html = markdown_lite.render(
        "# Заголовок\n\nТекст **жирный** и `код`, ссылка [сайт](https://example.com)."
    )

    assert "<h1" in html
    assert "<strong>жирный</strong>" in html
    assert "<code>код</code>" in html
    assert '<a href="https://example.com">сайт</a>' in html


def test_markdown_lists_and_tables():
    html = markdown_lite.render(
        "- один\n- два\n\n| A | B |\n| --- | --- |\n| 1 | 2 |"
    )

    assert "<ul>" in html and "<li>один</li>" in html
    assert "<table>" in html and "<td>1</td>" in html


def test_markdown_code_block_escapes_html():
    html = markdown_lite.render("```\n<script>alert(1)</script>\n```")

    assert "&lt;script&gt;" in html
    assert "<script>" not in html
