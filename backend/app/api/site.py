"""Страница продукта, инструкция и раздача APK с нашего сервера."""
from __future__ import annotations

import logging
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.responses import FileResponse, HTMLResponse

from app.api import security
from app.core.config import settings
from app.services import app_release, landing, markdown_lite

logger = logging.getLogger("aikeybot.site")

#: Страницы сайта (без префикса /api).
router = APIRouter(tags=["Site"])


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
    return HTMLResponse(landing.render_landing(release, available=available))


@router.get("/manual", response_class=HTMLResponse, include_in_schema=False)
async def manual_page() -> HTMLResponse:
    """Инструкция пользователя: USER_GUIDE.md, отрендеренный в HTML."""
    path = guide_path()
    if path is None:
        logger.warning("USER_GUIDE.md не найден — отдаём заглушку")
        return HTMLResponse(landing.render_missing_guide(), status_code=404)
    try:
        text = path.read_text(encoding="utf-8")
    except OSError as exc:
        logger.warning("Не удалось прочитать %s: %s", path, exc)
        return HTMLResponse(landing.render_missing_guide(), status_code=500)
    return HTMLResponse(
        landing.render_user_guide(
            markdown_lite.render(text),
            markdown_lite.toc(text, level=2),
        )
    )


#: Slug -> (файл, заголовок). Только эти документы отдаём на сайте.
LEGAL_DOCS: dict[str, tuple[str, str]] = {
    "privacy-policy": ("privacy-policy.md", "Политика конфиденциальности"),
    "terms-of-use": ("terms-of-use.md", "Пользовательское соглашение"),
    "consent-personal-data": ("consent-personal-data.md", "Согласие на обработку персональных данных"),
    "payment-refund": ("payment-refund.md", "Оплата, подписка и возврат"),
    "ai-notice": ("ai-notice.md", "Использование искусственного интеллекта"),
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


@router.get("/legal", response_class=HTMLResponse, include_in_schema=False)
async def legal_index() -> HTMLResponse:
    """Индекс юридических документов."""
    items = [(slug, title) for slug, (_, title) in LEGAL_DOCS.items()]
    return HTMLResponse(landing.render_legal_index(items))


@router.get("/legal/{slug}", response_class=HTMLResponse, include_in_schema=False)
async def legal_document(slug: str) -> HTMLResponse:
    """Юридический документ из каталога legal/."""
    entry = LEGAL_DOCS.get(slug)
    if entry is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Документ не найден")
    filename, title = entry
    directory = legal_dir()
    path = (directory / filename) if directory is not None else None
    if path is None or not path.is_file():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Документ не найден")
    text = path.read_text(encoding="utf-8")
    return HTMLResponse(landing.render_legal(title, markdown_lite.render(text)))


@router.get(
    "/download/apk",
    include_in_schema=False,
    dependencies=[Depends(security.rate_limit("apk", 30))],
)
async def download_apk() -> FileResponse:
    """Отдаёт последнюю сборку: сервер забирает и кэширует её у себя."""
    resolved = await app_release.ensure_apk()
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
            "Cache-Control": "public, max-age=300",
            "X-Apk-Version": release.version,
        },
    )
