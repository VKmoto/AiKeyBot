import asyncio
import logging
from contextlib import asynccontextmanager
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from aiogram.types import Update
from app.core.config import settings
from app.core.db import init_db
from app.bot.bot import bot, dp
from app.api.keyboard import router as keyboard_router
from app.api.payments import router as payments_router

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("aikeybot")


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("Initializing Database...")
    await init_db()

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
    version="0.2.0",
    description="Unified API Gateway for Android Keyboard and Telegram Business Secretary Bot",
    lifespan=lifespan
)

# Подключение роутеров клавиатуры и платежей
app.include_router(keyboard_router, prefix="/api/v1")
app.include_router(payments_router, prefix="/api/v1")


@app.post(settings.WEBHOOK_PATH)
async def telegram_webhook(request: Request):
    """Вебхук для приема обновлений Telegram Business на Amvera"""
    if bot:
        secret_header = request.headers.get("X-Telegram-Bot-Api-Secret-Token")
        if settings.WEBHOOK_SECRET and secret_header != settings.WEBHOOK_SECRET:
            return JSONResponse(status_code=403, content={"status": "forbidden"})

        update_dict = await request.json()
        update = Update.model_validate(update_dict, context={"bot": bot})
        await dp.feed_update(bot, update)
    return {"status": "ok"}


@app.get("/health")
async def health_check():
    return {"status": "ok", "env": settings.APP_ENV}
