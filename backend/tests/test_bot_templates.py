"""Тесты шаблонов бота и автоответчика: чистые правила, БД и поведение в бизнес-чате."""
from datetime import datetime
from types import SimpleNamespace

import pytest
from aiogram import types

import app.bot.bot as botmod
from app.bot.templates import (
    BUILTIN_PRICE_TEXT,
    MAX_REPLY_LENGTH,
    default_text,
    is_builtin,
    match_command,
    normalize_command,
    normalize_reply,
    shorten,
)
from app.core.db import async_session
from app.models.database import BotSetting, BusinessConnection, FaqRule, User
from tests.helpers import reset_db


class FakeBot:
    """Бот-заглушка: запоминает отправленные сообщения вместо вызовов Telegram."""

    def __init__(self):
        self.sent = []
        self.deleted = []
        self._next_id = 5000

    async def send_message(self, chat_id=None, text=None, **kwargs):
        self._next_id += 1
        self.sent.append(
            SimpleNamespace(chat_id=chat_id, text=text, kwargs=kwargs, message_id=self._next_id)
        )
        return SimpleNamespace(message_id=self._next_id)

    async def delete_message(self, chat_id, message_id):
        self.deleted.append((chat_id, message_id))


# ---------------------------------------------------------
# Чистые правила
# ---------------------------------------------------------

def test_normalize_command_accepts_slash_commands():
    assert normalize_command("/delivery") == "/delivery"
    assert normalize_command("  /Price  ") == "/price"
    assert normalize_command("/addr@MyBot") == "/addr"
    assert normalize_command("/цена") == "/цена"


def test_normalize_command_rejects_non_commands():
    assert normalize_command("delivery") is None
    assert normalize_command("") is None
    assert normalize_command(None) is None
    assert normalize_command("/") is None
    assert normalize_command("/bad!char") is None
    assert normalize_command("/bad/char") is None
    assert normalize_command("/" + "x" * 40) is None      # слишком длинная


def test_normalize_command_drops_arguments_after_command():
    # Как в Telegram: «/addr добрый день» — это команда /addr с аргументами.
    assert normalize_command("/addr добрый день") == "/addr"
    assert normalize_command("/дели вери") == "/дели"


def test_normalize_reply_trims_and_caps():
    assert normalize_reply("  привет  ") == "привет"
    assert normalize_reply(None) == ""
    assert len(normalize_reply("я" * (MAX_REPLY_LENGTH + 100))) == MAX_REPLY_LENGTH


def test_match_command_prefers_longest_and_requires_slash():
    commands = ["/price", "/price-list", "/addr"]
    # Своя длинная команда не должна перехватываться встроенной /price.
    assert match_command("/price-list", commands) == "/price-list"
    assert match_command("/price", commands) == "/price"
    assert match_command("/адрес", commands) is None
    assert match_command("прайс", commands) is None
    assert match_command("/addr добрый день", commands) == "/addr"


def test_builtin_templates_are_available():
    assert is_builtin("/addr") and is_builtin("/price")
    assert not is_builtin("/delivery")
    assert default_text("/price") == BUILTIN_PRICE_TEXT
    assert default_text("/delivery") is None


def test_shorten_makes_one_line_preview():
    assert shorten("первая\nвторая   строка", 100) == "первая вторая строка"
    assert shorten("я" * 100, 10).endswith("…")
    assert len(shorten("я" * 100, 10)) == 10


# ---------------------------------------------------------
# БД: шаблоны и автоответчик
# ---------------------------------------------------------

async def _make_owner(telegram_id: int = 777) -> User:
    async with async_session() as session:
        user = User(telegram_id=telegram_id, tier="pro")
        session.add(user)
        await session.flush()
        session.add(BusinessConnection(connection_id="conn-1", user_id=user.id))
        await session.commit()
        return user


@pytest.mark.asyncio
async def test_templates_start_with_two_builtins():
    await reset_db()
    user = await _make_owner()

    templates = await botmod.load_templates(user.id)

    assert [t.command for t in templates] == ["/addr", "/price"]
    assert all(t.is_builtin and not t.is_overridden for t in templates)


@pytest.mark.asyncio
async def test_builtin_template_can_be_overridden_and_reset():
    await reset_db()
    user = await _make_owner()

    await botmod.save_template(user.id, "/addr", "Мой адрес: Тверь")
    overridden = await botmod.get_template(user.id, "/addr")
    assert overridden is not None
    assert overridden.is_overridden
    assert overridden.text == "Мой адрес: Тверь"

    await botmod.delete_template(user.id, "/addr")
    reset = await botmod.get_template(user.id, "/addr")
    assert reset is not None
    assert not reset.is_overridden
    assert reset.text == default_text("/addr")


@pytest.mark.asyncio
async def test_custom_command_appears_in_list_and_can_be_deleted():
    await reset_db()
    user = await _make_owner()

    await botmod.save_template(user.id, "/delivery", "Доставка по Москве — 500 ₽")
    commands = [t.command for t in await botmod.load_templates(user.id)]
    assert "/delivery" in commands

    custom = await botmod.get_template(user.id, "/delivery")
    assert custom is not None and custom.is_custom and custom.is_overridden

    await botmod.delete_template(user.id, "/delivery")
    assert await botmod.get_template(user.id, "/delivery") is None


@pytest.mark.asyncio
async def test_autoreply_is_off_by_default():
    await reset_db()
    user = await _make_owner()

    assert await botmod.get_autoreply_enabled(user.id) is False

    await botmod.set_autoreply_enabled(user.id, True)
    assert await botmod.get_autoreply_enabled(user.id) is True

    await botmod.set_autoreply_enabled(user.id, False)
    assert await botmod.get_autoreply_enabled(user.id) is False


# ---------------------------------------------------------
# Поведение бота в бизнес-чате
# ---------------------------------------------------------

def _client_message(text: str, user_id: int = 42) -> types.Message:
    return types.Message(
        message_id=1,
        date=datetime(2026, 11, 6, 9, 0, tzinfo=None),
        chat=types.Chat(id=555, type="private"),
        from_user=types.User(id=user_id, is_bot=False, first_name="Клиент"),
        text=text,
        business_connection_id="conn-1",
    )


async def _set_autoreply(user: User, enabled: bool) -> None:
    async with async_session() as session:
        session.add(BotSetting(user_id=user.id, autoreply_enabled=enabled))
        await session.commit()


@pytest.mark.asyncio
async def test_bot_is_silent_when_autoresponder_is_off(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    user = await _make_owner()
    # Ни строки в bot_settings — автоответчик выключен по умолчанию.
    async with async_session() as session:
        session.add(
            FaqRule(
                user_id=user.id,
                trigger_keyword="/addr",
                reply_text="Мой адрес: Тверь",
                is_command=True,
            )
        )
        await session.commit()

    await botmod.handle_incoming_business_message(_client_message("/addr"))

    assert fake.sent == []


@pytest.mark.asyncio
async def test_bot_answers_builtin_and_custom_commands_when_enabled(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    user = await _make_owner()
    await _set_autoreply(user, True)
    await botmod.save_template(user.id, "/delivery", "Доставка по Москве — 500 ₽")

    await botmod.handle_incoming_business_message(_client_message("/delivery"))
    await botmod.handle_incoming_business_message(_client_message("/addr"))

    texts = [m.text for m in fake.sent]
    assert texts[0] == "Доставка по Москве — 500 ₽"
    assert texts[1] == default_text("/addr")
    # Обычный шаблон приходит без кнопок.
    assert fake.sent[0].kwargs.get("reply_markup") is None


@pytest.mark.asyncio
async def test_price_reply_keeps_booking_buttons_and_accepts_override(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    user = await _make_owner()
    await _set_autoreply(user, True)

    await botmod.handle_incoming_business_message(_client_message("/price"))
    assert fake.sent[-1].text == BUILTIN_PRICE_TEXT
    assert fake.sent[-1].kwargs.get("reply_markup") is not None

    await botmod.save_template(user.id, "/price", "Мой прайс: 5 000 ₽")
    await botmod.handle_incoming_business_message(_client_message("/price"))
    assert fake.sent[-1].text == "Мой прайс: 5 000 ₽"
    assert fake.sent[-1].kwargs.get("reply_markup") is not None


# ---------------------------------------------------------
# Экраны меню
# ---------------------------------------------------------

@pytest.mark.asyncio
async def test_templates_screen_lists_commands_and_actions(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    await _make_owner()

    await botmod.show_templates_list(chat_id=777, telegram_id=777)

    text = fake.sent[-1].text
    assert "/addr" in text and "/price" in text
    buttons = [
        button.text for row in fake.sent[-1].kwargs["reply_markup"].inline_keyboard for button in row
    ]
    assert "/addr" in buttons
    assert "➕ Добавить новый" in buttons
    assert "◀️ Назад" in buttons


@pytest.mark.asyncio
async def test_main_menu_shows_autoresponder_state(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    user = await _make_owner()

    await botmod.show_main_menu(chat_id=777, telegram_id=777)
    buttons = [
        button.text for row in fake.sent[-1].kwargs["reply_markup"].inline_keyboard for button in row
    ]
    assert "🤖 Автоответчик: ВЫКЛ" in buttons

    await _set_autoreply(user, True)
    await botmod.show_main_menu(chat_id=777, telegram_id=777)
    buttons = [
        button.text for row in fake.sent[-1].kwargs["reply_markup"].inline_keyboard for button in row
    ]
    assert "🤖 Автоответчик: ВКЛ" in buttons
