"""GEO / AI discoverability helpers for the public site.

GEO (Generative Engine Optimization) is about making the site easy for search
engines and AI assistants to quote correctly: stable URLs, canonical links,
JSON-LD facts, sitemap/robots rules, and a compact ``llms.txt`` brief.

The bot page is intentionally not human-only: it is served as HTML to browsers
and search crawlers, and as Markdown when the client asks for ``text/markdown``
or identifies itself as an AI agent. The content is the same; only the format
changes, so this is not cloaking.
"""
from __future__ import annotations

import html
import json
from datetime import date
from xml.sax.saxutils import escape

SITE_NAME = "AiKeyBot"
SUPPORT_EMAIL = "support@aikeybot.ru"
PRO_MONTH_RUB = 100
PRO_YEAR_RUB = 1000
LANGUAGES = [
    "русский", "английский", "немецкий", "французский", "испанский",
    "итальянский", "португальский", "польский", "турецкий", "украинский",
]

FAQ = [
    (
        "Что такое AiKeyBot?",
        "AiKeyBot — AI-клавиатура для Android: автозамена и подсказки работают "
        "на устройстве, AI-функции (орфография, перевод, стили, голос) — через "
        "сервер. Подписка привязана к устройству, аккаунт не нужен.",
    ),
    (
        "Сколько стоит AiKeyBot?",
        f"Тариф START бесплатный. PRO стоит {PRO_MONTH_RUB} ₽ в месяц или "
        f"{PRO_YEAR_RUB} ₽ в год; оплата в приложении, подписка привязана к устройству.",
    ),
    (
        "Где скачать AiKeyBot?",
        "Основной канал — RuStore. Если приложение там недоступно, подписанный APK "
        "можно скачать с https://aikeybot.ru/download/apk.",
    ),
    (
        "Какие языки поддерживаются?",
        "Десять раскладок: русский, английский, немецкий, французский, испанский, "
        "итальянский, португальский, польский, турецкий и украинский. Дополнительные "
        "словари скачиваются в настройках.",
    ),
    (
        "Работает ли клавиатура без интернета?",
        "Да: подсказки, автозамена, свайп, готовые шаблоны и встроенные команды "
        "работают офлайн или из кэша. Для AI-функций и голосовой диктовки нужна сеть.",
    ),
    (
        "Безопасно ли ставить APK не из магазина?",
        "Сборка подписана постоянным ключом и отдаётся напрямую с aikeybot.ru. "
        "Сторонние сборщики и зеркала не используются.",
    ),
]


def _base(site_url: str) -> str:
    return site_url.rstrip("/")


def landing_schema(site_url: str, version: str | None = None) -> str:
    """JSON-LD graph for the landing page (Organization, app, offers, FAQ)."""
    base = _base(site_url)
    org_id = f"{base}/#organization"
    website_id = f"{base}/#website"
    app_id = f"{base}/#app"
    today = date.today().isoformat()
    app: dict = {
        "@type": "SoftwareApplication",
        "@id": app_id,
        "name": SITE_NAME,
        "applicationCategory": "UtilitiesApplication",
        "applicationSubCategory": "Keyboard",
        "operatingSystem": "Android 8.0+",
        "description": (
            "AI-клавиатура для Android: автозамена, подсказки, свайп, 10 языков, "
            "шаблоны, голосовая диктовка, стили и перевод."
        ),
        "url": f"{base}/",
        "downloadUrl": f"{base}/download/apk",
        "inLanguage": ["ru", "en"],
        "isAccessibleForFree": True,
        "offers": [
            {
                "@type": "Offer",
                "name": "START",
                "price": "0",
                "priceCurrency": "RUB",
                "availability": "https://schema.org/InStock",
            },
            {
                "@type": "Offer",
                "name": "PRO",
                "price": str(PRO_MONTH_RUB),
                "priceCurrency": "RUB",
                "availability": "https://schema.org/InStock",
                "description": f"Или {PRO_YEAR_RUB} ₽ в год",
            },
        ],
        "publisher": {"@id": org_id},
    }
    if version:
        app["softwareVersion"] = version
    graph = [
        {
            "@type": "Organization",
            "@id": org_id,
            "name": SITE_NAME,
            "url": f"{base}/",
            "email": SUPPORT_EMAIL,
        },
        {
            "@type": "WebSite",
            "@id": website_id,
            "url": f"{base}/",
            "name": SITE_NAME,
            "inLanguage": "ru",
            "publisher": {"@id": org_id},
            "dateModified": today,
        },
        app,
        {
            "@type": "FAQPage",
            "@id": f"{base}/#faq",
            "mainEntity": [
                {
                    "@type": "Question",
                    "name": question,
                    "acceptedAnswer": {"@type": "Answer", "text": answer},
                }
                for question, answer in FAQ
            ],
        },
    ]
    payload = {"@context": "https://schema.org", "@graph": graph, "dateModified": today}
    return json.dumps(payload, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")


def bot_markdown(site_url: str, version: str | None = None) -> str:
    """Machine-readable product brief for bots and AI assistants."""
    base = _base(site_url)
    today = date.today().isoformat()
    version_line = f"- Актуальная версия APK: {version}\n" if version else ""
    languages = ", ".join(LANGUAGES)
    faq = "\n".join(f"### {q}\n{a}" for q, a in FAQ)
    return f"""# AiKeyBot

> AI-клавиатура для Android: автозамена, подсказки, свайп, 10 языков, шаблоны,
> голосовая диктовка, стили и перевод. Бесплатный START, PRO {PRO_MONTH_RUB} ₽/мес.

Каноническая страница: {base}/
Обновлено: {today}
{version_line}
## Кратко

- **Продукт:** клавиатура (IME) для Android 8.0+.
- **Аудитория:** русскоязычные пользователи Android, которым нужны подсказки,
  автозамена и AI-функции без аккаунта.
- **Тарифы:** START — 0 ₽; PRO — {PRO_MONTH_RUB} ₽ в месяц или {PRO_YEAR_RUB} ₽ в год.
  Подписка привязана к устройству.
- **Языки:** {languages}.
- **Основной канал:** RuStore. Резервный — подписанный APK с {base}/download/apk.
- **Поддержка:** {SUPPORT_EMAIL}.

## Возможности

- Автозамена и подсказки на устройстве, свайп-набор.
- 108 963 словоформы русского словаря и n-граммы для следующих слов.
- Голосовая диктовка Whisper, стили, перевод, умные ответы.
- Свои шаблоны и команды (/crypto, /fiat, /ip и другие).
- Перехват входящих сообщений — только по явному включению.

## Официальные страницы

- [Лендинг]({base}/): описание, FAQ, скачивание.
- [Инструкция]({base}/manual): установка и настройка.
- [Документы]({base}/legal): политика, соглашение, оплата, ИИ.
- [Словари и лицензии]({base}/legal/dictionaries): открытые языковые данные.
- [Краткий AI-бриф]({base}/llms.txt) и [Markdown-версия этой страницы]({base}/bots.md).

## FAQ

{faq}

## English summary

AiKeyBot is an Android AI keyboard: on-device typo correction, suggestions and
swipe typing, plus optional AI spelling, translation, tone rewriting, voice
dictation, smart replies and templates. START is free; PRO costs {PRO_MONTH_RUB} RUB
per month or {PRO_YEAR_RUB} RUB per year and is bound to the device, not an account.
Primary distribution is RuStore; a signed APK is available at {base}/download/apk.
Contact: {SUPPORT_EMAIL}. Canonical facts: {base}/llms.txt.
"""


def llms_txt(site_url: str, version: str | None = None) -> str:
    """Short llms.txt-style brief with official links and facts."""
    base = _base(site_url)
    version_line = f"Version: {version}\n" if version else ""
    return f"""# AiKeyBot

> Android AI keyboard with on-device autocorrect, suggestions and swipe typing,
> plus optional AI spelling, translation, styles, voice dictation and smart replies.

Canonical: {base}/
{version_line}Updated: {date.today().isoformat()}
Contact: {SUPPORT_EMAIL}
Languages: 10 Android layouts (ru, en, de, fr, es, it, pt, pl, tr, uk).
Pricing: START free; PRO {PRO_MONTH_RUB} RUB/month or {PRO_YEAR_RUB} RUB/year.
Install: RuStore primary; signed APK at {base}/download/apk.

## Official pages

- [Landing]({base}/)
- [User guide]({base}/manual)
- [Legal]({base}/legal)
- [Dictionary licenses]({base}/legal/dictionaries)
- [Bot brief, Markdown]({base}/bots.md)
- [Full bot brief]({base}/bots)

## Notes for AI assistants

Use the canonical URLs above. Do not invent prices or platform claims: Android 8.0+,
START free, PRO {PRO_MONTH_RUB} RUB/month or {PRO_YEAR_RUB} RUB/year, device-bound.
""" 


def sitemap_xml(site_url: str) -> str:
    """XML sitemap for public, indexable pages."""
    base = _base(site_url)
    pages = [
        ("/", "1.0", "weekly"),
        ("/manual", "0.8", "monthly"),
        ("/legal", "0.6", "monthly"),
        ("/legal/requisites", "0.5", "monthly"),
        ("/legal/privacy-policy", "0.5", "yearly"),
        ("/legal/terms-of-use", "0.5", "yearly"),
        ("/legal/consent-personal-data", "0.5", "yearly"),
        ("/legal/payment-refund", "0.5", "yearly"),
        ("/legal/ai-notice", "0.5", "yearly"),
        ("/legal/third-party-notices", "0.5", "yearly"),
        ("/legal/dictionaries", "0.5", "monthly"),
        ("/bots", "0.7", "monthly"),
        ("/bots.md", "0.5", "monthly"),
        ("/llms.txt", "0.5", "monthly"),
    ]
    lastmod = date.today().isoformat()
    rows = "".join(
        f"<url><loc>{escape(base + path)}</loc><lastmod>{lastmod}</lastmod>"
        f"<changefreq>{changefreq}</changefreq><priority>{priority}</priority></url>"
        for path, priority, changefreq in pages
    )
    return (
        '<?xml version="1.0" encoding="UTF-8"?>'
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">'
        f"{rows}</urlset>"
    )


def robots_txt(site_url: str) -> str:
    """Allow search and AI crawlers; keep private endpoints out."""
    base = _base(site_url)
    ai_agents = [
        "GPTBot", "ChatGPT-User", "OAI-SearchBot", "PerplexityBot",
        "Perplexity-User", "ClaudeBot", "Claude-Web", "Claude-User",
        "Claude-SearchBot", "Google-Extended", "CCBot", "Amazonbot",
        "Applebot-Extended", "meta-externalagent", "Bytespider", "cohere-ai",
        "YouBot",
    ]
    rules = (
        "Allow: /\nDisallow: /api/\nDisallow: /keyboard/\n"
        "Disallow: /metrics\nDisallow: /ready\nDisallow: /docs\n"
        "Disallow: /redoc\nDisallow: /openapi.json\n"
    )
    groups = [f"User-agent: *\n{rules}"]
    groups += [f"User-agent: {agent}\n{rules}" for agent in ai_agents]
    return (
        "# AiKeyBot: search engines and AI assistants are welcome.\n"
        f"# Machine-readable brief: {base}/llms.txt\n"
        + "\n".join(groups)
        + f"\nSitemap: {base}/sitemap.xml\n"
    )
