"""Sprint 2: durable Telegram updates и transactional outbox.

Revision ID: 0002_sprint2
Revises: 0001_baseline
Create Date: 2026-11-09
"""
from alembic import op
import sqlalchemy as sa

revision = "0002_sprint2"
down_revision = "0001_baseline"
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    inspector = sa.inspect(bind)

    # На чистой БД baseline (0001) создаёт таблицы по актуальным моделям, включая
    # эти. Тогда 0002 только фиксирует версию и не падает на существующих таблицах.
    if not inspector.has_table("telegram_updates"):
        op.create_table(
                "telegram_updates",
            sa.Column("id", sa.Integer(), primary_key=True),
            sa.Column("update_id", sa.BigInteger(), nullable=False),
            sa.Column("payload", sa.Text(), nullable=False),
            sa.Column("status", sa.String(length=16), nullable=False, server_default="pending"),
            sa.Column("attempts", sa.Integer(), nullable=False, server_default="0"),
            sa.Column("created_at", sa.DateTime(), nullable=False),
            sa.Column("processed_at", sa.DateTime(), nullable=True),
            sa.Column("next_attempt_at", sa.DateTime(), nullable=True),
            sa.Column("last_error", sa.Text(), nullable=True),
        )
        op.create_index("ix_telegram_updates_update_id", "telegram_updates", ["update_id"], unique=True)
    if not inspector.has_table("outbox_messages"):
        op.create_table(
                "outbox_messages",
            sa.Column("id", sa.Integer(), primary_key=True),
            sa.Column("kind", sa.String(length=32), nullable=False),
            sa.Column("payload", sa.Text(), nullable=False, server_default="{}"),
            sa.Column("dedupe_key", sa.String(length=128), nullable=True),
            sa.Column("status", sa.String(length=16), nullable=False, server_default="pending"),
            sa.Column("attempts", sa.Integer(), nullable=False, server_default="0"),
            sa.Column("created_at", sa.DateTime(), nullable=False),
            sa.Column("next_attempt_at", sa.DateTime(), nullable=True),
            sa.Column("processed_at", sa.DateTime(), nullable=True),
            sa.Column("last_error", sa.Text(), nullable=True),
        )
        op.create_index("ix_outbox_messages_kind", "outbox_messages", ["kind"])
        op.create_index("ix_outbox_messages_dedupe_key", "outbox_messages", ["dedupe_key"], unique=True)

def downgrade() -> None:
    op.drop_index("ix_outbox_messages_dedupe_key", table_name="outbox_messages")
    op.drop_index("ix_outbox_messages_kind", table_name="outbox_messages")
    op.drop_table("outbox_messages")
    op.drop_index("ix_telegram_updates_update_id", table_name="telegram_updates")
    op.drop_table("telegram_updates")
