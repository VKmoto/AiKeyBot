"""Baseline: полная схема на момент внедрения Alembic.

Revision ID: 0001_baseline
Revises:
Create Date: 2026-11-09

Это стартовая миграция: она создаёт отсутствующие таблицы по текущим моделям.
Дальнейшие изменения схемы — обычные ревизии `alembic revision --autogenerate`.
"""
from alembic import op

from app.models.database import Base

revision = "0001_baseline"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    Base.metadata.create_all(bind=bind, checkfirst=True)


def downgrade() -> None:
    bind = op.get_bind()
    Base.metadata.drop_all(bind=bind)
