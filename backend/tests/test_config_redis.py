"""Сборка Redis URL: кавычки, порт в хосте, кодирование пароля."""
from app.core.config import Settings


def _settings(**kwargs) -> Settings:
    return Settings(_env_file=None, **kwargs)


def test_redis_url_strips_quotes_from_explicit_url():
    settings = _settings(REDIS_URL='  "redis://redis:6379/0"  ', REDIS_HOST="ignored")

    assert settings.redis_url == "redis://redis:6379/0"


def test_redis_url_does_not_duplicate_port_from_host():
    settings = _settings(REDIS_URL="", REDIS_HOST="redis:6379", REDIS_PORT=6379)

    assert settings.redis_url == "redis://redis:6379/0"


def test_redis_url_encodes_special_characters_in_password():
    settings = _settings(REDIS_URL="", REDIS_HOST="redis", REDIS_PASSWORD="p@ss:word")

    assert settings.redis_url == "redis://:p%40ss%3Aword@redis:6379/0"


def test_redis_url_without_password_has_no_at_sign():
    settings = _settings(REDIS_URL="", REDIS_HOST="redis")

    assert settings.redis_url == "redis://redis:6379/0"
