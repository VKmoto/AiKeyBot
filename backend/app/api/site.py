"""Страница продукта, инструкция и раздача APK с нашего сервера."""
from __future__ import annotations

import logging
from pathlib import Path

from fastapi import APIRouter, HTTPException, status
from fastapi.responses import FileResponse, HTMLResponse

from app.core.config import settings
from app.services import app_release, landing, markdown_lite

logger = logging.getLogger("aikeybot.site")

#: Страницы сайта (без префикса /api).
router = APIRouter(tags=["Site"])
#: JSON для клиентов и мониторинга.
app_router = APIRouter(prefix="/app", tags=["App"])


def manual_path() -> Path | None:
    """Ищем MANUAL.md: настройка, путь в контейнере, корень репозитория."""
    candidates: list[Path] = []
    if settings.MANUAL_PATH.strip():
        candidates.append(Path(settings.MANUAL_PATH.strip()))
    candidates.extend(
        [
            Path("/app/MANUAL.md"),
            Path(__file__).resolve().parents[3] / "MANUAL.md",
            Path.cwd() / "MANUAL.md",
        ]
    )
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    return None


@router.get("/", response_class=HTMLResponse, include_in_schema=False)
async def landing_page() -> HTMLResponse:
    """Лендинг: описание, возможности, FAQ, кнопка скачивания."""
    release = await app_release.latest_release()
    return HTMLResponse(landing.render_landing(release))


@router.get("/manual", response_class=HTMLResponse, include_in_schema=False)
async def manual_page() -> HTMLResponse:
    """Инструкция из MANUAL.md, отрендеренная в HTML."""
    path = manual_path()
    if path is None:
        logger.warning("MANUAL.md не найден — отдаём страницу с ссылкой на GitHub")
        return HTMLResponse(landing.render_missing_manual(), status_code=404)
    try:
        text = path.read_text(encoding="utf-8")
    except OSError as exc:
        logger.warning("Не удалось прочитать %s: %s", path, exc)
        return HTMLResponse(landing.render_missing_manual(), status_code=500)
    return HTMLResponse(landing.render_manual(markdown_lite.render(text)))


@router.get("/download/apk", include_in_schema=False)
async def download_apk() -> FileResponse:
    """Отдаёт последнюю сборку: забирает с GitHub и кэширует на сервере."""
    resolved = await app_release.ensure_apk()
    if resolved is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=(
                "Сборка ещё не готова: сервер не успел скачать её с GitHub. "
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


@app_router.get("/latest")
async def latest_apk() -> dict:
    """Сведения о последней сборке для лендинга и внешнего мониторинга."""
    release = await app_release.latest_release()
    cached = app_release.cached_release()
    return {
        "available": release is not None,
        "cached": app_release.has_cached_apk(),
        "version": release.version if release else None,
        "size": release.size if release else 0,
        "updated_at": release.updated_at if release else None,
        "download_url": "/download/apk" if release else None,
        "github": f"https://github.com/{settings.GITHUB_REPO.strip().strip('/')}",
        "cached_version": cached.version if cached else None,
    }
