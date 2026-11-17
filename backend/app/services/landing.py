"""Страница продукта и страница инструкции.

HTML собирается в Python без шаблонизатора: одна страница, никаких внешних
ассетов и CDN — работает даже при медленном соединении и не требует сборки.
"""
from __future__ import annotations

import html
from datetime import datetime

from app.core.config import settings
from app.services.app_release import ApkRelease

_CSS = """
:root {
  --accent: #2f6bff;
  --accent-soft: rgba(47, 107, 255, .12);
  --accent-2: #7c5cff;
  --bg: #f6f7fb;
  --card: #ffffff;
  --text: #101828;
  --muted: #5b6472;
  --border: #e4e7ee;
  --ok: #12a150;
  --warn: #b45309;
  --radius: 18px;
}
@media (prefers-color-scheme: dark) {
  :root {
    --bg: #0e1117;
    --card: #161b24;
    --text: #eef1f6;
    --muted: #a3adbd;
    --border: #263041;
    --accent-soft: rgba(94, 140, 255, .16);
  }
}
* { box-sizing: border-box; }
html { scroll-behavior: smooth; }
body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
  background: var(--bg);
  color: var(--text);
  line-height: 1.6;
  -webkit-font-smoothing: antialiased;
}
a { color: var(--accent); text-decoration: none; }
a:hover { text-decoration: underline; }
.wrap { width: min(1120px, 100% - 40px); margin: 0 auto; }
header.site {
  position: sticky; top: 0; z-index: 10;
  backdrop-filter: blur(10px);
  background: color-mix(in srgb, var(--bg) 82%, transparent);
  border-bottom: 1px solid var(--border);
}
header.site .wrap { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 12px 0; }
.brand { display: flex; align-items: center; gap: 10px; font-weight: 800; font-size: 18px; color: var(--text); }
.brand .logo {
  width: 34px; height: 34px; border-radius: 10px; display: grid; place-items: center;
  background: linear-gradient(135deg, var(--accent), var(--accent-2)); color: #fff; font-size: 18px;
}
nav.top { display: flex; gap: 18px; font-size: 14px; flex-wrap: wrap; }
nav.top a { color: var(--muted); }
nav.top a:hover { color: var(--text); text-decoration: none; }
.legal-strip { background: var(--accent-soft); border-bottom: 1px solid var(--border); font-size: 13px; }
.legal-strip .wrap { display: flex; flex-wrap: wrap; gap: 8px 14px; align-items: center; padding: 9px 0; }
.legal-strip strong { font-weight: 700; }
.legal-strip a { color: var(--accent); }
footer.site .legal-seller { width: 100%; margin-top: 8px; font-size: 12px; }
.hero { padding: 64px 0 36px; }
.hero-grid { display: grid; grid-template-columns: 1.15fr .85fr; gap: 40px; align-items: center; }
@media (max-width: 860px) { .hero-grid { grid-template-columns: 1fr; } .hero { padding-top: 36px; } }
h1 { font-size: clamp(30px, 5vw, 46px); line-height: 1.14; margin: 0 0 16px; letter-spacing: -.02em; }
.lead { font-size: 18px; color: var(--muted); margin: 0 0 24px; max-width: 56ch; }
.btn {
  display: inline-flex; align-items: center; gap: 10px;
  padding: 14px 22px; border-radius: 14px; font-weight: 700; font-size: 16px;
  border: 1px solid transparent; cursor: pointer; transition: transform .12s ease, box-shadow .12s ease;
}
.btn:hover { transform: translateY(-1px); text-decoration: none; }
.btn-primary { background: linear-gradient(135deg, var(--accent), var(--accent-2)); color: #fff; box-shadow: 0 10px 24px var(--accent-soft); }
.btn-secondary { background: var(--card); color: var(--text); border-color: var(--border); }
.hero-actions { display: flex; gap: 12px; flex-wrap: wrap; margin-bottom: 14px; }
.meta { font-size: 13px; color: var(--muted); }
.store-note { font-size: 13px; color: var(--muted); align-self: center; }
.guide-link { font-size: 15px; color: var(--accent); align-self: center; font-weight: 600; }
.legal-index { columns: 2; gap: 24px; padding-left: 20px; }
.legal-index li { margin-bottom: 8px; break-inside: avoid; }
.data-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 14px; margin: 18px 0; }
.data-list { padding-left: 20px; margin: 14px 0; }
.data-list li { margin-bottom: 6px; }
.data-table { width: 100%; border-collapse: collapse; margin: 18px 0; font-size: 14px; }
.data-table th, .data-table td { text-align: left; padding: 9px 10px; border-bottom: 1px solid var(--border); vertical-align: top; }
.data-table th { color: var(--muted); font-weight: 600; }
@media (max-width: 700px) { .legal-index { columns: 1; } }
.pill { display: inline-flex; align-items: center; gap: 6px; padding: 5px 10px; border-radius: 999px; background: var(--accent-soft); color: var(--accent); font-size: 12px; font-weight: 700; }
.device {
  background: var(--card); border: 1px solid var(--border); border-radius: 28px; padding: 18px;
  box-shadow: 0 24px 60px rgba(16, 24, 40, .10);
}
.device .screen { background: var(--bg); border-radius: 18px; padding: 16px; }
.chat { display: grid; gap: 8px; margin-bottom: 14px; }
.bubble { max-width: 85%; padding: 9px 12px; border-radius: 14px; font-size: 13px; background: var(--card); border: 1px solid var(--border); }
.bubble.out { margin-left: auto; background: var(--accent-soft); border-color: transparent; }
.kb { display: grid; gap: 6px; }
.kb .row { display: flex; gap: 5px; justify-content: center; }
.kb .row span {
  flex: 1; text-align: center; padding: 7px 0; border-radius: 7px; background: var(--card);
  border: 1px solid var(--border); font-size: 12px; color: var(--muted);
}
.kb .row span.wide { flex: 3; }
.kb .row span.accent { color: var(--accent); border-color: var(--accent); }
.strip { display: flex; gap: 6px; margin-bottom: 8px; font-size: 12px; color: var(--muted); }
.strip span { background: var(--accent-soft); color: var(--accent); padding: 4px 9px; border-radius: 8px; }
section { padding: 34px 0; }
h2 { font-size: clamp(22px, 3.2vw, 30px); margin: 0 0 8px; letter-spacing: -.01em; }
.sub { color: var(--muted); margin: 0 0 22px; }
.grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(250px, 1fr)); gap: 14px; }
.card { background: var(--card); border: 1px solid var(--border); border-radius: var(--radius); padding: 18px; }
.card .ico { font-size: 22px; margin-bottom: 8px; display: block; }
.card h3 { margin: 0 0 6px; font-size: 16px; }
.card p { margin: 0; color: var(--muted); font-size: 14px; }
.steps { display: grid; grid-template-columns: repeat(auto-fit, minmax(230px, 1fr)); gap: 14px; counter-reset: step; }
.step { position: relative; padding-left: 52px; }
.step::before {
  counter-increment: step; content: counter(step);
  position: absolute; left: 0; top: 0; width: 36px; height: 36px; border-radius: 12px;
  display: grid; place-items: center; font-weight: 800; color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}
.prices { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 14px; }
.price h3 { display: flex; justify-content: space-between; align-items: baseline; }
.price .amount { font-size: 28px; font-weight: 800; }
.price ul { margin: 12px 0 0; padding-left: 18px; color: var(--muted); font-size: 14px; }
.price.pro { border-color: var(--accent); box-shadow: 0 12px 34px var(--accent-soft); }
details { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 14px 18px; margin-bottom: 10px; }
details summary { cursor: pointer; font-weight: 700; }
details p { color: var(--muted); margin: 10px 0 0; }
.download-box {
  background: var(--card); border: 1px solid var(--border); border-radius: 22px;
  padding: 26px; display: flex; gap: 20px; align-items: center; justify-content: space-between; flex-wrap: wrap;
}
.download-box h2 { margin: 0 0 4px; }
footer.site { border-top: 1px solid var(--border); padding: 26px 0 40px; color: var(--muted); font-size: 13px; }
footer.site .wrap { display: flex; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
.doc { padding: 30px 0 60px; }
.doc .card { padding: 26px 30px; }
.doc h1, .doc h2, .doc h3 { letter-spacing: -.01em; }
.doc h1 { font-size: 30px; margin-top: 0; }
.doc h2 { font-size: 23px; margin-top: 34px; padding-top: 14px; border-top: 1px solid var(--border); }
.doc h3 { font-size: 18px; margin-top: 24px; }
.doc p, .doc li { color: var(--text); }
.doc code { background: var(--accent-soft); padding: 1px 5px; border-radius: 5px; font-size: .92em; }
.doc pre { background: #0d1117; color: #e6edf3; padding: 14px 16px; border-radius: 12px; overflow-x: auto; }
.doc pre code { background: none; padding: 0; }
.doc .table-wrap { overflow-x: auto; margin: 14px 0; }
.doc table { border-collapse: collapse; width: 100%; font-size: 14px; }
.doc th, .doc td { border: 1px solid var(--border); padding: 8px 10px; text-align: left; vertical-align: top; }
.doc th { background: var(--accent-soft); }
.doc blockquote { border-left: 3px solid var(--accent); margin: 14px 0; padding: 6px 14px; color: var(--muted); }
.doc hr { border: 0; border-top: 1px solid var(--border); margin: 22px 0; }
.doc a { text-decoration: underline; }
.alert { background: var(--accent-soft); border: 1px solid var(--accent); color: var(--text); border-radius: 12px; padding: 12px 16px; margin-bottom: 18px; font-size: 14px; }
.guide { display: grid; grid-template-columns: 260px 1fr; gap: 22px; padding: 26px 0 60px; }
@media (max-width: 900px) { .guide { grid-template-columns: 1fr; } }
.toc { position: sticky; top: 76px; align-self: start; max-height: calc(100vh - 100px); overflow-y: auto;
  background: var(--card); border: 1px solid var(--border); border-radius: 16px; padding: 14px 16px; }
.toc h2 { font-size: 13px; letter-spacing: .04em; text-transform: uppercase; color: var(--muted); margin: 0 0 10px; }
.toc a { display: block; padding: 5px 0; font-size: 14px; color: var(--muted); }
.toc a:hover { color: var(--accent); text-decoration: none; }
@media (max-width: 900px) { .toc { position: static; max-height: none; } .toc a { display: inline-block; margin-right: 12px; } }
.guide article { min-width: 0; }

"""


def _fmt_size(size: int) -> str:
    if size <= 0:
        return "—"
    return f"{size / (1024 * 1024):.1f} МБ"


def _fmt_date(value: str) -> str:
    if not value:
        return "—"
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
        return parsed.strftime("%d.%m.%Y")
    except ValueError:
        return value[:10]


def _store_note() -> str:
    """Строка про RuStore: только текст (и ссылка, если задана), без кнопки."""
    url = settings.RU_STORE_URL.strip()
    if url:
        return (
            '🛍 Основной канал — '
            f'<a href="{html.escape(url, quote=True)}">RuStore</a>'
        )
    return "🛍 Основной канал — RuStore (скоро)"


def render_landing(
    release: ApkRelease | None,
    available: bool,
    manual_url: str = "/manual",
    canonical: str = "",
    jsonld: str = "",
) -> str:
    """Лендинг: единственная кнопка — «Скачать», и только если APK уже на сервере."""
    version = html.escape(release.version) if release else ""
    size = _fmt_size(release.size if release else 0)
    date = _fmt_date(release.updated_at if release else "")

    if available and release is not None:
        download = (
            f'<a class="btn btn-primary" href="/download/apk">'
            f"⬇️ Скачать APK · {version}</a>"
        )
        note = (
            f"Версия {version} · {size} · обновлено {date} · Android 8.0+ · "
            "APK здесь — запасной и начальный вариант установки"
        )
    else:
        # Кнопки нет вовсе: файла на сервере пока нет.
        download = ""
        note = "Сборка пока недоступна: сервер готовит её. Загляните немного позже."

    return (
        _LANDING.replace("__CSS__", _CSS)
        .replace("__MANUAL_URL__", manual_url)
        .replace("__STORENOTE__", _store_note())
        .replace("__DOWNLOAD__", download)
        .replace("__DOWNLOAD_NOTE__", note)
        .replace("__VERSION__", version or "—")
        .replace("__YEAR__", str(datetime.now().year))
        .replace("__CANONICAL__", html.escape(canonical, quote=True))
        .replace("__JSONLD__", jsonld)
    )


def render_user_guide(
    body_html: str,
    toc_items: list[tuple[str, str]],
    canonical: str = "",
) -> str:
    """Страница инструкции пользователя с оглавлением слева."""
    toc_html = "".join(
        f'<a href="#{html.escape(name, quote=True)}">{html.escape(title)}</a>'
        for title, name in toc_items
    )
    return (
        _GUIDE_PAGE.replace("__CSS__", _CSS)
        .replace("__TOC__", toc_html)
        .replace("__BODY__", body_html)
        .replace("__YEAR__", str(datetime.now().year))
        .replace("__CANONICAL__", html.escape(canonical, quote=True))
    )


def render_missing_guide(canonical: str = "") -> str:
    body = (
        '<div class="alert">Инструкция временно недоступна. '
        "Попробуйте обновить страницу через минуту.</div>"
    )
    return render_user_guide(body, [], canonical=canonical)


_LANDING = """<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>AiKeyBot — AI-клавиатура для Android</title>
<meta name="description" content="AiKeyBot — умная клавиатура для Android: автозамена опечаток, подсказки, свайп, 10 языков, встроенные команды и AI-ответы. Скачать APK." />
<meta name="robots" content="index,follow,max-snippet:-1,max-image-preview:large,max-video-preview:-1" />
<link rel="canonical" href="__CANONICAL__" />
<meta property="og:title" content="AiKeyBot — AI-клавиатура для Android" />
<meta property="og:description" content="Автозамена, подсказки, свайп, 10 раскладок, шаблоны и AI. Скачать APK." />
<meta property="og:type" content="website" />
<meta property="og:url" content="__CANONICAL__" />
<meta property="og:site_name" content="AiKeyBot" />
<meta property="og:locale" content="ru_RU" />
<meta name="twitter:card" content="summary" />
<link rel="alternate" type="text/plain" href="/llms.txt" title="LLM brief" />
<link rel="alternate" type="text/markdown" href="/bots.md" title="Bot brief" />
<script type="application/ld+json">__JSONLD__</script>
<style>__CSS__</style>
</head>
<body>
<header class="site">
  <div class="wrap">
    <a class="brand" href="/"><span class="logo">⌨</span> AiKeyBot</a>
    <nav class="top">
      <a href="#features">Возможности</a>
      <a href="#how">Как начать</a>
      <a href="#pro">Тарифы</a>
      <a href="#faq">FAQ</a>
      <a href="__MANUAL_URL__">Инструкция</a>
      <a href="#download">Скачать</a>
    </nav>
  </div>
</header>
<div class="legal-strip" aria-label="Правовые документы">
  <div class="wrap">
    <strong>Документы:</strong>
    <a href="/legal/public-offer">Публичная оферта</a> ·
    <a href="/legal/privacy-policy">Политика обработки ПДн</a> ·
    <a href="/legal/consent-personal-data">Согласие на обработку ПДн</a>
  </div>
</div>

<main>
  <section class="hero">
    <div class="wrap hero-grid">
      <div>
        <span class="pill">Android · без аккаунта · PRO от 100 ₽</span>
        <h1>Клавиатура, которая пишет за вас — и не мешает</h1>
        <p class="lead">
          AiKeyBot исправляет опечатки, подсказывает слова, понимает свайп, работает
          на десяти языках и подставляет готовые команды вроде <code>/fiat</code> или
          <code>/ip 8.8.8.8</code>. А когда нужно — переписывает текст в вашем стиле
          и отвечает на входящие.
        </p>
        <div class="hero-actions">
          __DOWNLOAD__
          <a class="guide-link" href="__MANUAL_URL__">📖 Инструкция</a>
        </div>
        <p class="meta">__DOWNLOAD_NOTE__</p>
      </div>
      <div class="device" aria-hidden="true">
        <div class="screen">
          <div class="strip"><span>📄 Шаблон</span><span>🌐 RU</span></div>
          <div class="chat">
            <div class="bubble">Привет! Во сколько встречаемся?</div>
            <div class="bubble out">Привет! Давай в 19:00 👍</div>
          </div>
          <div class="kb">
            <div class="row"><span>й</span><span>ц</span><span>у</span><span>к</span><span>е</span><span>н</span><span>г</span><span>ш</span><span>щ</span><span>з</span></div>
            <div class="row"><span>ф</span><span>ы</span><span>в</span><span>а</span><span>п</span><span>р</span><span>о</span><span>л</span><span>д</span><span>ж</span></div>
            <div class="row"><span>я</span><span>ч</span><span>с</span><span>м</span><span>и</span><span>т</span><span>ь</span><span>б</span><span>ю</span></div>
            <div class="row"><span>?123</span><span class="accent">🌐</span><span>,</span><span class="wide">пробел</span><span>.</span><span>↵</span></div>
          </div>
        </div>
      </div>
    </div>
  </section>

  <section id="features">
    <div class="wrap">
      <h2>Что умеет клавиатура</h2>
      <p class="sub">Всё работает локально там, где это возможно: без сети и без токенов.</p>
      <div class="grid">
        <div class="card"><span class="ico">✍️</span><h3>Автозамена опечаток</h3><p>Мягкая: исправление предлагается в ленте подсказок, замена — по нажатию. Словарь на устройстве.</p></div>
        <div class="card"><span class="ico">💡</span><h3>Подсказки слов</h3><p>Учитывают регистр: начали с заглавной — варианты тоже с заглавной. Капс — капсом.</p></div>
        <div class="card"><span class="ico">〰️</span><h3>Свайп-набор</h3><p>Скольжение по клавишам с прозрачным следом пальца, как в Gboard. Словарь — по текущему языку.</p></div>
        <div class="card"><span class="ico">🌍</span><h3>10 раскладок</h3><p>Русский, английский, немецкий, французский, испанский, итальянский, португальский, польский, турецкий, украинский. Акценты — на долгом нажатии.</p></div>
        <div class="card"><span class="ico">📄</span><h3>13 встроенных команд</h3><p><code>/crypto</code>, <code>/fiat</code>, <code>/ip</code>, <code>/tech</code>, <code>/games</code>, <code>/country</code> и другие — данные из открытых API, без нейросети и без подписки.</p></div>
        <div class="card"><span class="ico">✏️</span><h3>Свои шаблоны и промпты</h3><p>Команда подставляет текст или отправляет инструкцию в AI. До 20 шаблонов, синхронизация с ботом.</p></div>
        <div class="card"><span class="ico">🎙️</span><h3>Голосовая диктовка</h3><p>Whisper: убирает «эээ», расставляет пунктуацию и подходящие эмодзи.</p></div>
        <div class="card"><span class="ico">🪄</span><h3>Стили и перевод</h3><p>Переписать текст деловым, дружелюбным или своим стилем. Перевод на десятки языков.</p></div>
        <div class="card"><span class="ico">🔒</span><h3>Приватность под контролем</h3><p>Чтение сообщений из мессенджеров — отдельным тумблером, по умолчанию можно выключить. Во время набора перехват на паузе.</p></div>
      </div>
    </div>
  </section>

  <section id="how">
    <div class="wrap">
      <h2>Как начать</h2>
      <p class="sub">Три шага, никаких аккаунтов и регистраций.</p>
      <div class="steps grid">
        <div class="card step"><h3>Установите APK</h3><p>Скачайте файл и откройте его. Android спросит разрешение на установку из этого источника — разрешите один раз.</p></div>
        <div class="card step"><h3>Включите клавиатуру</h3><p>Настройки → Язык и ввод → Виртуальная клавиатура → AiKeyBot. Персональный ключ устройства выдаётся автоматически.</p></div>
        <div class="card step"><h3>Пользуйтесь</h3><p>Долгое нажатие на 🌐 открывает настройки. Там же — языки, тумблеры, шаблоны и подписка.</p></div>
      </div>
    </div>
  </section>

  <section id="pro">
    <div class="wrap">
      <h2>Тарифы</h2>
      <p class="sub">Подписка привязана к устройству, а не к аккаунту. Оплаченные дни не сгорают.</p>
      <div class="prices">
        <div class="card price">
          <h3>START <span class="amount">0 ₽</span></h3>
          <ul>
            <li>Автозамена, подсказки, свайп</li>
            <li>10 языков и словари</li>
            <li>Встроенные команды (/crypto, /fiat, /ip…)</li>
            <li>Проверка орфографии</li>
            <li>Свои текстовые шаблоны</li>
          </ul>
        </div>
        <div class="card price pro">
          <h3>PRO <span class="amount">100 ₽ / мес</span></h3>
          <ul>
            <li>Всё из START</li>
            <li>Голосовая диктовка Whisper</li>
            <li>Стили Tone of Voice и перевод</li>
            <li>Умные ответы на входящие</li>
            <li>Промпт-шаблоны с ответом AI</li>
            <li>Или 1000 ₽ за год</li>
          </ul>
        </div>
      </div>
    </div>
  </section>

  <section id="faq">
    <div class="wrap">
      <h2>Частые вопросы</h2>
      <p class="sub">Если ответа нет — загляните в <a href="__MANUAL_URL__">инструкцию</a>.</p>

      <details><summary>Где скачать приложение?</summary>
        <p>Основной канал — <b>RuStore</b>. Пока приложение там не опубликовано (или если магазин недоступен), на этой странице лежит APK: он всегда свежий, подписан нашим ключом и ставится поверх прошлой версии.</p></details>
      <details><summary>Почему приложения нет в Google Play?</summary>
        <p>AiKeyBot использует службу доступности для чтения входящих сообщений — политика Play такие клавиатуры ограничивает. Основной магазин для приложения — RuStore, а APK здесь — запасной и начальный вариант установки.</p></details>
      <details><summary>Безопасно ли устанавливать APK не из магазина?</summary>
        <p>Сборка подписана постоянным ключом, а сервер отдаёт её напрямую с aikeybot.ru. Никаких сторонних источников и «сборщиков» — только наш сервер.</p></details>
      <details><summary>Клавиатура читает мои сообщения?</summary>
        <p>Только если вы сами включили перехват. Он отключается одним тумблером: тогда служба доступности не читает переписку, а уже захваченное стирается. Во время набора перехват на паузе.</p></details>
      <details><summary>Какие языки поддерживаются?</summary>
        <p>Десять: русский, английский, немецкий, французский, испанский, итальянский, португальский, польский, турецкий и украинский. Для остальных языков словарь скачивается по кнопке в настройках (≈260 КБ на язык).</p></details>
      <details><summary>Работает ли без интернета?</summary>
        <p>Да: подсказки, автозамена, свайп, шаблоны с готовым текстом и встроенные команды кэшируются. Для AI-функций и голоса нужна сеть.</p></details>
      <details><summary>Что даёт подписка PRO?</summary>
        <p>Голосовую диктовку, стили, перевод, умные ответы и промпт-шаблоны. Она привязана к устройству: 100 ₽ в месяц или 1000 ₽ в год, оплата в приложении, код восстановления на случай переустановки.</p></details>
      <details><summary>Как обновиться на новую версию?</summary>
        <p>Скачайте новый APK с этой страницы и установите поверх старого — данные и подписка сохраняются. Сборка всегда подписана тем же ключом.</p></details>
      <details><summary>Почему клавиатура просит какие-то разрешения?</summary>
        <p>Микрофон — для диктовки, служба доступности — для подсказок по входящим (можно не включать), интернет — для AI, словарей и шаблонов.</p></details>
    </div>
  </section>

  <section id="download">
    <div class="wrap">
      <div class="download-box">
        <div>
          <h2>Скачать AiKeyBot</h2>
          <p class="meta">__DOWNLOAD_NOTE__</p>
          <p class="meta">__STORENOTE__</p>
        </div>
        <div class="hero-actions" style="margin:0">
          __DOWNLOAD__
        </div>
      </div>
    </div>
  </section>
</main>

<footer class="site">
  <div class="wrap">
    <span>© __YEAR__ AiKeyBot · версия __VERSION__</span>
    <span>
      <a href="__MANUAL_URL__">Инструкция</a> ·
      <a href="/legal">Документы</a> ·
      <a href="/legal/public-offer">Оферта</a> ·
      <a href="/legal/dictionaries">Лицензии и словари</a> ·
      <a href="mailto:vkmoto@gmail.com">vkmoto@gmail.com</a> ·
      <a href="tel:+79384044419">+7 938 404-44-19</a> ·
      <a href="#faq">FAQ</a>
    </span>
    <span class="legal-seller">
      Продавец: Сухомлин Владимир Александрович, самозанятый (НПД), ИНН 230402870440,
      г. Геленджик
    </span>
  </div>
</footer>
</body>
</html>
"""

def render_legal(title: str, body_html: str, canonical: str = "") -> str:
    """Страница юридического документа (без оглавления, со ссылкой на индекс)."""
    return (
        _LEGAL_PAGE.replace("__CSS__", _CSS)
        .replace("__TITLE__", html.escape(title))
        .replace("__BODY__", body_html)
        .replace("__YEAR__", str(datetime.now().year))
        .replace("__CANONICAL__", html.escape(canonical, quote=True))
    )


def render_legal_index(
    items: list[tuple[str, str]],
    extra_body: str = "",
    canonical: str = "",
) -> str:
    """Индекс документов: список ссылок и дополнительный блок (словари)."""
    rows = "".join(
        f'<li><a href="/legal/{html.escape(slug, quote=True)}">{html.escape(title)}</a></li>'
        for slug, title in items
    )
    body = (
        "<h1>Правовая информация</h1>"
        "<p>Документы, которые действуют для приложения AiKeyBot, сайта и Telegram-бота.</p>"
        f'<ul class="legal-index">{rows}</ul>'
        f"{extra_body}"
    )
    return render_legal("Правовая информация AiKeyBot", body, canonical=canonical)


_BOT_PAGE = """<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>AiKeyBot — машиночитаемое описание</title>
<meta name="description" content="Факты об AiKeyBot для поисковых систем и AI-ассистентов: функции, тарифы, установка, официальные ссылки." />
<meta name="robots" content="index,follow,max-snippet:-1,max-image-preview:large" />
<link rel="canonical" href="__CANONICAL__" />
<link rel="alternate" type="text/markdown" href="/bots.md" title="Markdown version" />
<link rel="alternate" type="text/plain" href="/llms.txt" title="LLM brief" />
<script type="application/ld+json">__JSONLD__</script>
<style>__CSS__</style>
</head>
<body>
<header class="site">
  <div class="wrap">
    <a class="brand" href="/"><span class="logo">⌨</span> AiKeyBot</a>
    <nav class="top">
      <a href="/">На главную</a>
      <a href="/manual">Инструкция</a>
      <a href="/legal">Документы</a>
      <a href="/bots.md">Markdown</a>
    </nav>
  </div>
</header>
<main class="doc">
  <div class="wrap">
    <article class="card">__BODY__</article>
  </div>
</main>
<footer class="site">
  <div class="wrap">
    <span>© __YEAR__ AiKeyBot</span>
    <span><a href="/">На главную</a> · <a href="/llms.txt">llms.txt</a> · <a href="/sitemap.xml">sitemap</a></span>
  </div>
</footer>
</body>
</html>
"""


def render_bot_page(body_html: str, canonical: str, jsonld: str) -> str:
    """Human/robot-readable HTML page; same facts as /bots.md."""
    return (
        _BOT_PAGE.replace("__CSS__", _CSS)
        .replace("__BODY__", body_html)
        .replace("__CANONICAL__", html.escape(canonical, quote=True))
        .replace("__JSONLD__", jsonld)
        .replace("__YEAR__", str(datetime.now().year))
    )


_LEGAL_PAGE = """<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>__TITLE__ — AiKeyBot</title>
<link rel="canonical" href="__CANONICAL__" />
<link rel="alternate" type="text/plain" href="/llms.txt" title="LLM brief" />
<style>__CSS__</style>
</head>
<body>
<header class="site">
  <div class="wrap">
    <a class="brand" href="/"><span class="logo">⌨</span> AiKeyBot</a>
    <nav class="top">
      <a href="/">← На главную</a>
      <a href="/manual">Инструкция</a>
      <a href="/legal">Документы</a>
    </nav>
  </div>
</header>
<main class="doc">
  <div class="wrap">
    <article class="card">__BODY__</article>
  </div>
</main>
<footer class="site">
  <div class="wrap">
    <span>© __YEAR__ AiKeyBot</span>
    <span><a href="/">На главную</a> · <a href="/legal">Документы</a></span>
    <span class="legal-seller">
      Продавец: Сухомлин Владимир Александрович, самозанятый (НПД), ИНН 230402870440,
      г. Геленджик · <a href="mailto:vkmoto@gmail.com">vkmoto@gmail.com</a> ·
      <a href="tel:+79384044419">+7 938 404-44-19</a>
    </span>
  </div>
</footer>
</body>
</html>
"""

_GUIDE_PAGE = """<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>Инструкция AiKeyBot</title>
<meta name="description" content="Пошаговая инструкция AiKeyBot: установка APK, включение клавиатуры, подсказки, языки, шаблоны, оплата PRO." />
<link rel="canonical" href="__CANONICAL__" />
<link rel="alternate" type="text/plain" href="/llms.txt" title="LLM brief" />
<style>__CSS__</style>
</head>
<body>
<header class="site">
  <div class="wrap">
    <a class="brand" href="/"><span class="logo">⌨</span> AiKeyBot</a>
    <nav class="top">
      <a href="/">← На главную</a>
      <a href="/#features">Возможности</a>
      <a href="/#faq">FAQ</a>
    </nav>
  </div>
</header>
<main class="wrap guide">
  <nav class="toc"><h2>Содержание</h2>__TOC__</nav>
  <article class="card">__BODY__</article>
</main>
<footer class="site">
  <div class="wrap">
    <span>© __YEAR__ AiKeyBot</span>
    <span><a href="/">На главную</a> · <a href="/manual">Инструкция</a> · <a href="/legal">Документы</a></span>
  </div>
</footer>
</body>
</html>
"""
