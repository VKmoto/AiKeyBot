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
    """Страница возврата из Robokassa в стиле legal-экрана клавиатуры."""
    accent = "#12a150" if ok else "#b45309"
    safe_inv = html.escape(inv_id or "—")
    status = "Готово" if ok else "Не завершено"
    body = f"""<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#f3f4f6">
<title>{html.escape(title)} — AiKeyBot</title>
<style>
:root {{
  color-scheme: light dark;
  --bg: #f3f4f6;
  --card: #ffffff;
  --text: #111827;
  --muted: #6b7280;
  --border: #e5e7eb;
  --accent: #6366f1;
  --button-text: #ffffff;
  --mark: {accent};
}}
@media (prefers-color-scheme: dark) {{
  :root {{
    --bg: #18181b;
    --card: #232326;
    --text: #fafafa;
    --muted: #a1a1aa;
    --border: #3a3a40;
    --accent: #818cf8;
    --button-text: #111827;
  }}
}}
* {{ box-sizing: border-box; }}
body {{
  margin: 0;
  min-height: 100vh;
  background: var(--bg);
  color: var(--text);
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
  -webkit-font-smoothing: antialiased;
}}
.page {{
  width: min(420px, 100%);
  margin: 0 auto;
  padding: calc(24px + env(safe-area-inset-top)) 20px calc(24px + env(safe-area-inset-bottom));
}}
.brand {{
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 28px;
}}
.mark {{
  width: 42px;
  height: 42px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  background: var(--accent);
  color: var(--button-text);
  font-size: 20px;
  font-weight: 800;
}}
.brand-name {{
  font-size: 16px;
  font-weight: 650;
  letter-spacing: -0.01em;
}}
.card {{
  background: var(--card);
  border: 1px solid var(--border);
  border-radius: 22px;
  padding: 24px;
  box-shadow: 0 18px 45px rgba(16, 24, 40, .08);
}}
.status {{
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: {accent};
  font-size: 12px;
  font-weight: 700;
  letter-spacing: .04em;
  text-transform: uppercase;
  margin-bottom: 14px;
}}
.status::before {{
  content: "";
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
}}
h1 {{
  font-size: 27px;
  line-height: 1.2;
  letter-spacing: -0.03em;
  margin: 0 0 10px;
}}
p {{
  color: var(--muted);
  font-size: 14px;
  line-height: 1.55;
  margin: 0 0 16px;
}}
.invoice {{
  color: var(--muted);
  font-size: 12px;
  line-height: 1.4;
  padding-top: 4px;
}}
.button {{
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 52px;
  margin-top: 22px;
  padding: 14px 18px;
  border-radius: 16px;
  background: var(--accent);
  color: var(--button-text);
  text-decoration: none;
  font-size: 16px;
  font-weight: 700;
}}
.button:active {{ transform: scale(.99); }}
.fallback {{
  margin: 12px 0 0;
  color: var(--muted);
  font-size: 12px;
  text-align: center;
}}
.fallback a {{ color: var(--accent); }}
.support {{
  margin-top: 14px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.5;
  text-align: center;
}}
.support a {{ color: inherit; }}
@media (prefers-reduced-motion: reduce) {{
  .button {{ transition: none; }}
}}
</style>
</head>
<body>
<main class="page">
  <div class="brand">
    <div class="mark" aria-hidden="true">A</div>
    <div class="brand-name">AiKeyBot</div>
  </div>
  <section class="card">
    <div class="status">{status}</div>
    <h1>{html.escape(title)}</h1>
    <p>{html.escape(message)}</p>
    <p class="invoice">Счёт № {safe_inv}</p>
    <a class="button"
       href="intent://#Intent;package=com.aikeybot.keyboard;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;S.browser_fallback_url=https%3A%2F%2Faikeybot.ru%2F;end">
      Вернуться в приложение
    </a>
    <p class="fallback">
      Приложение не открылось?
      <a href="https://aikeybot.ru/">Открыть сайт</a>
    </p>
  </section>
  <p class="support">
    Если PRO не активировался, вернитесь в приложение и нажмите
    «Я оплатил — проверить». Поддержка:
    <a href="mailto:vkmoto@gmail.com">vkmoto@gmail.com</a> ·
    <a href="tel:+79384044419">+7 938 404-44-19</a>
  </p>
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
