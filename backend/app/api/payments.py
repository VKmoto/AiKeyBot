from fastapi import APIRouter, Form, Request, Response
from app.services.payments import robokassa
from app.core.db import async_session
from app.models.database import Payment
from sqlalchemy import select

router = APIRouter(prefix="/payments", tags=["Payments"])


@router.post("/robokassa/result")
async def robokassa_result(
    OutSum: str = Form(...),
    InvId: str = Form(...),
    SignatureValue: str = Form(...)
):
    """
    ResultURL обработчик вебхука от Робокассы при успешной оплате клиентом.
    Робокасса требует ответ: 'OK<InvId>'.
    """
    is_valid = robokassa.check_result_signature(
        invoice_id=InvId,
        amount=OutSum,
        received_signature=SignatureValue
    )
    if not is_valid:
        return Response(content="Bad Signature", status_code=400)

    # Обновляем статус платежа в базе данных
    async with async_session() as session:
        result = await session.execute(select(Payment).where(Payment.invoice_id == InvId))
        payment = result.scalar_one_or_none()
        if payment:
            payment.status = "paid"
            await session.commit()

    return Response(content=f"OK{InvId}", media_type="text/plain")


@router.get("/robokassa/success")
async def robokassa_success(InvId: str):
    """SuccessURL страница перенаправления клиента после оплаты"""
    return {"status": "success", "message": f"Оплата счета {InvId} успешно завершена! Спасибо."}


@router.get("/robokassa/fail")
async def robokassa_fail(InvId: str):
    """FailURL страница при отмене или ошибке оплаты"""
    return {"status": "cancelled", "message": f"Оплата счета {InvId} была отменена."}
