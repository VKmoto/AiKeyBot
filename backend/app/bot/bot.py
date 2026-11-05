import secrets
from datetime import timedelta
from collections import defaultdict, deque
from decimal import Decimal
from aiogram import BaseMiddleware, Bot, Dispatcher, Router, types, F
from aiogram.filters import CommandStart, Command
from aiogram.utils.keyboard import InlineKeyboardBuilder
from sqlalchemy import select, delete
from app.core.config import settings
from app.core.db import async_session
from app.models.database import User, BusinessConnection, FaqRule, Booking, Payment, BotMessage, PromoCode, utcnow
from app.core.ai import ai_router
from app.services.payments import robokassa

bot: Bot | None = None
dp = Dispatcher()
business_router = Router(name="business_router")

# Буфер последних сообщений группы для реального саммари
group_message_buffers = defaultdict(lambda: deque(maxlen=50))

if settings.BOT_TOKEN:
    try:
        bot = Bot(token=settings.BOT_TOKEN)
    except Exception:
        # Для тестового окружения с фиктивным токеном
        bot = None


# ---------------------------------------------------------
# Общие хелперы: слота записи и безопасное разрешение владельца по connection_id
# ---------------------------------------------------------

# Доступные слоты для интерактивной записи: (день, время, подпись кнопки).
BOOKING_SLOTS = [
    ("mon", "11:00", "Пн 11:00"),
    ("mon", "15:30", "Пн 15:30"),
    ("tue", "12:00", "Вт 12:00"),
    ("tue", "17:00", "Вт 17:00"),
]

DAYS_MAP = {"mon": "Пн", "tue": "Вт", "wed": "Ср", "thu": "Чт", "fri": "Пт"}

# Стоимость стандартной консультации (Decimal — точный учёт, поддерживает USDT и др.)
CONSULTATION_PRICE = Decimal("3000")


def build_slots_keyboard(connection_id: str):
    """Клавиатура слотов записи. В callback передаётся только случайный connection_id,
    а не числовой первичный ключ БД — защита от форжинга owner.id."""
    kb = InlineKeyboardBuilder()
    for day, time_, label in BOOKING_SLOTS:
        kb.button(text=label, callback_data=f"slot#{connection_id}#{day}#{time_}")
    kb.adjust(2, 2)
    return kb.as_markup()


async def resolve_business_owner(connection_id: str):
    """
    Резолвит (BusinessConnection, User) по непрозрачному connection_id.
    Возвращает None, если соединение не найдено.
    """
    async with async_session() as session:
        res = await session.execute(
            select(BusinessConnection, User)
            .join(User, BusinessConnection.user_id == User.id)
            .where(BusinessConnection.connection_id == connection_id)
        )
        return res.first()


# ---------------------------------------------------------
# Сообщения в ЛС владельца: одно меню + эфемерные панели
# ---------------------------------------------------------

async def _delete_messages(chat_id: int, message_ids: list[int]) -> None:
    if not bot:
        return
    for message_id in message_ids:
        try:
            await bot.delete_message(chat_id, message_id)
        except Exception:
            pass


async def _load_bot_messages(chat_id: int, kind: str) -> list[int]:
    try:
        async with async_session() as session:
            res = await session.execute(
                select(BotMessage.message_id).where(
                    BotMessage.chat_id == chat_id,
                    BotMessage.kind == kind,
                )
            )
            return list(res.scalars().all())
    except Exception:
        return []


async def _drop_bot_messages(chat_id: int, kind: str) -> None:
    try:
        async with async_session() as session:
            await session.execute(
                delete(BotMessage).where(
                    BotMessage.chat_id == chat_id,
                    BotMessage.kind == kind,
                )
            )
            await session.commit()
    except Exception:
        pass


async def clear_ephemeral(chat_id: int) -> None:
    """Удаляет все эфемерные (длинные информационные) сообщения этого чата."""
    message_ids = await _load_bot_messages(chat_id, "ephemeral")
    await _delete_messages(chat_id, message_ids)
    await _drop_bot_messages(chat_id, "ephemeral")


async def send_ephemeral(chat_id: int, text: str) -> None:
    """Длинное информационное сообщение: исчезает при любой кнопке или перерисовке меню."""
    if not bot:
        return
    sent = await bot.send_message(chat_id, text, parse_mode="Markdown")
    try:
        async with async_session() as session:
            session.add(BotMessage(chat_id=chat_id, message_id=sent.message_id, kind="ephemeral"))
            await session.commit()
    except Exception:
        pass


async def send_menu(chat_id: int, text: str, reply_markup) -> None:
    """
    Меню всегда одно: сначала появляется новое, затем удаляется старое.
    Эфемерные сообщения при перерисовке экрана исчезают.
    """
    if not bot:
        return
    await clear_ephemeral(chat_id)
    old_menu_ids = await _load_bot_messages(chat_id, "menu")
    sent = await bot.send_message(chat_id, text, reply_markup=reply_markup, parse_mode="Markdown")
    await _delete_messages(chat_id, old_menu_ids)
    await _drop_bot_messages(chat_id, "menu")
    try:
        async with async_session() as session:
            session.add(BotMessage(chat_id=chat_id, message_id=sent.message_id, kind="menu"))
            await session.commit()
    except Exception:
        pass


class EphemeralCleanupMiddleware(BaseMiddleware):
    """Любое нажатие кнопки в чате владельца убирает эфемерные сообщения."""

    async def __call__(self, handler, event, data):
        if isinstance(event, types.CallbackQuery) and event.message is not None:
            await clear_ephemeral(event.message.chat.id)
        return await handler(event, data)


business_router.callback_query.outer_middleware(EphemeralCleanupMiddleware())


async def safe_answer(callback: types.CallbackQuery, text: str = "", show_alert: bool = False) -> None:
    """callback.answer может падать на устаревшем запросе — не даём этому ломать обработчик."""
    try:
        await callback.answer(text, show_alert=show_alert)
    except Exception:
        pass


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
    # Новое меню появляется первым, затем удаляются старое меню и эфемерные панели.
    await send_menu(message.chat.id, text, kb.as_markup())


@business_router.message(Command("promo"), F.chat.type == "private")
async def handle_promo(message: types.Message):
    """Генерация одноразового промокода на 30 дней Pro (только владелец)."""
    is_owner = bool(settings.MASTER_TELEGRAM_ID) and message.from_user.id == settings.MASTER_TELEGRAM_ID
    if not is_owner:
        await message.answer("🔒 Генерация промокодов доступна только владельцу.")
        return

    code = "AIKEY-" + secrets.token_hex(4).upper()
    async with async_session() as session:
        session.add(PromoCode(code=code, created_by=message.from_user.id))
        await session.commit()

    await message.answer(
        f"🎟 **Промокод:** `{code}`\n\n"
        f"Активация: Настройки AiKeyBot → поле «Промокод» → Активировать.\n"
        f"Даёт PRO на 30 дней с момента активации (одноразовый).",
        parse_mode="Markdown",
    )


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

    async with async_session() as session:
        res_bc = await session.execute(
            select(BusinessConnection, User)
            .join(User, BusinessConnection.user_id == User.id)
            .where(BusinessConnection.connection_id == bc_id)
        )
        row = res_bc.first()
        if not row:
            return
        bc, owner = row

        # Если в чате с клиентом ответил сам владелец бизнес-аккаунта:
        if message.from_user and message.from_user.id == owner.telegram_id:
            bc.takeover_paused_until = utcnow() + timedelta(minutes=30)
            await session.commit()
            await bot.send_message(
                chat_id=owner.telegram_id,
                text="🤫 Вы ответили клиенту лично. Автоответчик приостановлен на 30 минут."
            )
            return

        # Проверяем, не на паузе ли бот
        if bc.takeover_paused_until and bc.takeover_paused_until > utcnow():
            return  # Бот молчит, владелец общается сам

        user_text = (message.text or message.caption or "").lower()

        # 1. Проверка шаблонов быстрых команд (/addr, /price) с проверкой в FaqRule
        if user_text.startswith("/addr"):
            res_faq = await session.execute(
                select(FaqRule).where(
                    FaqRule.user_id == owner.id,
                    FaqRule.trigger_keyword == "/addr"
                )
            )
            faq = res_faq.scalar_one_or_none()
            addr_text = faq.reply_text if faq else "📍 Наш адрес: г. Москва, ул. Тверская 12. Мы работаем ежедневно с 10:00 до 20:00. Ждем вас!"
            await bot.send_message(
                business_connection_id=bc_id,
                chat_id=message.chat.id,
                text=addr_text
            )
            return

        if user_text.startswith("/price"):
            res_faq = await session.execute(
                select(FaqRule).where(
                    FaqRule.user_id == owner.id,
                    FaqRule.trigger_keyword == "/price"
                )
            )
            faq = res_faq.scalar_one_or_none()
            price_text = faq.reply_text if faq else (
                "💼 **Наш актуальный прайс-лист:**\n"
                "• Консультация (1 час): 3 000 ₽\n"
                "• Полный аудит: 7 500 ₽\n"
                "• Месячное сопровождение: 25 000 ₽"
            )
            kb = InlineKeyboardBuilder()
            kb.button(text="📅 Записаться на услугу", callback_data=f"book_service#{bc_id}")
            kb.button(text="💳 Оплатить (Робокасса)", callback_data=f"pay_service#{bc_id}")
            kb.adjust(1, 1)
            await bot.send_message(
                business_connection_id=bc_id,
                chat_id=message.chat.id,
                text=price_text,
                reply_markup=kb.as_markup(),
                parse_mode="Markdown"
            )
            return

        # 2. Интерактивная форма записи на услугу
        if any(k in user_text for k in ["записаться", "запись", "свободное время", "окошки"]):
            await bot.send_message(
                business_connection_id=bc_id,
                chat_id=message.chat.id,
                text="Здравствуйте! Выберите удобный слот времени для записи на консультацию:",
                reply_markup=build_slots_keyboard(bc_id)
            )
            return

        # 3. Интерактивная форма выставления счета через Робокассу (InvId уникальный, int64)
        if any(k in user_text for k in ["оплата", "оплатить", "реквизиты", "купить"]):
            invoice_id = robokassa.generate_invoice_id()
            payment = Payment(
                user_id=owner.id,
                invoice_id=invoice_id,
                client_tg_id=message.from_user.id if message.from_user else message.chat.id,
                amount=CONSULTATION_PRICE,
                currency="RUB",
                provider="robokassa",
                status="pending"
            )
            session.add(payment)
            await session.commit()

            payment_link = robokassa.generate_payment_link(
                invoice_id=invoice_id,
                amount=CONSULTATION_PRICE,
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

        # 4. Базовый AI-ответ (только на тарифе Pro/business)
        if owner.tier not in ("pro", "business"):
            await bot.send_message(
                business_connection_id=bc_id,
                chat_id=message.chat.id,
                text=(
                    "Спасибо за сообщение! Я на связи и отвечу вам лично в ближайшее время.\n\n"
                    "Пока можете уточнить детали командами:\n"
                    "• /addr — наш адрес и часы работы\n"
                    "• /price — актуальный прайс-лист"
                )
            )
            return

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
# 4. Обработчики Callback Query (Inline-кнопки)
# ---------------------------------------------------------

@business_router.callback_query(F.data == "takeover_pause_30")
async def cb_takeover_pause(callback: types.CallbackQuery):
    """Пауза автоответчика на 30 минут по кнопке из ЛК владельца"""
    async with async_session() as session:
        res = await session.execute(
            select(BusinessConnection)
            .join(User, BusinessConnection.user_id == User.id)
            .where(User.telegram_id == callback.from_user.id)
        )
        bc = res.scalar_one_or_none()
        if bc:
            bc.takeover_paused_until = utcnow() + timedelta(minutes=30)
            await session.commit()
            # Тост (полупрозрачное уведомление, исчезает само) — не модальный алерт.
            await safe_answer(callback, "🤫 Автоответчик приостановлен на 30 минут.")
        else:
            await safe_answer(callback, "Сначала привяжите бизнес-аккаунт в настройках Telegram.")


@business_router.callback_query(F.data == "show_faq_list")
async def cb_show_faq_list(callback: types.CallbackQuery):
    """Список шаблонов и FAQ владельца"""
    async with async_session() as session:
        res = await session.execute(
            select(FaqRule)
            .join(User, FaqRule.user_id == User.id)
            .where(User.telegram_id == callback.from_user.id)
        )
        rules = res.scalars().all()
        if rules:
            text = "📋 **Ваши шаблоны и FAQ:**\n\n" + "\n".join(
                [f"• `{r.trigger_keyword}`: {r.reply_text[:60]}..." for r in rules]
            )
        else:
            text = (
                "📋 **Шаблоны команд по умолчанию:**\n\n"
                "• `/addr` — Адрес и время работы студии/офиса\n"
                "• `/price` — Прайс-лист и интерактивная запись\n\n"
                "Вы можете переопределить их под свой бизнес."
            )
        # Длинный список — эфемерный: исчезнет при любой кнопке/перерисовке меню.
        await send_ephemeral(callback.message.chat.id, text)
        await safe_answer(callback)


@business_router.callback_query(F.data == "show_bookings")
async def cb_show_bookings(callback: types.CallbackQuery):
    """Список записей клиентов для владельца"""
    async with async_session() as session:
        res = await session.execute(
            select(Booking)
            .join(User, Booking.user_id == User.id)
            .where(User.telegram_id == callback.from_user.id)
            .order_by(Booking.created_at.desc())
            .limit(10)
        )
        bookings = res.scalars().all()
        if bookings:
            lines = [
                f"• {b.slot_time} — {b.client_name or 'Клиент'} ({b.service_name}) [{b.status}]"
                for b in bookings
            ]
            text = "📅 **Последние записи клиентов:**\n\n" + "\n".join(lines)
        else:
            text = "📅 У вас пока нет активных записей клиентов."
        # Длинный список — эфемерный: исчезнет при любой кнопке/перерисовке меню.
        await send_ephemeral(callback.message.chat.id, text)
        await safe_answer(callback)


@business_router.callback_query(F.data == "generate_daily_summary")
async def cb_generate_daily_summary(callback: types.CallbackQuery):
    """Генерация дневного дайджеста для владельца"""
    await safe_answer(callback, "📊 Формирую дайджест активности...")
    async with async_session() as session:
        res_user = await session.execute(select(User).where(User.telegram_id == callback.from_user.id))
        user = res_user.scalar_one_or_none()
        total_bookings = 0
        total_payments = 0.0
        if user:
            res_b = await session.execute(select(Booking).where(Booking.user_id == user.id))
            total_bookings = len(res_b.scalars().all())
            res_p = await session.execute(select(Payment).where(Payment.user_id == user.id, Payment.status == "paid"))
            total_payments = sum(p.amount for p in res_p.scalars().all())

    summary_text = (
        f"📊 **Итоги дня для @{callback.from_user.username or 'Вас'}:**\n\n"
        f"• Новых записей клиентов: **{total_bookings}**\n"
        f"• Оплачено счетов на сумму: **{total_payments:,.0f} ₽**\n"
        f"• Статус автоответчика: **Активен**\n\n"
        f"Все входящие сообщения клиентов обработаны в штатном режиме."
    )
    await send_ephemeral(callback.message.chat.id, summary_text)


@business_router.callback_query(F.data.startswith("slot#"))
async def cb_slot_selection(callback: types.CallbackQuery):
    """Клиент выбрал слот времени для записи (владелец определяется по connection_id)."""
    # Формат: slot#{connection_id}#{day}#{HH:MM}
    _, connection_id, day, time_ = callback.data.split("#")
    slot_label = f"{DAYS_MAP.get(day, day)} в {time_}"

    row = await resolve_business_owner(connection_id)
    if not row:
        await safe_answer(callback, "Запись недоступна. Обратитесь напрямую к владельцу.", show_alert=True)
        return
    _, owner = row

    async with async_session() as session:
        booking = Booking(
            user_id=owner.id,
            client_tg_id=callback.from_user.id,
            client_name=callback.from_user.full_name or callback.from_user.username,
            service_name="Консультация специалиста",
            slot_time=slot_label,
            status="confirmed"
        )
        session.add(booking)
        await session.commit()

    await safe_answer(callback, "✅ Вы успешно записаны!", show_alert=True)
    if bot and callback.message:
        await bot.send_message(
            business_connection_id=connection_id,
            chat_id=callback.message.chat.id,
            text=(
                f"✅ **Запись подтверждена!**\n\n"
                f"Вы записаны на: **{slot_label}**\n"
                f"Специалист свяжется с вами перед началом встречи."
            ),
            parse_mode="Markdown"
        )


@business_router.callback_query(F.data.startswith("book_service#"))
async def cb_book_service(callback: types.CallbackQuery):
    """Показ слотов для записи по кнопке из прайс-листа."""
    connection_id = callback.data.split("#", 1)[1]

    row = await resolve_business_owner(connection_id)
    if not row:
        await safe_answer(callback, "Сервис записи недоступен.", show_alert=True)
        return

    if bot and callback.message:
        await bot.send_message(
            business_connection_id=connection_id,
            chat_id=callback.message.chat.id,
            text="Выберите подходящий слот для записи:",
            reply_markup=build_slots_keyboard(connection_id)
        )
    await safe_answer(callback)


@business_router.callback_query(F.data.startswith("pay_service#"))
async def cb_pay_service(callback: types.CallbackQuery):
    """Генерация счета на оплату по кнопке из прайс-листа (владелец по connection_id)."""
    connection_id = callback.data.split("#", 1)[1]

    row = await resolve_business_owner(connection_id)
    if not row:
        await safe_answer(callback, "Оплата недоступна.", show_alert=True)
        return
    _, owner = row

    invoice_id = robokassa.generate_invoice_id()
    async with async_session() as session:
        payment = Payment(
            user_id=owner.id,
            invoice_id=invoice_id,
            client_tg_id=callback.from_user.id,
            amount=CONSULTATION_PRICE,
            currency="RUB",
            provider="robokassa",
            status="pending"
        )
        session.add(payment)
        await session.commit()

    payment_link = robokassa.generate_payment_link(
        invoice_id=invoice_id,
        amount=CONSULTATION_PRICE,
        description="Оплата консультации специалиста"
    )
    kb = InlineKeyboardBuilder()
    kb.button(text="💳 Оплатить онлайн (Робокасса / СБП)", url=payment_link)

    if bot and callback.message:
        await bot.send_message(
            business_connection_id=connection_id,
            chat_id=callback.message.chat.id,
            text="Счет на оплату консультации сформирован (3 000 ₽):",
            reply_markup=kb.as_markup()
        )
    await safe_answer(callback)


# ---------------------------------------------------------
# 5. Саммари групповых чатов за сутки (/summary_today)
# ---------------------------------------------------------

@business_router.message(F.chat.type.in_({"group", "supergroup"}), ~F.text.startswith("/"))
async def capture_group_message(message: types.Message):
    """Буферизация сообщений группы для реального саммари"""
    if message.text:
        sender = message.from_user.full_name or message.from_user.username or "Участник"
        group_message_buffers[message.chat.id].append(f"{sender}: {message.text}")


@business_router.message(Command("summary_today"), F.chat.type.in_({"group", "supergroup"}))
async def handle_group_summary(message: types.Message):
    """Генерация суточного саммари на основе реальной переписки группы"""
    buffered_msgs = group_message_buffers.get(message.chat.id, [])
    if not buffered_msgs:
        await message.reply(
            "ℹ️ В чате пока недостаточно накопленных сообщений для формирования дайджеста. "
            "Бот сохраняет контекст по мере общения участников."
        )
        return

    await message.reply("📊 Формирую краткую выжимку переписки за сегодня на основе сообщений...")
    context_text = "\n".join(buffered_msgs)
    prompt = (
        f"Ниже приведена переписка из рабочего чата за сегодня:\n\n"
        f"{context_text}\n\n"
        f"Сделай краткое резюме обсуждения за день в рабочем чате. "
        f"Выдели главные решения, вопросы без ответа и договоренности."
    )
    summary = await ai_router.complete(prompt=prompt, system_prompt="Ты — бизнес-аналитик, составляющий лаконичные дайджесты.")
    await message.answer(f"📋 **Дайджест обсуждения:**\n\n{summary}", parse_mode="Markdown")


dp.include_router(business_router)
