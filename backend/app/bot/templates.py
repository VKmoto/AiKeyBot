"""Шаблоны быстрых ответов бота: встроенные команды и чистые правила работы с ними.

Шаблон — это команда (например ``/addr``) и текст, который бот отправит клиенту
от имени владельца, когда клиент напишет эту команду в бизнес-чате.

* Встроенные шаблоны (``/addr``, ``/price``) работают всегда, даже если владелец
  ничего не настраивал.
* Владелец может переопределить текст встроенного шаблона или добавить свои
  команды — они хранятся в таблице ``faq_rules``.

Модуль намеренно не зависит от aiogram и БД: правила проверяются unit-тестами.
"""
from __future__ import annotations

from dataclasses import dataclass

# Тексты по умолчанию. Обычный текст без Markdown: владелец может прислать
# что угодно, а невалидная разметка ломала бы отправку сообщения.
BUILTIN_ADDR_TEXT = (
    "📍 Наш адрес: г. Москва, ул. Тверская 12. "
    "Мы работаем ежедневно с 10:00 до 20:00. Ждем вас!"
)

BUILTIN_PRICE_TEXT = (
    "💼 Наш актуальный прайс-лист:\n"
    "• Консультация (1 час): 3 000 ₽\n"
    "• Полный аудит: 7 500 ₽\n"
    "• Месячное сопровождение: 25 000 ₽"
)

#: Встроенные команды и их текст по умолчанию.
BUILTIN_TEMPLATES: dict[str, str] = {
    "/addr": BUILTIN_ADDR_TEXT,
    "/price": BUILTIN_PRICE_TEXT,
}

#: У Telegram лимит 4096 символов на сообщение — оставляем запас.
MAX_REPLY_LENGTH = 3900

#: Ограничение на длину самой команды (включая «/»).
MAX_COMMAND_LENGTH = 32


@dataclass(frozen=True)
class TemplateView:
    """Шаблон в том виде, в каком его показывает меню."""

    command: str
    text: str
    is_builtin: bool
    #: У встроенного шаблона есть свой текст; у своей команды — всегда True.
    is_overridden: bool

    @property
    def is_custom(self) -> bool:
        return not self.is_builtin


def normalize_command(raw: str | None) -> str | None:
    """
    Приводит ввод владельца к виду ``/команда``.

    Возвращает ``None``, если это не команда: без «/», с пробелами/знаками внутри
    или слишком длинная. Регистр понижается, ``@botname`` отрезается — как в Telegram.
    """
    candidate = (raw or "").strip().lower()
    if not candidate.startswith("/"):
        return None

    head = candidate.split(maxsplit=1)[0].split("@", 1)[0]
    body = head[1:]
    if not body or len(head) > MAX_COMMAND_LENGTH:
        return None
    if not all(ch.isalnum() or ch == "_" for ch in body):
        return None
    return head


def normalize_reply(raw: str | None) -> str:
    """Обрезает текст ответа по краям и по лимиту Telegram."""
    return (raw or "").strip()[:MAX_REPLY_LENGTH]


def is_builtin(command: str) -> bool:
    return command in BUILTIN_TEMPLATES


def default_text(command: str) -> str | None:
    """Текст встроенного шаблона или None, если команда своя."""
    return BUILTIN_TEMPLATES.get(command)


def match_command(message_text: str | None, commands: list[str]) -> str | None:
    """
    Ищет команду, с которой начинается сообщение клиента.

    Сообщение должно начинаться с команды (как и раньше с ``/addr``).
    Команды проверяются от длинных к коротким: своя ``/price-list`` не должна
    перехватываться встроенной ``/price``.
    """
    text = (message_text or "").strip().lower()
    if not text.startswith("/"):
        return None
    for command in sorted(commands, key=len, reverse=True):
        if text.startswith(command):
            return command
    return None


def shorten(text: str, limit: int = 60) -> str:
    """Однострочное превью текста для списка шаблонов."""
    flat = " ".join(text.split())
    if len(flat) <= limit:
        return flat
    return flat[: limit - 1].rstrip() + "…"
