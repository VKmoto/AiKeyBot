import html
import logging

from fastapi import APIRouter, Form, Request, Response
from fastapi.responses import HTMLResponse
from sqlalchemy import select

from app.core.db import async_session
from app.models.database import DeviceOrder, Payment, utcnow
from app.services import billing, outbox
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
        # Блокируем строку платежа/заказа: повторное уведомление не должно
        # продлить подписку второй раз, пока первая транзакция ещё идёт.
        result = await session.execute(
            select(Payment).where(Payment.invoice_id == InvId).with_for_update()
        )
        payment = result.scalar_one_or_none()

        if payment is None:
            # Не платёж за услугу — возможно, это подписка PRO на устройство.
            order_res = await session.execute(
                select(DeviceOrder)
                .where(DeviceOrder.invoice_id == InvId)
                .with_for_update()
            )
            order = order_res.scalar_one_or_none()
            if order is None:
                # Подпись валидна, но заказ не найден — не отвечаем OK, чтобы Робокасса повторила.
                logger.warning("Robokassa ResultURL: платёж InvId=%s не найден", InvId)
                return Response(content="Invoice not found", status_code=404)

            if not robokassa.amounts_match(OutSum, order.amount):
                logger.warning(
                    "Robokassa ResultURL: сумма не совпадает InvId=%s (получено %s, ожидалось %s)",
                    InvId, OutSum, order.amount,
                )
                return Response(content="Amount mismatch", status_code=400)

            if order.status != "paid":
                now = utcnow()
                order.status = "paid"
                order.paid_at = now
                # Подписка принадлежит устройству: продлеваем её на оплаченный срок.
                await billing.extend_device_pro(session, order.device_id, order.days, now)
                logger.info(
                    "Robokassa: подписка InvId=%s оплачена (+%s дней, устройство %s)",
                    InvId, order.days, order.device_id,
                )

            await billing.record_payment_event(
                session, InvId, "robokassa_result", {"out_sum": OutSum}
            )
            await outbox.enqueue(
                session,
                "payment_succeeded",
                {
                    "invoice_id": InvId,
                    "device_id": order.device_id,
                    "days": order.days,
                    "amount": str(order.amount),
                },
                dedupe_key=f"payment:{InvId}",
            )
            await session.commit()
            return Response(content=f"OK{InvId}", media_type="text/plain")

        if not robokassa.amounts_match(OutSum, payment.amount):
            logger.warning(
                "Robokassa ResultURL: сумма не совпадает InvId=%s (получено %s, ожидалось %s)",
                InvId, OutSum, payment.amount,
            )
            return Response(content="Amount mismatch", status_code=400)

        if payment.status != "paid":
            payment.status = "paid"
            logger.info("Robokassa: платёж InvId=%s помечен как paid", InvId)

        await billing.record_payment_event(
            session, InvId, "robokassa_result", {"out_sum": OutSum}
        )
        await session.commit()

    return Response(content=f"OK{InvId}", media_type="text/plain")


def _payment_page(title: str, message: str, inv_id: str, ok: bool) -> HTMLResponse:
    """Простая страница возврата из Robokassa вместо JSON в браузере."""
    accent = "#12a150" if ok else "#b45309"
    safe_inv = html.escape(inv_id or "—")
    body = f"""<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{html.escape(title)} — AiKeyBot</title>
<style>
:root {{ color-scheme: dark light; }}
body {{ margin: 0; min-height: 100vh; display: grid; place-items: center;
  background: #f6f7fb; color: #101828;
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; }}
.card {{ width: min(420px, calc(100% - 32px)); box-sizing: border-box;
  background: #fff; border: 1px solid #e4e7ee; border-radius: 22px;
  padding: 28px 24px; box-shadow: 0 18px 45px rgba(16,24,40,.10); }}
.mark {{ width: 44px; height: 44px; border-radius: 13px; display: grid;
  place-items: center; color: #fff; background: {accent}; font-weight: 800; }}
h1 {{ font-size: 24px; line-height: 1.2; margin: 20px 0 10px; }}
p {{ color: #5b6472; line-height: 1.55; margin: 0 0 14px; }}
.inv {{ font-size: 12px; color: #5b6472; }}
a.button {{ display: block; text-align: center; text-decoration: none; margin-top: 22px;
  padding: 14px 18px; border-radius: 14px; color: #fff; background: #6366f1;
  font-weight: 700; }}
@media (prefers-color-scheme: dark) {{
  body {{ background: #18181b; color: #fafafa; }}
  .card {{ background: #232326; border-color: #3a3a40; }}
  p, .inv {{ color: #a1a1aa; }}
}}
</style>
</head>
<body>
<main class="card">
  <div class="mark">A</div>
  <h1>{html.escape(title)}</h1>
  <p>{html.escape(message)}</p>
  <p class="inv">Счёт № {safe_inv}</p>
  <a class="button" href="https://aikeybot.ru/">Вернуться на сайт</a>
</main>
</body>
</html>"""
    return HTMLResponse(body)


async def _callback_inv_id(request: Request) -> str:
    """Success/Fail могут прийти GET или POST — читаем InvId из обоих."""
    value = request.query_params.get("InvId", "")
    if not value and request.method == "POST":
        form = await request.form()
        value = str(form.get("InvId", ""))
    return value


@router.api_route("/robokassa/success", methods=["GET", "POST"])
async def robokassa_success(request: Request):
    """SuccessURL: показываем понятную страницу и просим вернуться в приложение."""
    inv_id = await _callback_inv_id(request)
    return _payment_page(
        "Оплата прошла",
        "Вернитесь в приложение AiKeyBot и нажмите «Я оплатил — проверить», "
        "если PRO ещё не активировался.",
        inv_id,
        ok=True,
    )


@router.api_route("/robokassa/fail", methods=["GET", "POST"])
async def robokassa_fail(request: Request):
    """FailURL: оплата отменена или не завершена."""
    inv_id = await _callback_inv_id(request)
    return _payment_page(
        "Оплата не завершена",
        "Деньги не списаны. Можно вернуться в приложение и попробовать снова.",
        inv_id,
        ok=False,
    )
