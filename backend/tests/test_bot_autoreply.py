"""Тесты автоответчика бота: по умолчанию выключен, включается вручную.

Шаблоны команд переехали в клавиатуру (см. tests/test_templates_api.py и
keyboard/app/src/test/.../TemplatesTest.kt), поэтому здесь проверяется только
поведение автоответчика в бизнес-чате.
"""
from datetime import datetime
from types import SimpleNamespace

import pytest
from aiogram import types

import app.bot.bot as botmod
from app.core.db import async_session
from app.models.database import BotSetting, BusinessConnection, User
from tests.helpers import reset_db


class FakeBot:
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


async def _make_owner(telegram_id: int = 777) -> User:
    async with async_session() as session:
        user = User(telegram_id=telegram_id, tier="pro")
        session.add(user)
        await session.flush()
        session.add(BusinessConnection(connection_id="conn-1", user_id=user.id))
        await session.commit()
        return user


async def _set_autoreply(user: User, enabled: bool) -> None:
    async with async_session() as session:
        session.add(BotSetting(user_id=user.id, autoreply_enabled=enabled))
        await session.commit()


def _client_message(text: str, user_id: int = 42) -> types.Message:
    return types.Message(
        message_id=1,
        date=datetime(2026, 11, 6, 9, 0),
        chat=types.Chat(id=555, type="private"),
        from_user=types.User(id=user_id, is_bot=False, first_name="Клиент"),
        text=text,
        business_connection_id="conn-1",
    )


@pytest.mark.asyncio
async def test_autoreply_is_off_by_default():
    await reset_db()
    user = await _make_owner()
    assert await botmod.get_autoreply_enabled(user.id) is False


@pytest.mark.asyncio
async def test_autoreply_can_be_toggled():
    await reset_db()
    user = await _make_owner()

    await botmod.set_autoreply_enabled(user.id, True)
    assert await botmod.get_autoreply_enabled(user.id) is True

    await botmod.set_autoreply_enabled(user.id, False)
    assert await botmod.get_autoreply_enabled(user.id) is False


@pytest.mark.asyncio
async def test_bot_is_silent_while_autoreply_is_off(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    await _make_owner()
    # Ни строки в bot_settings — автоответчик выключен по умолчанию.

    await botmod.handle_incoming_business_message(_client_message("записаться на консультацию"))

    assert fake.sent == []


@pytest.mark.asyncio
async def test_bot_replies_when_autoreply_is_on(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)
    user = await _make_owner()
    await _set_autoreply(user, True)

    # «записаться» отвечает клавиатурой слотов и не требует нейросети.
    await botmod.handle_incoming_business_message(_client_message("хочу записаться"))

    assert len(fake.sent) == 1
    assert "слот" in fake.sent[0].text.lower()
    assert fake.sent[0].kwargs.get("reply_markup") is not None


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
    # Шаблонов в боте больше нет.
    assert all("FAQ" not in text for text in buttons)

    await _set_autoreply(user, True)
    await botmod.show_main_menu(chat_id=777, telegram_id=777)
    buttons = [
        button.text for row in fake.sent[-1].kwargs["reply_markup"].inline_keyboard for button in row
    ]
    assert "🤖 Автоответчик: ВКЛ" in buttons
