import asyncio
import json
import logging
import time
from contextlib import asynccontextmanager
from uuid import uuid4

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, Response
from sqlalchemy import func, select, text
from sqlalchemy.exc import IntegrityError

from app.core.config import settings
from app.core.db import async_session, engine, init_db
from app.core.logging import request_id_var, setup_logging
from app.api import security
from app.core.metrics import record_request, render_metrics
from app.models.database import OutboxMessage, TelegramUpdate, utcnow
from app.bot.bot import bot, dp
from app.api.keyboard import public_router as keyboard_public_router
from app.api.keyboard import router as keyboard_router
from app.api.payments import router as payments_router
from app.api.site import router as site_router
from app.services import app_release

setup_logging()
logger = logging.getLogger("aikeybot")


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
    version="0.29.10",
    description="Unified API Gateway for Android Keyboard and Telegram Business Secretary Bot",
    lifespan=lifespan
)

# CORS нужен только браузерным страницам (лендинг/доки); нативные приложения
# CORS не используют. Список origin задаётся через CORS_ORIGINS.
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.cors_origins_list,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=[
        "Content-Type",
        "X-API-Key",
        "X-Device-Id",
        "Authorization",
        "X-Request-ID",
        "X-Metrics-Token",
    ],
    allow_credentials=False,
    max_age=600,
)


@app.middleware("http")
async def security_headers(request: Request, call_next):
    response = await call_next(request)
    security.apply_security_headers(request, response)
    return response


# Подключение роутеров клавиатуры и платежей
app.include_router(keyboard_public_router, prefix="/api/v1")
app.include_router(keyboard_router, prefix="/api/v1")
app.include_router(payments_router, prefix="/api/v1")
# Страница продукта, инструкция и раздача APK (живут на нашем сервере).
app.include_router(site_router)


@app.post(settings.WEBHOOK_PATH)
async def telegram_webhook(request: Request):
    """Быстрый ack: сохраняем update в БД, обработку делает отдельный воркер.

    Telegram ждёт ответ пару секунд; AI-ответ может занимать дольше, поэтому
    раньше вебхук обрабатывал update синхронно и Telegram повторял доставку.
    Теперь update попадает в durable-очередь с уникальным update_id.
    """
    if bot is None:
        return {"status": "ok"}

    secret_header = request.headers.get("X-Telegram-Bot-Api-Secret-Token")
    if settings.WEBHOOK_SECRET and secret_header != settings.WEBHOOK_SECRET:
        return JSONResponse(status_code=403, content={"status": "forbidden"})

    try:
        update_dict = await request.json()
    except Exception:  # noqa: BLE001 — битый JSON подтверждаем, чтобы не было шторма
        logger.warning("Вебхук: битый JSON")
        return {"status": "ok"}

    update_id = update_dict.get("update_id")
    if not isinstance(update_id, int):
        logger.warning("Вебхук: нет update_id")
        return {"status": "ok"}

    try:
        async with async_session() as session:
            session.add(
                TelegramUpdate(
                    update_id=update_id,
                    payload=json.dumps(update_dict, ensure_ascii=False),
                )
            )
            await session.commit()
        logger.info("Вебхук: update %s поставлен в очередь", update_id)
    except IntegrityError:
        # Telegram повторил доставку — это нормально, отвечаем 200.
        logger.info("Вебхук: повтор update %s проигнорирован", update_id)
    except Exception:  # noqa: BLE001
        logger.exception("Вебхук: не удалось сохранить update %s", update_id)
        return JSONResponse(status_code=503, content={"status": "retry"})

    return {"status": "ok"}


@app.middleware("http")
async def request_context(request: Request, call_next):
    """request_id, JSON-лог запроса и метрики RED."""
    request_id = request.headers.get("X-Request-ID") or uuid4().hex
    token = request_id_var.set(request_id)
    started = time.perf_counter()
    status_code = 500
    try:
        response = await call_next(request)
        status_code = response.status_code
        response.headers["X-Request-ID"] = request_id
        return response
    except Exception:
        logger.exception("Необработанная ошибка запроса")
        raise
    finally:
        duration = time.perf_counter() - started
        route = request.scope.get("route")
        path = getattr(route, "path", request.url.path)
        record_request(request.method, path, status_code, duration)
        logger.info(
            "request",
            extra={
                "method": request.method,
                "path": path,
                "status": status_code,
                "duration_ms": round(duration * 1000, 1),
            },
        )
        request_id_var.reset(token)


@app.get("/metrics")
async def metrics(request: Request):
    """Prometheus-метрики. Пустой METRICS_TOKEN — только с localhost."""
    expected = settings.METRICS_TOKEN.strip()
    if expected:
        if request.headers.get("X-Metrics-Token") != expected:
            return JSONResponse(status_code=404, content={"detail": "Not found"})
    else:
        host = request.client.host if request.client else ""
        if host not in ("127.0.0.1", "::1", "localhost"):
            return JSONResponse(status_code=404, content={"detail": "Not found"})
    queue_lines = await _queue_metrics()
    return Response(
        content=render_metrics(queue_lines),
        media_type="text/plain; version=0.0.4",
    )


async def _queue_metrics() -> list[str]:
    """Состояние очередей: сколько задач и как долго висит старейшая."""
    lines = [
        "# HELP aikeybot_queue_pending Количество задач в очереди",
        "# TYPE aikeybot_queue_pending gauge",
    ]
    try:
        async with async_session() as session:
            for model, name in ((TelegramUpdate, "telegram_updates"), (OutboxMessage, "outbox_messages")):
                for status in ("pending", "processing", "failed"):
                    count = await session.scalar(
                        select(func.count()).select_from(model).where(model.status == status)
                    )
                    lines.append(
                        f'aikeybot_queue_pending{{queue="{name}",status="{status}"}} {count or 0}'
                    )
                oldest = await session.scalar(
                    select(func.min(model.created_at)).where(model.status == "pending")
                )
                age = (utcnow() - oldest).total_seconds() if oldest else 0.0
                lines.append(
                    f'aikeybot_queue_oldest_seconds{{queue="{name}"}} {max(0.0, age):.3f}'
                )
    except Exception:  # noqa: BLE001 — метрики не должны ломать /metrics
        logger.warning("Не удалось собрать метрики очередей")
    return lines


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
