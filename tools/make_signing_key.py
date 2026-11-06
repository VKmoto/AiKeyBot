"""Генерация ключа подписи Android APK без Java (keytool).

Создаёт самоподписанный сертификат и PKCS#12-хранилище, которое понимают
Android Gradle Plugin и apksigner. Нужно только `cryptography`.

Запуск:
    python tools/make_signing_key.py .signing

Результат в каталоге .signing:
    aikeybot-release.p12  — keystore (НЕ коммитить)
    aikeybot-release.b64  — base64 для GitHub Secret KEYSTORE_BASE64
    password.txt          — пароль (KEYSOTRE_PASSWORD = KEY_PASSWORD)
    github-secrets.txt    — те же значения в готовом виде для копирования
"""
from __future__ import annotations

import base64
import datetime
import secrets
import string
import sys
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

#: Alias внутри хранилища. Должен совпадать с KEY_ALIAS в GitHub Secrets.
ALIAS = "aikeybot"
VALIDITY_DAYS = 10000


def main() -> int:
    out_dir = Path(sys.argv[1] if len(sys.argv) > 1 else ".signing")
    out_dir.mkdir(parents=True, exist_ok=True)

    keystore = out_dir / "aikeybot-release.p12"
    b64_file = out_dir / "aikeybot-release.b64"
    password_file = out_dir / "password.txt"
    secrets_file = out_dir / "github-secrets.txt"

    if keystore.exists():
        print(f"Ключ уже существует: {keystore}")
        password = password_file.read_text(encoding="utf-8").strip() if password_file.exists() else ""
        if not password:
            print("Пароль не найден рядом с ключом — восстановите его из менеджера паролей.", file=sys.stderr)
            return 1
    else:
        key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        now = datetime.datetime.now(datetime.timezone.utc)
        subject = x509.Name(
            [
                x509.NameAttribute(NameOID.COMMON_NAME, ALIAS),
                x509.NameAttribute(NameOID.ORGANIZATION_NAME, ALIAS),
                x509.NameAttribute(NameOID.COUNTRY_NAME, "RU"),
            ]
        )
        certificate = (
            x509.CertificateBuilder()
            .subject_name(subject)
            .issuer_name(subject)
            .public_key(key.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - datetime.timedelta(days=1))
            .not_valid_after(now + datetime.timedelta(days=VALIDITY_DAYS))
            .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
            .sign(key, hashes.SHA256())
        )

        # Пароль только из строчных букв и цифр: его удобно вводить и копировать.
        password = "".join(secrets.choice(string.ascii_lowercase + string.digits) for _ in range(24))

        p12_bytes = pkcs12.serialize_key_and_certificates(
            name=ALIAS.encode("ascii"),
            key=key,
            cert=certificate,
            cas=None,
            encryption_algorithm=serialization.BestAvailableEncryption(password.encode("utf-8")),
        )
        keystore.write_bytes(p12_bytes)
        password_file.write_text(password, encoding="utf-8")

        # Проверяем, что хранилище читается тем же паролем.
        loaded_key, loaded_cert, _ = pkcs12.load_key_and_certificates(p12_bytes, password.encode("utf-8"))
        assert loaded_key is not None and loaded_cert is not None, "PKCS#12 не читается"

        fingerprint = loaded_cert.fingerprint(hashes.SHA256()).hex().upper()
        print(f"Ключ создан: {keystore}")
        print(f"Отпечаток SHA256: {':'.join(fingerprint[i:i + 2] for i in range(0, len(fingerprint), 2))}")

    p12_bytes = keystore.read_bytes()
    b64 = base64.b64encode(p12_bytes).decode("ascii")
    b64_file.write_text(b64, encoding="ascii")

    secrets_file.write_text(
        "GitHub -> Settings -> Secrets and variables -> Actions -> New repository secret\n"
        "\n"
        f"KEYSTORE_BASE64={b64}\n"
        f"KEYSTORE_PASSWORD={password}\n"
        f"KEY_ALIAS={ALIAS}\n"
        f"KEY_PASSWORD={password}\n"
        "KEYSTORE_TYPE=PKCS12\n",
        encoding="utf-8",
    )

    print()
    print("Значения для GitHub Secrets:")
    print(f"  KEYSTORE_BASE64   : {len(b64)} символов (файл {b64_file})")
    print(f"  KEYSTORE_PASSWORD : {password}")
    print(f"  KEY_ALIAS         : {ALIAS}")
    print(f"  KEY_PASSWORD      : {password}")
    print("  KEYSTORE_TYPE     : PKCS12")
    print()
    print(f"Готовый файл для копирования: {secrets_file}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
