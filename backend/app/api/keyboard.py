import os
import tempfile
import aiofiles
from fastapi import APIRouter, UploadFile, File, Header, HTTPException, status, Depends
from pydantic import BaseModel
from app.core.ai import ai_router
from app.core.config import settings
from app.services.ozon import ozon_service


async def verify_keyboard_access(x_api_key: str | None = Header(None, alias="X-API-Key")):
    """
    Проверка авторизации запросов клавиатуры.
    Защищает от несанкционированного расхода баланса AI-токенов.
    В dev/test окружении пропускает запросы без ключа.
    """
    if settings.APP_ENV in ["development", "testing"]:
        return True
    valid_keys = {settings.SECRET_KEY, settings.MASTER_DEV_KEY}
    if not x_api_key or x_api_key not in valid_keys:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Неверный или отсутствующий ключ авторизации API клавиатуры (X-API-Key)."
        )
    return True


router = APIRouter(
    prefix="/keyboard",
    tags=["Keyboard API"],
    dependencies=[Depends(verify_keyboard_access)]
)


class SpellCheckRequest(BaseModel):
    text: str

class SpellCheckResponse(BaseModel):
    original: str
    corrected: str

class TranslateRequest(BaseModel):
    text: str
    target_language: str

class TranslateResponse(BaseModel):
    original: str
    translated: str
    detected_source: str = "auto"

class StylizeRequest(BaseModel):
    text: str
    style: str

class StylizeResponse(BaseModel):
    original: str
    stylized: str
    style_used: str

class SmartReplyRequest(BaseModel):
    context_text: str

class SmartReplyResponse(BaseModel):
    suggestions: list[str]

class MarketplaceSearchRequest(BaseModel):
    query: str

class MarketplaceSearchResponse(BaseModel):
    query: str
    items: list[dict]

class SpeechToTextResponse(BaseModel):
    text: str


@router.post("/fix-spelling", response_model=SpellCheckResponse)
async def fix_spelling(payload: SpellCheckRequest):
    """Безлимитная проверка орфографии и пунктуации (Тариф Start)"""
    system = (
        "Ты — модуль проверки текста клавиатуры. Исправь только орфографические, "
        "грамматические и пунктуационные ошибки в тексте. Сохраняй исходный тон, регистр и смысл. "
        "Верни ТОЛЬКО исправленный текст без вступительных фраз и пояснений."
    )
    result = await ai_router.complete(prompt=payload.text, system_prompt=system)
    return SpellCheckResponse(original=payload.text, corrected=result.strip())


@router.post("/translate", response_model=TranslateResponse)
async def translate_text(payload: TranslateRequest):
    """Перевод набранного текста или текста из буфера"""
    system = f"Ты — профессиональный переводчик. Переведи входящий текст на язык '{payload.target_language}'. Сохраняй смысл и эмоциональную окраску. Верни ТОЛЬКО перевод без лишних слов."
    result = await ai_router.complete(prompt=payload.text, system_prompt=system)
    return TranslateResponse(original=payload.text, translated=result.strip())


@router.post("/stylize", response_model=StylizeResponse)
async def stylize_text(payload: StylizeRequest):
    """Стилизация под Tone of Voice"""
    system = f"Перепиши входящий текст строго в следующем стиле: '{payload.style}'. Сохраняй ключевые факты и смысл исходного сообщения. Верни ТОЛЬКО итоговый текст."
    result = await ai_router.complete(prompt=payload.text, system_prompt=system)
    return StylizeResponse(original=payload.text, stylized=result.strip(), style_used=payload.style)


@router.post("/smart-reply", response_model=SmartReplyResponse)
async def smart_reply(payload: SmartReplyRequest):
    """Генерация 3 быстрых вариантов ответа на скопированное сообщение"""
    system = (
        "На основе входящего сообщения собеседника предложи ровно 3 кратких, естественных и вежливых варианта ответа:\n"
        "1. Позитивный (согласие/подтверждение)\n"
        "2. Нейтральный/уточняющий\n"
        "3. Вежливый перенос/отказ\n"
        "Верни каждый вариант с новой строки, без цифр и маркировки."
    )
    raw = await ai_router.complete(prompt=payload.context_text, system_prompt=system)
    lines = [line.strip().lstrip("-•123. ") for line in raw.strip().split("\n") if line.strip()]
    return SmartReplyResponse(suggestions=lines[:3])


@router.post("/marketplace-search", response_model=MarketplaceSearchResponse)
async def marketplace_search(payload: MarketplaceSearchRequest):
    """Поиск товаров на Ozon"""
    items = await ozon_service.search_products(payload.query)
    return MarketplaceSearchResponse(query=payload.query, items=items)


@router.post("/stt", response_model=SpeechToTextResponse)
async def speech_to_text(file: UploadFile = File(...)):
    """Высокоточный STT Whisper с авто-эмодзи и удалением паразитов"""
    # Безопасное создание изолированного временного файла без Path Traversal
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as temp_wav:
        temp_path = temp_wav.name

    try:
        content = await file.read()
        async with aiofiles.open(temp_path, "wb") as out_file:
            await out_file.write(content)

        with open(temp_path, "rb") as audio:
            transcription = await ai_router.whisper_client.audio.transcriptions.create(
                model="whisper-1",
                file=audio,
                language="ru",
                prompt="Удали все звуки-паразиты (эээ, ну, типа). Расставь знаки препинания и подходящие эмодзи."
            )
            return SpeechToTextResponse(text=transcription.text)
    finally:
        if os.path.exists(temp_path):
            try:
                os.remove(temp_path)
            except OSError:
                pass
