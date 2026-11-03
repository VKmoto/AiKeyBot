import logging

from fastapi import APIRouter, Form, Response
from sqlalchemy import select

from app.core.db import async_session
from app.models.database import Payment
from app.services.payments import robokassa

logger = logging.getLogger("aikeybot.payments")

router = APIRouter(prefix="/payments", tags=["Payments"])


@router.post("/robokassa/result")
async def robokassa_result(
    OutSum: str = Form(...),
    InvId: str = Form(...),
    SignatureValue: str = Form(...)
):
    """
    ResultURL — серверное уведомление Робокассы об успешной оплате.

    По официальной документации скрипт ОБЯЗАН:
      1) сверить подпись SignatureValue (алгоритм и Пароль#2 из ЛК);
      2) при совпадении ответить текстом "OK{InvId}";
      3) при несовпадении — считать уведомление некорректным.

    Дополнительно (защита от подмены и повторов):
      - сверяем сумму OutSum с сохранённым заказом по копейкам;
      - идемпотентность: повторное уведомление о том же счёте не пересчитывается.
    """
    is_valid = robokassa.check_result_signature(
        invoice_id=InvId,
        out_sum=OutSum,
        received_signature=SignatureValue
    )
    if not is_valid:
        logger.warning("Robokassa ResultURL: неверная подпись для InvId=%s", InvId)
        return Response(content="Bad Signature", status_code=400)

    async with async_session() as session:
        result = await session.execute(select(Payment).where(Payment.invoice_id == InvId))
        payment = result.scalar_one_or_none()

        if payment is None:
            # Подпись валидна, но заказ не найден — не отвечаем OK, чтобы Робокасса повторила.
            logger.warning("Robokassa ResultURL: платёж InvId=%s не найден", InvId)
            return Response(content="Invoice not found", status_code=404)

        if not robokassa.amounts_match(OutSum, payment.amount):
            logger.warning(
                "Robokassa ResultURL: сумма не совпадает InvId=%s (получено %s, ожидалось %s)",
                InvId, OutSum, payment.amount,
            )
            return Response(content="Amount mismatch", status_code=400)

        if payment.status != "paid":
            payment.status = "paid"
            await session.commit()
            logger.info("Robokassa: платёж InvId=%s помечен как paid", InvId)

    return Response(content=f"OK{InvId}", media_type="text/plain")


@router.get("/robokassa/success")
async def robokassa_success(InvId: str):
    """SuccessURL страница перенаправления клиента после оплаты"""
    return {"status": "success", "message": f"Оплата счета {InvId} успешно завершена! Спасибо."}


@router.get("/robokassa/fail")
async def robokassa_fail(InvId: str):
    """FailURL страница при отмене или ошибке оплаты"""
    return {"status": "cancelled", "message": f"Оплата счета {InvId} была отменена."}
