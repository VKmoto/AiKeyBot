"""Последняя сборка APK: забираем её из GitHub Releases и кэшируем на сервере.

Никаких изменений на GitHub не делаем — только читаем публичный релиз.
Кэш нужен по двум причинам: не дёргать GitHub API на каждый заход и уметь отдать
APK, даже если GitHub временно недоступен.
"""
from __future__ import annotations

import asyncio
import json
import logging
import time
from dataclasses import dataclass
from pathlib import Path

import aiofiles
import httpx

from app.core.config import settings

logger = logging.getLogger("aikeybot.release")

GITHUB_API = "https://api.github.com"
#: Как часто перепроверяем, не вышел ли новый релиз.
CACHE_TTL_SECONDS = 15 * 60
FETCH_TIMEOUT_SECONDS = 10
DOWNLOAD_TIMEOUT_SECONDS = 180

_lock = asyncio.Lock()


@dataclass(frozen=True)
class ApkRelease:
    """Метаданные последней сборки."""

    version: str
    tag: str
    size: int
    updated_at: str
    download_url: str
    #: id ассета нужен для приватных репозиториев: файл качается через API с токеном.
    asset_id: int = 0


def cache_dir() -> Path:
    configured = settings.APK_CACHE_DIR.strip()
    if configured:
        return Path(configured)
    return Path(__file__).resolve().parent.parent / "data" / "apk"


def apk_path() -> Path:
    return cache_dir() / "aikeybot.apk"


def meta_path() -> Path:
    return cache_dir() / "meta.json"


# ---------------------------------------------------------
# Чистые функции (покрыты тестами)
# ---------------------------------------------------------

def pick_apk_asset(assets: list[dict], preferred_name: str = "") -> dict | None:
    """Выбирает APK из ассетов релиза: сначала по имени, иначе первый .apk."""
    apks = [
        asset
        for asset in assets
        if str(asset.get("name", "")).lower().endswith(".apk")
    ]
    if not apks:
        return None
    if preferred_name:
        for asset in apks:
            if asset.get("name") == preferred_name:
                return asset
    return apks[0]


def release_from_github(release: dict, preferred_name: str = "") -> ApkRelease | None:
    """Превращает ответ GitHub в [ApkRelease]; None, если APK в релизе нет."""
    asset = pick_apk_asset(release.get("assets") or [], preferred_name)
    if asset is None:
        return None
    asset_id = int(asset.get("id") or 0)
    browser_url = asset.get("browser_download_url") or ""
    repo = settings.GITHUB_REPO.strip().strip("/")
    if asset_id and settings.GITHUB_TOKEN.strip() and repo:
        # Приватный репозиторий: browser_download_url без авторизации отдаст 404.
        url = f"{GITHUB_API}/repos/{repo}/releases/assets/{asset_id}"
    else:
        url = browser_url
    if not url:
        return None
    tag = str(release.get("tag_name") or "")
    version = tag.lstrip("vV") or str(release.get("name") or "0.0.0")
    return ApkRelease(
        version=version,
        tag=tag,
        size=int(asset.get("size") or 0),
        updated_at=str(
            asset.get("updated_at")
            or release.get("published_at")
            or release.get("created_at")
            or ""
        ),
        download_url=url,
        asset_id=asset_id,
    )


def is_fresh(checked_at: float, now: float | None = None) -> bool:
    return (now if now is not None else time.time()) - checked_at < CACHE_TTL_SECONDS


# ---------------------------------------------------------
# Кэш на диске
# ---------------------------------------------------------

def _read_meta() -> dict | None:
    try:
        return json.loads(meta_path().read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


def _write_meta(release: ApkRelease, checked_at: float) -> None:
    cache_dir().mkdir(parents=True, exist_ok=True)
    meta_path().write_text(
        json.dumps(
            {
                "version": release.version,
                "tag": release.tag,
                "size": release.size,
                "updated_at": release.updated_at,
                "download_url": release.download_url,
                "asset_id": release.asset_id,
                "checked_at": checked_at,
            },
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )


def _release_from_meta(meta: dict) -> ApkRelease | None:
    if not meta.get("download_url"):
        return None
    return ApkRelease(
        version=str(meta.get("version") or "0.0.0"),
        tag=str(meta.get("tag") or ""),
        size=int(meta.get("size") or 0),
        updated_at=str(meta.get("updated_at") or ""),
        download_url=str(meta["download_url"]),
        asset_id=int(meta.get("asset_id") or 0),
    )


def cached_release() -> ApkRelease | None:
    """Метаданные из кэша без обращения к сети (для страницы продукта)."""
    meta = _read_meta()
    if meta is None:
        return None
    return _release_from_meta(meta)


def has_cached_apk() -> bool:
    path = apk_path()
    return path.is_file() and path.stat().st_size > 0


# ---------------------------------------------------------
# GitHub
# ---------------------------------------------------------

def _github_headers() -> dict[str, str]:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "AiKeyBot/1.0 (+https://aikeybot.ru)",
    }
    if settings.GITHUB_TOKEN.strip():
        headers["Authorization"] = f"Bearer {settings.GITHUB_TOKEN.strip()}"
    return headers


async def _fetch_release() -> ApkRelease | None:
    repo = settings.GITHUB_REPO.strip().strip("/")
    if not repo:
        return None

    urls = [
        f"{GITHUB_API}/repos/{repo}/releases/latest",
        # Запасной путь: у сборок из main может быть отдельный тег "latest".
        f"{GITHUB_API}/repos/{repo}/releases/tags/latest",
    ]
    async with httpx.AsyncClient(timeout=FETCH_TIMEOUT_SECONDS) as client:
        for url in urls:
            try:
                response = await client.get(url, headers=_github_headers())
                if response.status_code != 200:
                    continue
                release = release_from_github(
                    response.json(), settings.APK_ASSET_NAME
                )
                if release is not None:
                    return release
            except (httpx.HTTPError, ValueError) as exc:
                logger.warning("Не удалось получить релиз %s: %s", url, exc)
    return None


async def latest_release(force: bool = False) -> ApkRelease | None:
    """Последний релиз: из кэша, если свежий, иначе с GitHub (с откатом на кэш)."""
    meta = _read_meta()
    if not force and meta and is_fresh(float(meta.get("checked_at") or 0)):
        cached = _release_from_meta(meta)
        if cached is not None:
            return cached

    release = await _fetch_release()
    if release is not None:
        # Метаданные пишет только ensure_apk после успешного скачивания.
        # Иначе упавший download оставляет новый version при старом файле.
        return release

    # GitHub недоступен — отдаём то, что уже знаем.
    return _release_from_meta(meta) if meta else None


# ---------------------------------------------------------
# Скачивание
# ---------------------------------------------------------

async def _download(release: ApkRelease, target: Path) -> bool:
    tmp = target.with_suffix(".part")
    try:
        async with httpx.AsyncClient(
            timeout=DOWNLOAD_TIMEOUT_SECONDS, follow_redirects=True
        ) as client:
            headers = {"User-Agent": "AiKeyBot/1.0"}
            if settings.GITHUB_TOKEN.strip():
                headers["Authorization"] = f"Bearer {settings.GITHUB_TOKEN.strip()}"
                headers["Accept"] = "application/octet-stream"
            async with client.stream(
                "GET", release.download_url, headers=headers
            ) as response:
                response.raise_for_status()
                async with aiofiles.open(tmp, "wb") as file:
                    async for chunk in response.aiter_bytes(64 * 1024):
                        await file.write(chunk)

        size = tmp.stat().st_size
        if size <= 0 or (release.size > 0 and size != release.size):
            raise ValueError(f"ожидали {release.size} байт, получили {size}")
        tmp.replace(target)
        return True
    except (httpx.HTTPError, OSError, ValueError) as exc:
        logger.warning("Не удалось скачать APK %s: %s", release.download_url, exc)
        tmp.unlink(missing_ok=True)
        return False


async def ensure_apk(force: bool = False) -> tuple[Path, ApkRelease] | None:
    """Гарантирует, что на диске лежит свежий APK. Возвращает путь и метаданные."""
    async with _lock:
        release = await latest_release(force=force)
        if release is None:
            cached = cached_release()
            if has_cached_apk() and cached is not None:
                return apk_path(), cached
            return None

        meta = _read_meta() or {}
        up_to_date = (
            has_cached_apk()
            and apk_path().stat().st_size == release.size
            and meta.get("version") == release.version
            and int(meta.get("size") or 0) == release.size
            and meta.get("updated_at") == release.updated_at
        )

        if not up_to_date or force:
            target = apk_path()
            target.parent.mkdir(parents=True, exist_ok=True)
            if not await _download(release, target):
                cached = cached_release()
                if has_cached_apk() and cached is not None:
                    return apk_path(), cached
                return None

        _write_meta(release, time.time())
        return apk_path(), release


async def prefetch_loop(interval_hours: int | None = None) -> None:
    """Фоновое обновление APK: сразу при старте и далее раз в N часов.

    Нужно, чтобы кнопка «Скачать» не ждала первого клика: файл уже лежит на сервере.
    Ошибки (нет токена, GitHub недоступен, нет релиза) только логируются —
    сервис продолжает работать, а страница честно показывает состояние.
    """
    interval = (interval_hours or settings.APK_REFRESH_HOURS) * 3600
    while True:
        try:
            resolved = await ensure_apk()
            if resolved is not None:
                path, release = resolved
                logger.info(
                    "APK готов: версия %s, %s байт, файл %s",
                    release.version,
                    path.stat().st_size,
                    path,
                )
            else:
                logger.warning(
                    "APK не получен: проверьте GITHUB_TOKEN, наличие релиза и имя ассета %s",
                    settings.APK_ASSET_NAME,
                )
        except asyncio.CancelledError:
            raise
        except Exception:  # noqa: BLE001 — фоновая задача не должна ронять сервис
            logger.exception("Фоновое обновление APK упало")
        await asyncio.sleep(interval)
