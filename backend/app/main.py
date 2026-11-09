import asyncio
import logging
from collections import OrderedDict
from contextlib import asynccontextmanager
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from aiogram.types import Update
from app.core.config import settings
from sqlalchemy import text

from app.core.db import engine, init_db
from app.bot.bot import bot, dp
from app.api.keyboard import public_router as keyboard_public_router
from app.api.keyboard import router as keyboard_router
from app.api.payments import router as payments_router
from app.api.site import router as site_router
from app.services import app_release

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("aikeybot")

# Защита от повторной доставки одного и того же обновления Telegram.
# Если обработчик упадёт и Telegram повторит запрос — ответы не продублируются.
_seen_update_ids: "OrderedDict[int, None]" = OrderedDict()
_SEEN_UPDATES_LIMIT = 2000


def _is_duplicate_update(update_id: int) -> bool:
    if update_id in _seen_update_ids:
        return True
    _seen_update_ids[update_id] = None
    if len(_seen_update_ids) > _SEEN_UPDATES_LIMIT:
        _seen_update_ids.popitem(last=False)
    return False


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("Initializing Database...")
    await init_db()

    # Заранее забираем последний APK с GitHub: кнопка «Скачать» не должна ждать
    # первого клика. Задача фоновая — старт сервиса она не задерживает.
    apk_task = asyncio.create_task(app_release.prefetch_loop())

    logger.info("Starting Telegram Bot...")
    polling_task: asyncio.Task | None = None
    if bot:
        if settings.WEBHOOK_URL:
            webhook_full_url = f"{settings.WEBHOOK_URL}{settings.WEBHOOK_PATH}"
            logger.info(f"Setting Telegram Webhook to: {webhook_full_url}")
            await bot.set_webhook(
                url=webhook_full_url,
                secret_token=settings.WEBHOOK_SECRET,
                drop_pending_updates=True
            )
        elif settings.APP_ENV != "testing":
            logger.info("Development Mode: Launching background polling...")
            polling_task = asyncio.create_task(dp.start_polling(bot))

    yield

    logger.info("Shutting down AiKeyBot Gateway...")
    apk_task.cancel()
    try:
        await apk_task
    except asyncio.CancelledError:
        pass
    if bot:
        if polling_task is not None:
            polling_task.cancel()
            try:
                await polling_task
            except asyncio.CancelledError:
                pass
        if settings.WEBHOOK_URL:
            await bot.delete_webhook()
        await bot.session.close()


app = FastAPI(
    title="AiKeyBot Gateway",
    version="0.22.1",
    description="Unified API Gateway for Android Keyboard and Telegram Business Secretary Bot",
    lifespan=lifespan
)

# Подключение роутеров клавиатуры и платежей
app.include_router(keyboard_public_router, prefix="/api/v1")
app.include_router(keyboard_router, prefix="/api/v1")
app.include_router(payments_router, prefix="/api/v1")
# Страница продукта, инструкция и раздача APK (живут на нашем сервере).
app.include_router(site_router)


@app.post(settings.WEBHOOK_PATH)
async def telegram_webhook(request: Request):
    """Вебхук для приема обновлений Telegram Business (прод — VPS в Docker)"""
    if bot:
        secret_header = request.headers.get("X-Telegram-Bot-Api-Secret-Token")
        if settings.WEBHOOK_SECRET and secret_header != settings.WEBHOOK_SECRET:
            return JSONResponse(status_code=403, content={"status": "forbidden"})

        update_dict = await request.json()
        update_id = update_dict.get("update_id")

        # Повторная доставка того же обновления — молча подтверждаем и не обрабатываем.
        if isinstance(update_id, int) and _is_duplicate_update(update_id):
            logger.info("Повторное обновление %s проигнорировано", update_id)
            return {"status": "ok"}

        try:
            update = Update.model_validate(update_dict, context={"bot": bot})
            await dp.feed_update(bot, update)
        except Exception:
            # Всегда отвечаем 200: иначе Telegram повторяет доставку и ответы дублируются.
            logger.exception("Ошибка обработки обновления %s", update_id)
    return {"status": "ok"}


@app.get("/health")
async def health_check():
    """Liveness: процесс жив. Не проверяет зависимости — для этого /ready."""
    return {"status": "ok", "env": settings.APP_ENV}


@app.get("/ready")
async def readiness_check():
    """Readiness: БД отвечает, Redis (если настроен) доступен, AI сконфигурирован."""
    checks: dict[str, str] = {}
    healthy = True

    try:
        async with engine.connect() as connection:
            await connection.execute(text("SELECT 1"))
        checks["database"] = "ok"
    except Exception:  # noqa: BLE001 — readiness должна вернуть 503, а не 500
        logger.exception("Readiness: база данных недоступна")
        checks["database"] = "error"
        healthy = False

    redis_url = settings.redis_url.strip()
    if redis_url:
        try:
            from urllib.parse import urlsplit

            from redis.asyncio import Redis

            # Проверяем URL заранее: urlsplit даёт понятную ошибку без пароля,
            # а Redis.from_url на кривом порту бросает ValueError с фрагментом URL.
            parsed = urlsplit(redis_url)
            _ = parsed.port  # ValueError, если порт не число
            if parsed.scheme not in ("redis", "rediss"):
                raise ValueError("схема должна быть redis:// или rediss://")
            client = Redis.from_url(
                redis_url,
                socket_connect_timeout=0.5,
                socket_timeout=0.5,
            )
            try:
                await client.ping()
                checks["redis"] = "ok"
            finally:
                await client.aclose()
        except ValueError:
            # Сообщение без значения: в REDIS_URL может быть пароль.
            logger.warning(
                "Readiness: REDIS_URL имеет неверный формат; "
                "ожидается redis://[:password@]host:6379/0"
            )
            checks["redis"] = "invalid"
            if settings.REDIS_REQUIRED:
                healthy = False
        except Exception:  # noqa: BLE001
            logger.warning("Readiness: Redis недоступен (rate limit работает из памяти)")
            checks["redis"] = "unavailable"
            if settings.REDIS_REQUIRED:
                healthy = False
    else:
        checks["redis"] = "disabled"

    checks["ai"] = "ok" if settings.AI_API_KEY else "not_configured"

    payload = {"status": "ok" if healthy else "error", "checks": checks}
    return JSONResponse(status_code=200 if healthy else 503, content=payload)
