# Backend: FastAPI Gateway + Telegram Business Bot
# Контекст сборки: ./backend (см. docker-compose.yml в корне репозитория)
FROM python:3.13-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

COPY requirements.txt requirements.lock ./
RUN if grep -qE '^[a-zA-Z0-9]' requirements.lock; then \
        pip install --no-cache-dir --require-hashes -r requirements.lock; \
    else \
        pip install --no-cache-dir -r requirements.txt; \
    fi

# SOCKS5-поддержка для aiogram (BOT_PROXY → AiohttpSession(proxy=...)).
# Ставится отдельным слоем без --require-hashes: это инфраструктурная
# зависимость туннеля, а не бизнес-стек, поэтому не держим её в lock-файле.
RUN pip install --no-cache-dir "aiohttp-socks>=0.9"

COPY app ./app
COPY alembic.ini ./
COPY migrations ./migrations

EXPOSE 8000

CMD ["sh", "-c", "alembic upgrade head && exec uvicorn app.main:app --host 0.0.0.0 --port 8000"]