import hashlib
from app.core.config import settings


class RobokassaService:
    """Сервис формирования платежных ссылок и валидации чеков Робокассы"""

    def __init__(self):
        self.merchant_login = settings.ROBOKASSA_MERCHANT_LOGIN
        self.password_1 = settings.ROBOKASSA_PASSWORD_1
        self.password_2 = settings.ROBOKASSA_PASSWORD_2
        self.is_test = 1 if settings.ROBOKASSA_IS_TEST else 0

    def generate_payment_link(self, invoice_id: str, amount: float, description: str) -> str:
        """Генерация прямой ссылки на оплату с цифровой подписью MD5"""
        formatted_amount = f"{amount:.2f}"
        # Формирование MD5 подписи: sMerchantLogin:nOutSum:nInvId:sPassword1
        raw_signature = f"{self.merchant_login}:{formatted_amount}:{invoice_id}:{self.password_1}"
        signature = hashlib.md5(raw_signature.encode("utf-8")).hexdigest()

        base_url = "https://auth.robokassa.ru/Merchant/Index.aspx"
        params = [
            f"MerchantLogin={self.merchant_login}",
            f"OutSum={formatted_amount}",
            f"InvId={invoice_id}",
            f"Description={description}",
            f"SignatureValue={signature}",
            f"IsTest={self.is_test}"
        ]
        return f"{base_url}?{'&'.join(params)}"

    def check_result_signature(self, invoice_id: str, amount: str, received_signature: str) -> bool:
        """Проверка контрольной суммы в ResultURL вебхуке от Робокассы"""
        raw_signature = f"{amount}:{invoice_id}:{self.password_2}"
        expected = hashlib.md5(raw_signature.encode("utf-8")).hexdigest()
        return expected.lower() == received_signature.lower()


robokassa = RobokassaService()
