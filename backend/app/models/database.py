from datetime import datetime, timezone
from decimal import Decimal
from sqlalchemy import (
    BigInteger,
    Boolean,
    DateTime,
    ForeignKey,
    Integer,
    Numeric,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column, relationship


def utcnow() -> datetime:
    """Наивное UTC-время (совместимо с DateTime без timezone), без deprecated utcnow()."""
    return datetime.now(timezone.utc).replace(tzinfo=None)


class Base(DeclarativeBase):
    pass


class User(Base):
    """Пользователь системы (владелец бизнес-аккаунта)"""
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(primary_key=True)
    telegram_id: Mapped[int] = mapped_column(Integer, unique=True, index=True)
    username: Mapped[str | None] = mapped_column(String(64), nullable=True)
    tier: Mapped[str] = mapped_column(String(16), default="start")  # start | pro | business
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    business_connection: Mapped["BusinessConnection | None"] = relationship(back_populates="user", uselist=False)
    bookings: Mapped[list["Booking"]] = relationship(back_populates="user")
    payments: Mapped[list["Payment"]] = relationship(back_populates="user")


class BusinessConnection(Base):
    """Активная сессия подключения Telegram Business"""
    __tablename__ = "business_connections"

    id: Mapped[int] = mapped_column(primary_key=True)
    connection_id: Mapped[str] = mapped_column(String(128), unique=True, index=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    can_reply: Mapped[bool] = mapped_column(Boolean, default=True)
    is_enabled: Mapped[bool] = mapped_column(Boolean, default=True)
    takeover_paused_until: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)

    user: Mapped["User"] = relationship(back_populates="business_connection")


class KeyboardTemplate(Base):
    """Шаблон команды, сохранённый клавиатурой.

    Клавиатура держит шаблоны у себя и раз в час присылает их на сервер, чтобы
    автоответчик мог использовать их в работе ИИ: подсказать нейросети, какие
    команды есть у владельца и что в них написано. Храним по устройству —
    у каждого пользователя клавиатуры свои шаблоны.
    """

    __tablename__ = "keyboard_templates"

    id: Mapped[int] = mapped_column(primary_key=True)
    #: Владелец в боте (MASTER_TELEGRAM_ID); None, если владелец ещё не привязан.
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id"), nullable=True, index=True)
    device_id: Mapped[str] = mapped_column(String(64), index=True)
    command: Mapped[str] = mapped_column(String(32))
    text: Mapped[str] = mapped_column(Text)
    is_prompt: Mapped[bool] = mapped_column(Boolean, default=False)
    synced_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class DeviceLink(Base):
    """Связь клавиатуры (device_id) с пользователем бота.

    Опознание пользователя: одноразовый код из бота вводится в настройках
    клавиатуры, после чего все шаблоны этого устройства привязываются к его
    владельцу и автоответчик может их использовать.
    """

    __tablename__ = "device_links"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class PairingCode(Base):
    """Одноразовый код привязки клавиатуры (выдаётся в боте, живёт 15 минут)."""

    __tablename__ = "pairing_codes"

    id: Mapped[int] = mapped_column(primary_key=True)
    code: Mapped[str] = mapped_column(String(16), unique=True, index=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime)
    used_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    used_by_device: Mapped[str | None] = mapped_column(String(64), nullable=True)


class DeviceToken(Base):
    """Долгоживущий токен устройства — доказательство права на PRO.

    Выдаётся при активации подписки (оплата или промокод) и хранится на телефоне.
    В базе лежит только хэш: утечка базы не даёт возможность пользоваться PRO.
    """

    __tablename__ = "device_tokens"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    last_used_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class DeviceApiKey(Base):
    """Персональный ключ устройства вместо общего SECRET_KEY из сборки.

    Выдаётся при первом запуске (`POST /keyboard/register`) и живёт постоянно:
    в базе только хэш, на телефоне — сам ключ. При смене ключа старый отзывается.
    """

    __tablename__ = "device_api_keys"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), index=True)
    key_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class OwnerDevice(Base):
    """Устройство владельца: первое подключившееся, у него есть переключатель PRO/START.

    Назначается при первой регистрации ключа. Все остальные устройства идут
    стандартным путём — подписка или промокод.
    """

    __tablename__ = "owner_devices"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class OwnerClaimCode(Base):
    """Одноразовый код из бота: назначает ЭТО устройство устройством владельца.

    Нужен после переустановки приложения или замены телефона, когда device_id
    меняется: владелец подтверждает себя через Telegram-бота, а не через сервер.
    """

    __tablename__ = "owner_claim_codes"

    id: Mapped[int] = mapped_column(primary_key=True)
    code_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime)
    used_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    used_by_device: Mapped[str | None] = mapped_column(String(64), nullable=True)


class DeviceOverride(Base):
    """Dev-Mode владельца: принудительный тариф для одного устройства.

    Нужен, чтобы тестировать Start и Pro на своём телефоне, не трогая
    оплаченную подписку и не завися от MASTER_DEV_KEY в проверке PRO.
    """

    __tablename__ = "device_overrides"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    tier: Mapped[str] = mapped_column(String(16), default="pro")  # start | pro
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class DeviceOrder(Base):
    """Заказ подписки PRO на устройство: 100 ₽/мес или 1000 ₽/год."""

    __tablename__ = "device_orders"

    id: Mapped[int] = mapped_column(primary_key=True)
    invoice_id: Mapped[str] = mapped_column(String(128), unique=True, index=True)
    device_id: Mapped[str] = mapped_column(String(64), index=True)
    plan: Mapped[str] = mapped_column(String(16), default="month")  # month | year
    days: Mapped[int] = mapped_column(Integer)
    amount: Mapped[Decimal] = mapped_column(Numeric(18, 8))
    currency: Mapped[str] = mapped_column(String(8), default="RUB")
    status: Mapped[str] = mapped_column(String(16), default="pending")  # pending | paid
    #: Секрет, по которому приложение забирает токен после оплаты.
    claim_hash: Mapped[str] = mapped_column(String(64), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    paid_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    claimed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class RecoveryCode(Base):
    """Код восстановления PRO: переносит подписку на новое устройство."""

    __tablename__ = "recovery_codes"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), index=True)
    code_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    used_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    used_by_device: Mapped[str | None] = mapped_column(String(64), nullable=True)


class BotSetting(Base):
    """Настройки автоответчика владельца.

    Отдельная таблица, а не колонка в ``users``: схема создаётся через
    ``Base.metadata.create_all``, который добавляет только новые таблицы —
    новая колонка в уже существующей таблице на проде не появилась бы.

    По умолчанию автоответчик **выключен**: пока владелец сам его не включит,
    бот не отвечает клиентам в бизнес-чатах.
    """

    __tablename__ = "bot_settings"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"), unique=True, index=True)
    autoreply_enabled: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)


class Booking(Base):
    """Записи клиентов на услуги"""
    __tablename__ = "bookings"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    client_tg_id: Mapped[int] = mapped_column(Integer)
    client_name: Mapped[str | None] = mapped_column(String(128), nullable=True)
    service_name: Mapped[str] = mapped_column(String(128))
    slot_time: Mapped[str] = mapped_column(String(64))  # например: "04.11 14:00"
    status: Mapped[str] = mapped_column(String(32), default="confirmed")  # pending | confirmed | cancelled
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    user: Mapped["User"] = relationship(back_populates="bookings")


class BotMessage(Base):
    """Служебные сообщения бота в ЛС владельца: меню (одно) и эфемерные панели."""
    __tablename__ = "bot_messages"

    id: Mapped[int] = mapped_column(primary_key=True)
    chat_id: Mapped[int] = mapped_column(BigInteger, index=True)
    message_id: Mapped[int] = mapped_column(BigInteger)
    kind: Mapped[str] = mapped_column(String(16), index=True)  # menu | ephemeral
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class Device(Base):
    """Устройство клавиатуры: тариф Pro, активированный промокодом."""
    __tablename__ = "devices"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    pro_until: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class TelegramUpdate(Base):
    """Очередь обновлений Telegram: быстрый ack вебхука и дедупликация.

    Вебхук только сохраняет update и сразу отвечает 200. Обработка идёт в
    отдельном воркере, поэтому медленный AI-ответ не заставляет Telegram
    повторять доставку. Уникальный ``update_id`` защищает от дублей даже после
    рестарта и при нескольких воркерах.
    """

    __tablename__ = "telegram_updates"

    id: Mapped[int] = mapped_column(primary_key=True)
    update_id: Mapped[int] = mapped_column(BigInteger, unique=True, index=True)
    payload: Mapped[str] = mapped_column(Text)
    status: Mapped[str] = mapped_column(String(16), default="pending")  # pending | processing | done | failed
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    processed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    next_attempt_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    last_error: Mapped[str | None] = mapped_column(Text, nullable=True)


class OutboxMessage(Base):
    """Transactional outbox: события, которые нельзя терять.

    Событие пишется в той же транзакции, что и бизнес-изменение (например,
    оплата), а отправляет его воркер. ``dedupe_key`` не даёт поставить одно и
    то же событие дважды.
    """

    __tablename__ = "outbox_messages"

    id: Mapped[int] = mapped_column(primary_key=True)
    kind: Mapped[str] = mapped_column(String(32), index=True)
    payload: Mapped[str] = mapped_column(Text, default="{}")
    dedupe_key: Mapped[str | None] = mapped_column(String(128), unique=True, nullable=True, index=True)
    status: Mapped[str] = mapped_column(String(16), default="pending")  # pending | processing | done | failed
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    next_attempt_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    processed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    last_error: Mapped[str | None] = mapped_column(Text, nullable=True)


class PaymentEvent(Base):
    """Журнал уведомлений платёжного провайдера (идемпотентность и аудит).

    Каждое валидное уведомление Робокассы сохраняется один раз: уникальная пара
    ``invoice_id + event_type`` не даёт обработать повтор и оставляет след для
    разбора спорных оплат.
    """

    __tablename__ = "payment_events"
    __table_args__ = (
        UniqueConstraint("invoice_id", "event_type", name="uq_payment_events_invoice_type"),
    )

    id: Mapped[int] = mapped_column(primary_key=True)
    invoice_id: Mapped[str] = mapped_column(String(128), index=True)
    event_type: Mapped[str] = mapped_column(String(32))
    payload: Mapped[str] = mapped_column(Text, default="")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    processed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class PromoCode(Base):
    """Одноразовый промокод на 30 дней Pro."""
    __tablename__ = "promo_codes"

    id: Mapped[int] = mapped_column(primary_key=True)
    code: Mapped[str] = mapped_column(String(32), unique=True, index=True)
    created_by: Mapped[int] = mapped_column(BigInteger, default=0)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    redeemed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    redeemed_by_device: Mapped[str | None] = mapped_column(String(64), nullable=True)
    pro_until: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class Payment(Base):
    """Платежи и инвойсы (Робокасса / ЮKassa / CryptoBot)"""
    __tablename__ = "payments"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    invoice_id: Mapped[str] = mapped_column(String(128), unique=True, index=True)
    client_tg_id: Mapped[int] = mapped_column(Integer)
    # Деньги хранятся как Decimal (Numeric), а не float: точность до 8 знаков после
    # запятой, что нужно для криптовалютных сумм (например, USDT с длинными дробями).
    amount: Mapped[Decimal] = mapped_column(Numeric(18, 8))
    currency: Mapped[str] = mapped_column(String(8), default="RUB")  # RUB | USDT | ...
    provider: Mapped[str] = mapped_column(String(32), default="robokassa")  # robokassa | yookassa | cryptobot
    status: Mapped[str] = mapped_column(String(32), default="pending")  # pending | paid | failed
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    user: Mapped["User"] = relationship(back_populates="payments")
