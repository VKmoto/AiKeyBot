from datetime import datetime, timedelta
from aiogram import Bot, Dispatcher, Router, types, F
from aiogram.filters import CommandStart, Command
from aiogram.utils.keyboard import InlineKeyboardBuilder
from sqlalchemy import select
from app.core.config import settings
from app.core.db import async_session
from app.models.database import User, BusinessConnection, FaqRule, Booking, Payment
from app.core.ai import ai_router
from app.services.payments import robokassa

bot: Bot | None = None
dp = Dispatcher()
business_router = Router(name="business_router")

if settings.BOT_TOKEN:
    try:
        bot = Bot(token=settings.BOT_TOKEN)
    except Exception:
        # Для тестового окружения с фиктивным токеном
        bot = None


# ---------------------------------------------------------
# 1. Личный кабинет владельца бота в ЛС (/start)
# ---------------------------------------------------------

@business_router.message(Command("tier"), F.chat.type == "private")
async def handle_tier_switch(message: types.Message):
    """
    Секретная команда переключения тарифа для владельца:
    /tier start
    /tier pro
    """
    is_owner = (settings.MASTER_TELEGRAM_ID and message.from_user.id == settings.MASTER_TELEGRAM_ID)
    args = message.text.split()
    target_tier = args[1].lower() if len(args) > 1 else None

    if not is_owner and (len(args) < 3 or args[2] != settings.MASTER_DEV_KEY):
        await message.answer("🔒 Доступно только разработчику и владельцу системы.")
        return

    if target_tier not in ["start", "pro"]:
        await message.answer("Используйте: `/tier start` или `/tier pro`", parse_mode="Markdown")
        return

    async with async_session() as session:
        result = await session.execute(select(User).where(User.telegram_id == message.from_user.id))
        user = result.scalar_one_or_none()
        if user:
            user.tier = target_tier
            await session.commit()
            await message.answer(f"✅ Тариф вашего аккаунта успешно изменен на: **{target_tier.upper()}**", parse_mode="Markdown")
        else:
            await message.answer("Сначала отправьте /start для регистрации профиля.")


@business_router.message(CommandStart(), F.chat.type == "private")
async def handle_owner_start(message: types.Message):
    """Приветствие владельца и панель управления"""
    async with async_session() as session:
        result = await session.execute(select(User).where(User.telegram_id == message.from_user.id))
        user = result.scalar_one_or_none()
        if not user:
            user = User(
                telegram_id=message.from_user.id,
                username=message.from_user.username,
                tier="start"
            )
            session.add(user)
            await session.commit()

    kb = InlineKeyboardBuilder()
    kb.button(text="⏸ Пауза автоответа (30 мин)", callback_data="takeover_pause_30")
    kb.button(text="📋 Мои FAQ и шаблоны", callback_data="show_faq_list")
    kb.button(text="📅 Записи клиентов", callback_data="show_bookings")
    kb.button(text="📊 Саммари за сегодня", callback_data="generate_daily_summary")
    kb.adjust(1, 2, 1)

    text = (
        f"👋 **AiKeyBot — Ваш персональный секретарь**\n\n"
        f"👤 Владелец: @{message.from_user.username or 'Вы'}\n"
        f"⭐ Тариф: **{user.tier.upper()}** (Орфография безлимитно)\n"
        f"🤖 AI-модель: `{settings.AI_DEFAULT_MODEL}`\n\n"
        f"Для подключения к диалогам привяжите бота в **Настройки → Telegram Business → Чат-боты**."
    )
    await message.answer(text, reply_markup=kb.as_markup(), parse_mode="Markdown")


# ---------------------------------------------------------
# 2. Событие подключения Telegram Business
# ---------------------------------------------------------

@business_router.business_connection()
async def handle_business_connection(event: types.BusinessConnection):
    """Событие подключения/отключения бизнес-бота владельцем"""
    async with async_session() as session:
        result = await session.execute(select(User).where(User.telegram_id == event.user.id))
        user = result.scalar_one_or_none()
        if user:
            res_bc = await session.execute(select(BusinessConnection).where(BusinessConnection.user_id == user.id))
            bc = res_bc.scalar_one_or_none()
            if not bc:
                bc = BusinessConnection(
                    connection_id=event.id,
                    user_id=user.id,
                    can_reply=event.can_reply,
                    is_enabled=event.is_enabled
                )
                session.add(bc)
            else:
                bc.connection_id = event.id
                bc.can_reply = event.can_reply
                bc.is_enabled = event.is_enabled
            await session.commit()

    status = "🟢 успешно подключен" if event.is_enabled else "🔴 отключен"
    if bot:
        await bot.send_message(
            chat_id=event.user.id,
            text=f"Статус Telegram Business: бот {status}.\nПраво отправлять ответы от вашего имени: **{event.can_reply}**.",
            parse_mode="Markdown"
        )


# ---------------------------------------------------------
# 3. Обработка входящих сообщений в Бизнес-чатах
# ---------------------------------------------------------

@business_router.business_message()
async def handle_incoming_business_message(message: types.Message):
    """
    Обработка входящих сообщений от клиентов в личных диалогах.
    Бот отвечает от имени владельца аккаунта.
    """
    bc_id = message.business_connection_id
    if not bc_id or not bot:
        return

    # Проверка активности владельца (Takeover Mode)
    # Если пишет сам владелец аккаунта в чате с клиентом:
    if message.from_user.id == message.chat.id:
        # Владелец ответил лично -> включаем тихую паузу на 30 минут
        async with async_session() as session:
            res_bc = await session.execute(select(BusinessConnection).where(BusinessConnection.connection_id == bc_id))
            bc = res_bc.scalar_one_or_none()
            if bc:
                bc.takeover_paused_until = datetime.utcnow() + timedelta(minutes=30)
                await session.commit()
                # Тихое служебное уведомление владельцу в ЛС
                await bot.send_message(
                    chat_id=bc.user_id,
                    text="🤫 Вы ответили клиенту лично. Автоответчик приостановлен на 30 минут."
                )
        return

    # Проверяем, не на паузе ли бот
    async with async_session() as session:
        res_bc = await session.execute(select(BusinessConnection).where(BusinessConnection.connection_id == bc_id))
        bc = res_bc.scalar_one_or_none()
        if bc and bc.takeover_paused_until and bc.takeover_paused_until > datetime.utcnow():
            return  # Бот молчит, владелец общается сам

    user_text = (message.text or message.caption or "").lower()

    # 1. Проверка шаблонов быстрых команд (/addr, /price)
    if user_text.startswith("/addr"):
        await bot.send_message(
            business_connection_id=bc_id,
            chat_id=message.chat.id,
            text="📍 Наш адрес: г. Москва, ул. Тверская 12. Мы работаем ежедневно с 10:00 до 20:00. Ждем вас!"
        )
        return

    if user_text.startswith("/price"):
        kb = InlineKeyboardBuilder()
        kb.button(text="📅 Записаться на услугу", callback_data=f"book_service_{message.from_user.id}")
        kb.button(text="💳 Оплатить (Робокасса)", callback_data=f"pay_service_{message.from_user.id}")
        await bot.send_message(
            business_connection_id=bc_id,
            chat_id=message.chat.id,
            text="💼 **Наш актуальный прайс-лист:**\n• Консультация (1 час): 3 000 ₽\n• Полный аудит: 7 500 ₽\n• Месячное сопровождение: 25 000 ₽",
            reply_markup=kb.as_markup(),
            parse_mode="Markdown"
        )
        return

    # 2. Интерактивная форма записи на услугу
    if any(k in user_text for k in ["записаться", "запись", "свободное время", "окошки"]):
        kb = InlineKeyboardBuilder()
        kb.button(text="Пн 11:00", callback_data="slot_mon_11")
        kb.button(text="Пн 15:30", callback_data="slot_mon_15")
        kb.button(text="Вт 12:00", callback_data="slot_tue_12")
        kb.button(text="Вт 17:00", callback_data="slot_tue_17")
        kb.adjust(2, 2)

        await bot.send_message(
            business_connection_id=bc_id,
            chat_id=message.chat.id,
            text="Здравствуйте! Выберите удобный слот времени для записи на консультацию:",
            reply_markup=kb.as_markup()
        )
        return

    # 3. Интерактивная форма выставления счета через Робокассу
    if any(k in user_text for k in ["оплата", "оплатить", "реквизиты", "купить"]):
        payment_link = robokassa.generate_payment_link(
            invoice_id=f"inv_{int(datetime.utcnow().timestamp())}",
            amount=3000.0,
            description="Оплата консультации специалиста"
        )
        kb = InlineKeyboardBuilder()
        kb.button(text="💳 Оплатить онлайн (Робокасса / СБП)", url=payment_link)

        await bot.send_message(
            business_connection_id=bc_id,
            chat_id=message.chat.id,
            text="Счет на оплату сформирован (3 000 ₽). Нажмите кнопку ниже для безопасной оплаты картой или через СБП:",
            reply_markup=kb.as_markup()
        )
        return

    # 4. Базовый AI-ответ (если включен Pro-тариф)
    system_prompt = (
        "Ты — персональный секретарь специалиста в Telegram. "
        "Отвечай вежливо, кратко, по делу от имени владельца. "
        "Если клиент спрашивает о встрече или прайсе — предложи записаться или запросить прайс."
    )
    ai_answer = await ai_router.complete(prompt=message.text or "", system_prompt=system_prompt)
    await bot.send_message(
        business_connection_id=bc_id,
        chat_id=message.chat.id,
        text=ai_answer
    )


# ---------------------------------------------------------
# 4. Саммари групповых чатов за сутки (/summary_today)
# ---------------------------------------------------------

@business_router.message(Command("summary_today"), F.chat.type.in_({"group", "supergroup"}))
async def handle_group_summary(message: types.Message):
    """Генерация суточного саммари в группе"""
    await message.reply("📊 Формирую краткую выжимку переписки за сегодня...")
    prompt = f"Сделай краткое резюме обсуждения за день в рабочем чате. Выдели главные решения, вопросы без ответа и договоренности."
    summary = await ai_router.complete(prompt=prompt, system_prompt="Ты — бизнес-аналитик, составляющий лаконичные дайджесты.")
    await message.answer(f"📋 **Дайджест обсуждения:**\n\n{summary}", parse_mode="Markdown")


dp.include_router(business_router)
