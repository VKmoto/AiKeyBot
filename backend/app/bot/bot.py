import html
import secrets
from datetime import timedelta
from collections import defaultdict, deque
from decimal import Decimal
from aiogram import BaseMiddleware, Bot, Dispatcher, Router, types, F
from aiogram.exceptions import TelegramBadRequest
from aiogram.filters import CommandStart, Command, StateFilter
from aiogram.fsm.context import FSMContext
from aiogram.fsm.state import State, StatesGroup
from aiogram.utils.keyboard import InlineKeyboardBuilder
from sqlalchemy import select, delete
from app.bot.templates import (
    BUILTIN_TEMPLATES,
    TemplateView,
    default_text,
    is_builtin,
    match_command,
    normalize_command,
    normalize_reply,
    shorten,
)
from app.core.config import settings
from app.core.db import async_session
from app.models.database import (
    User,
    BusinessConnection,
    FaqRule,
    BotSetting,
    Booking,
    Payment,
    BotMessage,
    PromoCode,
    utcnow,
)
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


async def send_ephemeral(chat_id: int, text: str, parse_mode: str | None = "Markdown") -> None:
    """Длинное информационное сообщение: исчезает при любой кнопке или перерисовке меню."""
    if not bot:
        return
    sent = await bot.send_message(chat_id, text, parse_mode=parse_mode)
    try:
        async with async_session() as session:
            session.add(BotMessage(chat_id=chat_id, message_id=sent.message_id, kind="ephemeral"))
            await session.commit()
    except Exception:
        pass


async def send_menu(chat_id: int, text: str, reply_markup, parse_mode: str | None = "Markdown") -> None:
    """
    Меню всегда одно: сначала появляется новое, затем удаляется старое.
    Эфемерные сообщения при перерисовке экрана исчезают.

    ``parse_mode`` выключается (None) для экранов с пользовательским текстом:
    невалидная разметка в тексте шаблона ломала бы отправку меню.
    """
    if not bot:
        return
    await clear_ephemeral(chat_id)
    old_menu_ids = await _load_bot_messages(chat_id, "menu")
    sent = await bot.send_message(chat_id, text, reply_markup=reply_markup, parse_mode=parse_mode)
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
# Настройки автоответчика и шаблоны команд
# ---------------------------------------------------------

class TemplateFlow(StatesGroup):
    """Шаги добавления/изменения шаблона: команда → текст → сохранение."""

    command = State()
    text = State()


async def get_user_by_telegram_id(telegram_id: int) -> User | None:
    async with async_session() as session:
        res = await session.execute(select(User).where(User.telegram_id == telegram_id))
        return res.scalar_one_or_none()


async def get_autoreply_enabled(user_id: int) -> bool:
    """Автоответчик по умолчанию выключен: нет записи — значит, молчим."""
    async with async_session() as session:
        res = await session.execute(select(BotSetting).where(BotSetting.user_id == user_id))
        setting = res.scalar_one_or_none()
    return bool(setting and setting.autoreply_enabled)


async def set_autoreply_enabled(user_id: int, enabled: bool) -> None:
    async with async_session() as session:
        res = await session.execute(select(BotSetting).where(BotSetting.user_id == user_id))
        setting = res.scalar_one_or_none()
        if setting is None:
            session.add(BotSetting(user_id=user_id, autoreply_enabled=enabled))
        else:
            setting.autoreply_enabled = enabled
        await session.commit()


async def load_templates(user_id: int) -> list[TemplateView]:
    """Встроенные шаблоны (первыми) + свои команды владельца."""
    async with async_session() as session:
        res = await session.execute(
            select(FaqRule).where(FaqRule.user_id == user_id).order_by(FaqRule.trigger_keyword)
        )
        rules = {
            rule.trigger_keyword: rule
            for rule in res.scalars().all()
            if rule.trigger_keyword.startswith("/")
        }

    views: list[TemplateView] = []
    for command, text in BUILTIN_TEMPLATES.items():
        rule = rules.pop(command, None)
        views.append(
            TemplateView(
                command=command,
                text=rule.reply_text if rule else text,
                is_builtin=True,
                is_overridden=rule is not None,
            )
        )
    for command, rule in sorted(rules.items()):
        views.append(
            TemplateView(
                command=command,
                text=rule.reply_text,
                is_builtin=False,
                is_overridden=True,
            )
        )
    return views


async def get_template(user_id: int, command: str) -> TemplateView | None:
    for view in await load_templates(user_id):
        if view.command == command:
            return view
    return None


async def save_template(user_id: int, command: str, text: str) -> None:
    async with async_session() as session:
        res = await session.execute(
            select(FaqRule).where(
                FaqRule.user_id == user_id,
                FaqRule.trigger_keyword == command,
            )
        )
        rule = res.scalar_one_or_none()
        if rule is None:
            session.add(
                FaqRule(
                    user_id=user_id,
                    trigger_keyword=command,
                    reply_text=text,
                    is_command=True,
                )
            )
        else:
            rule.reply_text = text
            rule.is_command = True
        await session.commit()


async def delete_template(user_id: int, command: str) -> None:
    """Удаляет правило. Для встроенной команды это возврат текста по умолчанию."""
    async with async_session() as session:
        await session.execute(
            delete(FaqRule).where(
                FaqRule.user_id == user_id,
                FaqRule.trigger_keyword == command,
            )
        )
        await session.commit()


async def send_business_text(
    connection_id: str,
    chat_id: int,
    text: str,
    reply_markup=None,
) -> None:
    """Ответ клиенту от имени владельца. Разметка необязательна: текст пришёл от владельца."""
    if not bot:
        return
    try:
        await bot.send_message(
            business_connection_id=connection_id,
            chat_id=chat_id,
            text=text,
            reply_markup=reply_markup,
            parse_mode="Markdown",
        )
    except TelegramBadRequest:
        # В пользовательском тексте может быть невалидная разметка — отправляем как есть.
        await bot.send_message(
            business_connection_id=connection_id,
            chat_id=chat_id,
            text=text,
            reply_markup=reply_markup,
        )


def price_keyboard(connection_id: str):
    """Кнопки записи и оплаты под прайс-листом."""
    kb = InlineKeyboardBuilder()
    kb.button(text="📅 Записаться на услугу", callback_data=f"book_service#{connection_id}")
    kb.button(text="💳 Оплатить (Робокасса)", callback_data=f"pay_service#{connection_id}")
    kb.adjust(1, 1)
    return kb.as_markup()


# ---------------------------------------------------------
# Экраны меню владельца
# ---------------------------------------------------------

async def show_main_menu(chat_id: int, telegram_id: int) -> None:
    user = await get_user_by_telegram_id(telegram_id)
    if user is None:
        return

    enabled = await get_autoreply_enabled(user.id)
    kb = InlineKeyboardBuilder()
    kb.button(text="⏸ Пауза автоответа (30 мин)", callback_data="takeover_pause_30")
    kb.button(
        text=f"🤖 Автоответчик: {'ВКЛ' if enabled else 'ВЫКЛ'}",
        callback_data="auto:screen",
    )
    kb.button(text="📋 Мои FAQ и шаблоны", callback_data="faq:list")
    kb.button(text="📅 Записи клиентов", callback_data="show_bookings")
    kb.button(text="📊 Саммари за сегодня", callback_data="generate_daily_summary")
    kb.adjust(1, 1, 2, 1)

    text = (
        f"👋 **AiKeyBot — Ваш персональный секретарь**\n\n"
        f"👤 Владелец: @{user.username or 'Вы'}\n"
        f"⭐ Тариф: **{user.tier.upper()}** (Орфография безлимитно)\n"
        f"🤖 Автоответчик: **{'включён' if enabled else 'выключен'}**\n"
        f"🧠 AI-модель: `{settings.AI_DEFAULT_MODEL}`\n\n"
        f"Для подключения к диалогам привяжите бота в **Настройки → Telegram Business → Чат-боты**."
    )
    await send_menu(chat_id, text, kb.as_markup())


async def show_autoreply_screen(chat_id: int, telegram_id: int) -> None:
    user = await get_user_by_telegram_id(telegram_id)
    enabled = bool(user) and await get_autoreply_enabled(user.id)

    kb = InlineKeyboardBuilder()
    kb.button(
        text="🔴 Выключить автоответчик" if enabled else "🟢 Включить автоответчик",
        callback_data="auto:toggle",
    )
    kb.button(text="◀️ Назад", callback_data="menu_main")
    kb.adjust(1)

    text = (
        "🤖 **Автоответчик в чаты**\n\n"
        f"Статус: **{'включён' if enabled else 'выключен'}**\n\n"
        "Когда автоответчик включён, бот отвечает клиентам в бизнес-чатах от вашего имени:\n"
        "• шаблоны команд (`/addr`, `/price` и ваши собственные),\n"
        "• форма записи и счёт на оплату,\n"
        "• AI-ответы на прочие сообщения.\n\n"
        "По умолчанию он **выключен** — пока вы не включите его сами, бот молчит."
    )
    await send_menu(chat_id, text, kb.as_markup())


async def show_templates_list(chat_id: int, telegram_id: int) -> None:
    user = await get_user_by_telegram_id(telegram_id)
    if user is None:
        return
    templates = await load_templates(user.id)

    builtin = [t for t in templates if t.is_builtin]
    custom = [t for t in templates if t.is_custom]

    lines = ["📋 <b>Мои FAQ и шаблоны</b>", ""]
    if builtin:
        lines.append("<b>Встроенные команды:</b>")
        for t in builtin:
            mark = "изменён вами" if t.is_overridden else "по умолчанию"
            lines.append(
                f"• <code>{html.escape(t.command)}</code> ({mark}) — {html.escape(shorten(t.text, 60))}"
            )
        lines.append("")
    if custom:
        lines.append("<b>Свои команды:</b>")
        for t in custom:
            lines.append(f"• <code>{html.escape(t.command)}</code> — {html.escape(shorten(t.text, 60))}")
        lines.append("")

    lines.append("Клиент пишет команду в бизнес-чате, бот отвечает от вашего имени.")
    lines.append("Выберите шаблон, чтобы изменить его, или добавьте новый.")

    kb = InlineKeyboardBuilder()
    for t in templates:
        kb.button(text=t.command, callback_data=f"faq:v:{t.command}")
    kb.button(text="➕ Добавить новый", callback_data="faq:add")
    kb.button(text="◀️ Назад", callback_data="menu_main")

    count = len(templates)
    sizes = [2] * (count // 2) + ([1] if count % 2 else []) + [1, 1]
    kb.adjust(*sizes)

    await send_menu(chat_id, "\n".join(lines), kb.as_markup(), parse_mode="HTML")


async def show_template_card(chat_id: int, telegram_id: int, command: str) -> None:
    user = await get_user_by_telegram_id(telegram_id)
    if user is None:
        return
    template = await get_template(user.id, command)
    if template is None:
        await show_templates_list(chat_id, telegram_id)
        return

    if template.is_builtin:
        kind = "встроенный, изменён вами" if template.is_overridden else "встроенный, по умолчанию"
    else:
        kind = "своя команда"

    text = (
        f"📄 Шаблон <code>{html.escape(template.command)}</code>\n"
        f"Тип: {kind}\n\n"
        # Обрезаем: карточка не должна превышать лимит Telegram в 4096 символов.
        f"<b>Текст ответа:</b>\n{html.escape(shorten(template.text, 700))}\n\n"
        "Команда срабатывает, когда клиент пишет её в начале сообщения в бизнес-чате. "
        "Ответ уходит в тот же чат от вашего имени."
    )

    kb = InlineKeyboardBuilder()
    kb.button(text="✏️ Изменить текст", callback_data=f"faq:edit:{template.command}")
    kb.button(text="👀 Проверить", callback_data=f"faq:test:{template.command}")
    if template.is_builtin and template.is_overridden:
        kb.button(text="♻️ Вернуть встроенный текст", callback_data=f"faq:reset:{template.command}")
    if template.is_custom:
        kb.button(text="🗑 Удалить команду", callback_data=f"faq:del:{template.command}")
    kb.button(text="◀️ Назад", callback_data="faq:list")
    kb.adjust(1)
    await send_menu(chat_id, text, kb.as_markup(), parse_mode="HTML")


async def show_add_command_screen(chat_id: int, current: str | None = None) -> None:
    kb = InlineKeyboardBuilder()
    kb.button(text="✖️ Отмена", callback_data="faq:list")
    kb.adjust(1)

    hint = ""
    if current:
        hint = f"\nСейчас введено: <code>{html.escape(current)}</code>"

    text = (
        "➕ <b>Новый шаблон</b>\n\n"
        "Пришлите команду сообщением — она должна начинаться с «/».\n"
        "Например: <code>/delivery</code> или <code>/цена</code>."
        f"{hint}\n\n"
        "Использовать можно латинские и русские буквы, цифры и «_», до 32 символов."
    )
    await send_menu(chat_id, text, kb.as_markup(), parse_mode="HTML")


async def show_add_text_screen(chat_id: int, command: str, current: str | None = None) -> None:
    kb = InlineKeyboardBuilder()
    kb.button(text="◀️ Назад", callback_data="faq:backcmd")
    kb.button(text="✖️ Отмена", callback_data="faq:list")
    kb.adjust(1)

    text = (
        f"✏️ <b>Текст для</b> <code>{html.escape(command)}</code>\n\n"
        "Пришлите текст, который бот отправит клиенту. Можно в несколько строк."
    )
    if current:
        text += f"\n\nТекущий текст:\n{html.escape(shorten(current, 200))}"
    await send_menu(chat_id, text, kb.as_markup(), parse_mode="HTML")


async def show_draft_preview(chat_id: int, command: str, text: str) -> None:
    kb = InlineKeyboardBuilder()
    kb.button(text="💾 Сохранить", callback_data="faq:save")
    kb.button(text="✏️ Изменить текст", callback_data="faq:retext")
    kb.button(text="◀️ Назад", callback_data="faq:add")
    kb.button(text="✖️ Отмена", callback_data="faq:list")
    kb.adjust(1)

    builtin_note = ""
    if is_builtin(command):
        builtin_note = "\n\nЭто встроенная команда — её текст будет переопределён."

    body = (
        "🔍 <b>Проверьте шаблон</b>\n\n"
        f"Команда: <code>{html.escape(command)}</code>\n\n"
        # Превью ограничено: сообщение Telegram не должно превысить 4096 символов.
        f"<b>Ответ клиенту:</b>\n{html.escape(shorten(text, 1500))}"
        f"{builtin_note}"
    )
    await send_menu(chat_id, body, kb.as_markup(), parse_mode="HTML")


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
async def handle_owner_start(message: types.Message, state: FSMContext):
    """Приветствие владельца и панель управления"""
    # /start — «домой»: сбрасываем незавершённые шаги меню.
    await state.clear()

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

    await show_main_menu(message.chat.id, message.from_user.id)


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

        # Автоответчик по умолчанию выключен: пока владелец не включил его в меню
        # «🤖 Автоответчик», бот не пишет клиентам вообще.
        res_setting = await session.execute(
            select(BotSetting).where(BotSetting.user_id == owner.id)
        )
        setting = res_setting.scalar_one_or_none()
        if not setting or not setting.autoreply_enabled:
            return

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

        raw_text = message.text or message.caption or ""
        user_text = raw_text.lower()

        # 1. Шаблоны команд: встроенные (/addr, /price) и свои команды владельца.
        templates = await load_templates(owner.id)
        command = match_command(raw_text, [t.command for t in templates])
        if command:
            template = next(t for t in templates if t.command == command)
            markup = price_keyboard(bc_id) if command == "/price" else None
            await send_business_text(bc_id, message.chat.id, template.text, markup)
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


@business_router.callback_query(F.data == "menu_main")
async def cb_menu_main(callback: types.CallbackQuery, state: FSMContext):
    """Возврат в главное меню из любого экрана."""
    await state.clear()
    await show_main_menu(callback.message.chat.id, callback.from_user.id)
    await safe_answer(callback)


@business_router.callback_query(F.data == "auto:screen")
async def cb_auto_screen(callback: types.CallbackQuery):
    """Экран автоответчика: статус и переключатель."""
    await show_autoreply_screen(callback.message.chat.id, callback.from_user.id)
    await safe_answer(callback)


@business_router.callback_query(F.data == "auto:toggle")
async def cb_auto_toggle(callback: types.CallbackQuery):
    """Ручное включение/выключение автоответчика."""
    user = await get_user_by_telegram_id(callback.from_user.id)
    if user is None:
        await safe_answer(callback, "Сначала отправьте /start для регистрации профиля.")
        return

    enabled = not await get_autoreply_enabled(user.id)
    await set_autoreply_enabled(user.id, enabled)
    await show_autoreply_screen(callback.message.chat.id, callback.from_user.id)
    await safe_answer(
        callback,
        "🟢 Автоответчик включён" if enabled else "🔴 Автоответчик выключен",
    )


@business_router.callback_query(F.data.in_({"faq:list", "show_faq_list"}))
async def cb_faq_list(callback: types.CallbackQuery, state: FSMContext):
    """Список шаблонов владельца (и точка выхода из любого шага)."""
    await state.clear()
    await show_templates_list(callback.message.chat.id, callback.from_user.id)
    await safe_answer(callback)


@business_router.callback_query(F.data.startswith("faq:v:"))
async def cb_faq_view(callback: types.CallbackQuery):
    """Карточка одного шаблона."""
    command = callback.data.split(":", 2)[2]
    await show_template_card(callback.message.chat.id, callback.from_user.id, command)
    await safe_answer(callback)


@business_router.callback_query(F.data == "faq:add")
async def cb_faq_add(callback: types.CallbackQuery, state: FSMContext):
    """Шаг 1: добавление нового шаблона — ввод команды."""
    await state.clear()
    await state.set_state(TemplateFlow.command)
    await show_add_command_screen(callback.message.chat.id)
    await safe_answer(callback, "Пришлите команду, например /delivery")


@business_router.callback_query(F.data == "faq:backcmd")
async def cb_faq_backcmd(callback: types.CallbackQuery, state: FSMContext):
    """Назад к шагу ввода команды (предыдущий шаг мастера)."""
    data = await state.get_data()
    current = data.get("command")
    await state.set_state(TemplateFlow.command)
    await show_add_command_screen(callback.message.chat.id, current)
    await safe_answer(callback)


@business_router.callback_query(F.data == "faq:retext")
async def cb_faq_retext(callback: types.CallbackQuery, state: FSMContext):
    """Назад к шагу ввода текста (исправить текст перед сохранением)."""
    data = await state.get_data()
    command = data.get("command")
    if not command:
        await state.clear()
        await show_templates_list(callback.message.chat.id, callback.from_user.id)
        await safe_answer(callback, "Черновик потерян — начните заново", show_alert=True)
        return
    await state.set_state(TemplateFlow.text)
    await show_add_text_screen(callback.message.chat.id, command, data.get("text"))
    await safe_answer(callback)


@business_router.callback_query(F.data == "faq:save")
async def cb_faq_save(callback: types.CallbackQuery, state: FSMContext):
    """Сохранение черновика из мастера."""
    data = await state.get_data()
    command = data.get("command")
    text = data.get("text")
    if not command or not text:
        await state.clear()
        await show_templates_list(callback.message.chat.id, callback.from_user.id)
        await safe_answer(callback, "Черновик потерян — начните заново", show_alert=True)
        return

    user = await get_user_by_telegram_id(callback.from_user.id)
    if user is None:
        await safe_answer(callback, "Сначала отправьте /start для регистрации профиля.")
        return

    await save_template(user.id, command, text)
    await state.clear()
    await show_template_card(callback.message.chat.id, callback.from_user.id, command)
    await safe_answer(callback, f"✅ Шаблон {command} сохранён")


@business_router.callback_query(F.data.startswith("faq:edit:"))
async def cb_faq_edit(callback: types.CallbackQuery, state: FSMContext):
    """Изменение текста существующего шаблона (в том числе встроенного)."""
    command = callback.data.split(":", 2)[2]
    user = await get_user_by_telegram_id(callback.from_user.id)
    template = await get_template(user.id, command) if user else None
    if template is None:
        await safe_answer(callback, "Шаблон не найден")
        await show_templates_list(callback.message.chat.id, callback.from_user.id)
        return

    await state.clear()
    await state.update_data(command=command)
    await state.set_state(TemplateFlow.text)
    await show_add_text_screen(callback.message.chat.id, command, template.text)
    await safe_answer(callback, "Пришлите новый текст ответа")


@business_router.callback_query(F.data.startswith("faq:test:"))
async def cb_faq_test(callback: types.CallbackQuery):
    """Показывает владельцу, как клиент увидит ответ на команду."""
    command = callback.data.split(":", 2)[2]
    user = await get_user_by_telegram_id(callback.from_user.id)
    template = await get_template(user.id, command) if user else None
    if template is None:
        await safe_answer(callback, "Шаблон не найден")
        return

    await send_ephemeral(
        callback.message.chat.id,
        f"👀 Так клиент увидит ответ на {command}:\n\n{template.text}",
        parse_mode=None,
    )
    await safe_answer(callback)


@business_router.callback_query(F.data.startswith("faq:del:"))
async def cb_faq_delete_confirm(callback: types.CallbackQuery):
    """Подтверждение удаления своей команды."""
    command = callback.data.split(":", 2)[2]
    kb = InlineKeyboardBuilder()
    kb.button(text="🗑 Да, удалить", callback_data=f"faq:delok:{command}")
    kb.button(text="◀️ Назад", callback_data=f"faq:v:{command}")
    kb.adjust(1)
    await send_menu(
        callback.message.chat.id,
        f"Удалить команду <code>{html.escape(command)}</code>?\n\n"
        "Клиенты перестанут получать на неё ответ.",
        kb.as_markup(),
        parse_mode="HTML",
    )
    await safe_answer(callback)


@business_router.callback_query(F.data.startswith("faq:reset:"))
async def cb_faq_reset_confirm(callback: types.CallbackQuery):
    """Подтверждение возврата встроенного текста."""
    command = callback.data.split(":", 2)[2]
    kb = InlineKeyboardBuilder()
    kb.button(text="♻️ Да, вернуть встроенный текст", callback_data=f"faq:delok:{command}")
    kb.button(text="◀️ Назад", callback_data=f"faq:v:{command}")
    kb.adjust(1)
    await send_menu(
        callback.message.chat.id,
        f"Вернуть текст по умолчанию для <code>{html.escape(command)}</code>?\n\n"
        f"Будет снова: {html.escape(shorten(default_text(command) or '', 200))}",
        kb.as_markup(),
        parse_mode="HTML",
    )
    await safe_answer(callback)


@business_router.callback_query(F.data.startswith("faq:delok:"))
async def cb_faq_delete(callback: types.CallbackQuery):
    """Удаляет правило: свою команду целиком или переопределение встроенной."""
    command = callback.data.split(":", 2)[2]
    user = await get_user_by_telegram_id(callback.from_user.id)
    if user is None:
        await safe_answer(callback, "Сначала отправьте /start для регистрации профиля.")
        return

    await delete_template(user.id, command)
    if is_builtin(command):
        await show_template_card(callback.message.chat.id, callback.from_user.id, command)
        await safe_answer(callback, f"♻️ {command}: встроенный текст восстановлен")
    else:
        await show_templates_list(callback.message.chat.id, callback.from_user.id)
        await safe_answer(callback, f"🗑 Команда {command} удалена")


@business_router.message(StateFilter(TemplateFlow.command), F.chat.type == "private")
async def flow_enter_command(message: types.Message, state: FSMContext):
    """Шаг мастера: владелец присылает команду."""
    command = normalize_command(message.text)
    if command is None:
        await message.answer(
            "Команда должна начинаться с «/» и состоять из букв, цифр и «_».\n"
            "Например: /delivery"
        )
        return

    await state.update_data(command=command, text=None)
    await state.set_state(TemplateFlow.text)
    await show_add_text_screen(message.chat.id, command)


@business_router.message(StateFilter(TemplateFlow.text), F.chat.type == "private")
async def flow_enter_text(message: types.Message, state: FSMContext):
    """Шаг мастера: владелец присылает текст ответа."""
    text = normalize_reply(message.text)
    if not text:
        await message.answer("Текст не может быть пустым. Пришлите текст ответа.")
        return

    data = await state.get_data()
    command = data.get("command")
    if not command:
        await state.clear()
        await show_templates_list(message.chat.id, message.from_user.id)
        return

    await state.update_data(text=text)
    await show_draft_preview(message.chat.id, command, text)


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

    enabled = bool(user) and await get_autoreply_enabled(user.id)
    status_line = "включён" if enabled else "выключен"
    status_note = (
        "Все входящие сообщения клиентов обрабатываются автоматически."
        if enabled
        else "Автоответчик выключен — бот не отвечает клиентам. Включить: меню → 🤖 Автоответчик."
    )
    summary_text = (
        f"📊 **Итоги дня для @{callback.from_user.username or 'Вас'}:**\n\n"
        f"• Новых записей клиентов: **{total_bookings}**\n"
        f"• Оплачено счетов на сумму: **{total_payments:,.0f} ₽**\n"
        f"• Статус автоответчика: **{status_line}**\n\n"
        f"{status_note}"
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
