import hashlib
import hmac
import itertools
import time
from decimal import Decimal, InvalidOperation
from urllib.parse import urlencode

from app.core.config import settings


class RobokassaService:
    """
    Сервис формирования платёжных ссылок и валидации уведомлений Робокассы.

    Реализовано по официальной документации:
    https://docs.robokassa.ru/ru/pay-interface (инициализация оплаты)
    https://docs.robokassa.ru/ru/notifications-and-redirects (ResultURL)

    Ключевые правила:
    - Подпись оплаты:  "MerchantLogin:OutSum:InvId:Пароль#1"  (без модификаторов)
    - Подпись ResultURL: "OutSum:InvId:Пароль#2"
    - Алгоритм (md5/sha256) должен совпадать с настройками магазина.
    - Ответ на ResultURL обязан быть "OK{InvId}".
    """

    PAYMENT_BASE_URL = "https://auth.robokassa.ru/Merchant/Index.aspx"

    def __init__(self):
        self.merchant_login = settings.ROBOKASSA_MERCHANT_LOGIN
        self.password_1 = settings.ROBOKASSA_PASSWORD_1
        self.password_2 = settings.ROBOKASSA_PASSWORD_2
        self.is_test = 1 if settings.ROBOKASSA_IS_TEST else 0
        self.hash_algorithm = settings.ROBOKASSA_HASH_ALGORITHM.lower()

    # ------------------------------------------------------------------
    # Хелперы
    # ------------------------------------------------------------------
    def _sign(self, raw: str) -> str:
        data = raw.encode("utf-8")
        if self.hash_algorithm == "sha256":
            return hashlib.sha256(data).hexdigest()
        return hashlib.md5(data).hexdigest()

    @staticmethod
    def format_amount(amount) -> str:
        """
        Сумма к оплате строго с двумя знаками после запятой (Робокасса — рублёвый
        шлюз): '3000.00'. Работает и с Decimal (деньги в базе хранятся Decimal).
        """
        return str(Decimal(str(amount)).quantize(Decimal("0.01")))

    _inv_counter = itertools.count()

    @staticmethod
    def generate_invoice_id() -> str:
        """
        Уникальный номер счёта (InvId), валидный для Робокассы:
        целое число в диапазоне 1 .. 9223372036854775807 (2^63 - 1).

        Гарантия уникальности: наносекундный таймстамп + монотонный счётчик процесса,
        поэтому даже два вызова в одну наносекунду дают разные значения.
        """
        # time.time_ns() ~ 1.7e18 < 9.22e18 (int64 max); + небольшой счётчик не выходит за диапазон.
        return str(time.time_ns() + next(RobokassaService._inv_counter))

    # ------------------------------------------------------------------
    # Инициализация оплаты
    # ------------------------------------------------------------------
    def generate_payment_link(self, invoice_id: str, amount: float, description: str) -> str:
        """
        Формирует GET-ссылку на платёжную страницу Робокассы.
        Все параметры URL-кодируются (включая Description с пробелами и кириллицей).
        """
        out_sum = self.format_amount(amount)
        signature = self._sign(f"{self.merchant_login}:{out_sum}:{invoice_id}:{self.password_1}")

        params = {
            "MerchantLogin": self.merchant_login,
            "OutSum": out_sum,
            "InvId": invoice_id,
            "Description": description,
            "SignatureValue": signature,
            "Encoding": "utf-8",
            "IsTest": self.is_test,
        }
        return f"{self.PAYMENT_BASE_URL}?{urlencode(params)}"

    # ------------------------------------------------------------------
    # Валидация ResultURL
    # ------------------------------------------------------------------
    def check_result_signature(self, invoice_id: str, out_sum: str, received_signature: str) -> bool:
        """
        Проверка подписи серверного уведомления ResultURL.
        out_sum передаётся "как есть" из формы (в проде может содержать 6 знаков после запятой).
        """
        raw = f"{out_sum}:{invoice_id}:{self.password_2}"
        expected = self._sign(raw)
        return hmac.compare_digest(expected, received_signature.lower())

    @staticmethod
    def amounts_match(received: str, expected) -> bool:
        """
        Сверка суммы уведомления с сохранённой суммой заказа.
        Сравнение до 8 знаков после запятой ('1e-8') — устойчиво и к рублёвым
        '3000.00' vs '3000.000000', и к криптовалютным суммам (USDT).
        """
        try:
            got = Decimal(received).quantize(Decimal("0.00000001"))
            want = Decimal(str(expected)).quantize(Decimal("0.00000001"))
        except (InvalidOperation, ValueError):
            return False
        return got == want


robokassa = RobokassaService()