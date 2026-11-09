"""Property-based инварианты подписки (Hypothesis, иначе skip)."""
from datetime import datetime, timedelta

import pytest

hypothesis = pytest.importorskip("hypothesis")
from hypothesis import given, settings, strategies as st  # noqa: E402

from app.services import subscription  # noqa: E402


@given(
    days=st.integers(min_value=1, max_value=3650),
    current_offset=st.integers(min_value=-4000, max_value=4000),
)
@settings(max_examples=200, deadline=None)
def test_extend_until_is_monotonic_and_adds_days(days: int, current_offset: int):
    now = datetime(2026, 1, 1, 12, 0, 0)
    current = now + timedelta(days=current_offset)

    result = subscription.extend_until(current, days, now)

    assert result > now
    base = current if current > now else now
    assert result == base + timedelta(days=days)


@given(code=st.text(min_size=0, max_size=40))
@settings(max_examples=100, deadline=None)
def test_normalize_recovery_code_is_alnum_upper(code: str):
    normalized = subscription.normalize_recovery_code(code)
    assert normalized == normalized.upper()
    assert all(ch.isalnum() for ch in normalized)


@given(value=st.text(max_size=100))
def test_hash_secret_is_stable_and_hex(value: str):
    first = subscription.hash_secret(value)
    assert first == subscription.hash_secret(value)
    assert len(first) == 64
    int(first, 16)
