"""Тесты жизненного цикла сообщений бота: одно меню + эфемерные панели."""
from types import SimpleNamespace

import pytest
from sqlalchemy import select

import app.bot.bot as botmod
from app.bot.bot import (
    build_slots_keyboard,
    clear_ephemeral,
    resolve_business_owner,
    send_ephemeral,
    send_menu,
)
from app.core.db import async_session
from app.models.database import BotMessage, BusinessConnection, User
from tests.helpers import reset_db


class FakeBot:
    def __init__(self):
        self.sent = []
        self.deleted = []
        self._next_id = 1000

    async def send_message(self, chat_id, text, **kwargs):
        self._next_id += 1
        self.sent.append((chat_id, text, self._next_id))
        return SimpleNamespace(message_id=self._next_id)

    async def delete_message(self, chat_id, message_id):
        self.deleted.append((chat_id, message_id))


async def _rows(chat_id: int, kind: str):
    async with async_session() as session:
        result = await session.execute(
            select(BotMessage).where(
                BotMessage.chat_id == chat_id, BotMessage.kind == kind
            )
        )
        return result.scalars().all()


@pytest.mark.asyncio
async def test_send_menu_keeps_single_menu(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)

    await send_menu(1, "menu 1", None)
    await send_menu(1, "menu 2", None)

    assert [item[1] for item in fake.sent] == ["menu 1", "menu 2"]
    # Новое меню появилось первым, затем удалено старое.
    assert fake.deleted == [(1, 1001)]
    assert len(await _rows(1, "menu")) == 1


@pytest.mark.asyncio
async def test_send_menu_clears_ephemeral(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)

    await send_ephemeral(3, "long info")
    await send_menu(3, "menu", None)

    assert (3, 1001) in fake.deleted
    assert await _rows(3, "ephemeral") == []


@pytest.mark.asyncio
async def test_clear_ephemeral_deletes_all(monkeypatch):
    await reset_db()
    fake = FakeBot()
    monkeypatch.setattr(botmod, "bot", fake)

    await send_ephemeral(4, "a")
    await send_ephemeral(4, "b")
    await clear_ephemeral(4)

    assert fake.deleted == [(4, 1001), (4, 1002)]
    assert await _rows(4, "ephemeral") == []


def test_slots_keyboard_uses_opaque_connection_id():
    markup = build_slots_keyboard("conn-xyz")
    data = [button.callback_data for row in markup.inline_keyboard for button in row]
    assert data
    assert all(item.startswith("slot#conn-xyz#") for item in data)


@pytest.mark.asyncio
async def test_resolve_business_owner_by_connection_id():
    await reset_db()
    async with async_session() as session:
        user = User(telegram_id=777, tier="pro")
        session.add(user)
        await session.flush()
        session.add(BusinessConnection(connection_id="conn-1", user_id=user.id))
        await session.commit()

    row = await resolve_business_owner("conn-1")
    assert row is not None
    _connection, owner = row
    assert owner.telegram_id == 777
    assert await resolve_business_owner("missing") is None
