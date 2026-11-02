# AiKeyBot Backend

Серверная часть проекта: **FastAPI Gateway + Telegram Business Bot (aiogram 3.15+)**.

## Локальный запуск

1. Перейдите в папку бэкенда:
   ```bash
   cd backend
   ```
2. Создайте и активируйте виртуальное окружение:
   ```bash
   python -m venv venv
   source venv/bin/activate  # Linux/Mac
   .\venv\Scripts\activate   # Windows
   ```
3. Установите зависимости:
   ```bash
   pip install -r requirements.txt
   ```
4. Создайте `.env` файл на основе `.env.example`:
   ```bash
   cp .env.example .env
   ```
5. Запустите сервер:
   ```bash
   uvicorn app.main:app --reload
   ```
   Документация Swagger будет доступна по адресу: `http://localhost:8000/docs`.
