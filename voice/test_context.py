"""Unit tests for context.py: the ISO-timestamp formatting, the exactly-one-of validation on
record_call (F1), and the bounded retry-with-backoff on record_call (F3). All network calls are
mocked — nothing here talks to a real backend (see task-5 report / fix report for the end-to-end
verification against a real running backend).

Run:  .venv/bin/pytest test_context.py -v
"""

import os
from datetime import datetime, timezone
from unittest.mock import patch

import httpx
import pytest

os.environ.setdefault("EXPRESSAI_BACKEND_URL", "http://example.invalid")
os.environ.setdefault("EXPRESSAI_INTERNAL_TOKEN", "test-token")

import context  # noqa: E402


def _response(status_code: int, json_body: dict | None = None) -> httpx.Response:
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/calls")
    return httpx.Response(status_code=status_code, request=request, json=json_body)


STARTED = datetime(2026, 8, 6, 9, 0, 0, tzinfo=timezone.utc)
ENDED = datetime(2026, 8, 6, 9, 1, 30, tzinfo=timezone.utc)


def _record_call_kwargs(**overrides):
    kwargs = dict(
        external_call_id="SCL_test",
        direction="INBOUND",
        outcome="COMPLETED",
        started_at=STARTED,
        ended_at=ENDED,
        duration_seconds=90,
        transcript="cliente: hola",
        summary=None,
        conversation_id="conv-1",
    )
    kwargs.update(overrides)
    return kwargs


# --- _to_iso ------------------------------------------------------------------------------------


def test_to_iso_renders_a_trailing_z_not_a_utc_offset():
    # Jackson's default Instant deserializer expects "...Z", not the "+00:00" form
    # datetime.isoformat() produces on its own.
    rendered = context._to_iso(STARTED)
    assert rendered.endswith("Z")
    assert "+00:00" not in rendered


def test_to_iso_treats_a_naive_datetime_as_utc():
    naive = datetime(2026, 8, 6, 9, 0, 0)
    assert context._to_iso(naive) == context._to_iso(STARTED)


# --- record_call: exactly one of conversation_id / (called, caller) -----------------------------


def test_record_call_rejects_neither_conversation_id_nor_numbers():
    with pytest.raises(ValueError):
        context.record_call(**_record_call_kwargs(conversation_id=None))


def test_record_call_rejects_both_conversation_id_and_numbers():
    with pytest.raises(ValueError):
        context.record_call(
            **_record_call_kwargs(conversation_id="conv-1", called="34600000091",
                                   caller="34600000092"))


def test_record_call_accepts_called_and_caller_in_place_of_conversation_id():
    with patch("context.httpx.post", return_value=_response(201)) as post:
        context.record_call(
            **_record_call_kwargs(conversation_id=None, called="34600000091",
                                   caller="34600000092"))
    payload = post.call_args.kwargs["json"]
    assert payload["conversationId"] is None
    assert payload["called"] == "34600000091"
    assert payload["caller"] == "34600000092"


# --- record_call: F3 bounded retry with backoff --------------------------------------------------


def test_record_call_succeeds_on_the_first_attempt_without_sleeping():
    sleeps = []
    with patch("context.httpx.post", return_value=_response(201)) as post:
        context.record_call(**_record_call_kwargs(), sleep_fn=sleeps.append)
    assert post.call_count == 1
    assert sleeps == []


def test_record_call_retries_a_5xx_and_succeeds_on_a_later_attempt():
    sleeps = []
    responses = [_response(503), _response(201)]
    with patch("context.httpx.post", side_effect=responses) as post:
        context.record_call(**_record_call_kwargs(), sleep_fn=sleeps.append)
    assert post.call_count == 2
    # Slept once, between the failed first attempt and the successful second one.
    assert sleeps == [context._RECORD_CALL_BACKOFF_SECONDS[0]]


def test_record_call_retries_a_network_error_and_succeeds_on_a_later_attempt():
    sleeps = []
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/calls")
    with patch(
        "context.httpx.post",
        side_effect=[httpx.ConnectError("connection refused", request=request), _response(201)],
    ) as post:
        context.record_call(**_record_call_kwargs(), sleep_fn=sleeps.append)
    assert post.call_count == 2
    assert len(sleeps) == 1


def test_record_call_exhausts_retries_and_raises_backend_error():
    sleeps = []
    with patch("context.httpx.post", return_value=_response(503)) as post:
        with pytest.raises(context.BackendError):
            context.record_call(**_record_call_kwargs(), sleep_fn=sleeps.append)
    assert post.call_count == context._RECORD_CALL_MAX_ATTEMPTS
    # One sleep between each pair of attempts: max_attempts - 1.
    assert len(sleeps) == context._RECORD_CALL_MAX_ATTEMPTS - 1


def test_record_call_does_not_retry_a_4xx_and_fails_fast():
    # A 4xx means the request itself is wrong (bad shape, unknown conversation, an
    # externalCallId/conversationId mismatch) — retrying would not change the outcome, and would
    # waste the shutdown callback's limited time budget.
    sleeps = []
    with patch("context.httpx.post", return_value=_response(400)) as post:
        with pytest.raises(context.BackendError):
            context.record_call(**_record_call_kwargs(), sleep_fn=sleeps.append)
    assert post.call_count == 1
    assert sleeps == []


def test_record_call_respects_a_custom_max_attempts():
    sleeps = []
    with patch("context.httpx.post", return_value=_response(503)) as post:
        with pytest.raises(context.BackendError):
            context.record_call(**_record_call_kwargs(), sleep_fn=sleeps.append, max_attempts=1)
    assert post.call_count == 1
    assert sleeps == []


# --- fetch_session / request_handoff: unchanged behaviour still holds ---------------------------


def test_fetch_session_raises_backend_error_on_a_non_2xx_response():
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    response = httpx.Response(status_code=401, request=request)
    with patch("context.httpx.get", return_value=response):
        with pytest.raises(context.BackendError):
            context.fetch_session(called="34600000091", caller="34600000092")


def test_fetch_session_parses_a_successful_response():
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "hola",
        "greetingInstruction": "saluda",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
        "catalog": [
            {"sellableId": "s1", "name": "Feijoada", "priceMinor": 1150, "currency": "eur",
             "stock": None},
        ],
    }
    response = httpx.Response(status_code=200, request=request, json=body)
    with patch("context.httpx.get", return_value=response):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.bot_id == "bot-1"
    assert session.conversation_id == "conv-1"
    assert session.transfer_available is True
    assert session.catalog == body["catalog"]


def test_fetch_session_defaults_catalog_to_empty_when_the_key_is_absent():
    # Resilience, not a contract change: an older/mismatched backend response should empty the
    # catalog (no selling) rather than fail the whole /session call over an unrelated field.
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "hola",
        "greetingInstruction": "saluda",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
    }
    response = httpx.Response(status_code=200, request=request, json=body)
    with patch("context.httpx.get", return_value=response):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.catalog == []


def test_fetch_session_parses_reminders_enabled_when_true():
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "hola",
        "greetingInstruction": "saluda",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
        "remindersEnabled": True,
    }
    response = httpx.Response(status_code=200, request=request, json=body)
    with patch("context.httpx.get", return_value=response):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.reminders_enabled is True


def test_fetch_session_defaults_reminders_enabled_to_false_when_the_key_is_absent():
    # Same resilience rule as catalog: an older/mismatched backend response should withhold the
    # reminder tool rather than fail the whole /session call over one unrelated field.
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "hola",
        "greetingInstruction": "saluda",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
    }
    response = httpx.Response(status_code=200, request=request, json=body)
    with patch("context.httpx.get", return_value=response):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.reminders_enabled is False


# --- schedule_reminder: POST /reminders ----------------------------------------------------------


def _reminders_response(status_code: int, json_body: dict | None = None) -> httpx.Response:
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/reminders")
    return httpx.Response(status_code=status_code, request=request, json=json_body)


def test_schedule_reminder_posts_the_expected_payload():
    body = {"date": "2026-09-01", "time": "09:00"}
    with patch("context.httpx.post", return_value=_reminders_response(200, body)) as post:
        result = context.schedule_reminder(
            conversation_id="conv-1",
            fire_at_iso="2026-09-01T09:00",
            instruction="El negocio ha reabierto",
        )
    payload = post.call_args.kwargs["json"]
    assert payload["conversationId"] == "conv-1"
    assert payload["fireAtIso"] == "2026-09-01T09:00"
    assert payload["instruction"] == "El negocio ha reabierto"
    assert payload["menuDish"] is None
    assert result == {"date": "2026-09-01", "time": "09:00"}


def test_schedule_reminder_passes_menu_dish_through_when_given():
    body = {"date": "2026-08-10", "time": "10:00"}
    with patch("context.httpx.post", return_value=_reminders_response(200, body)) as post:
        context.schedule_reminder(
            conversation_id="conv-1",
            fire_at_iso="2026-08-10T10:00",
            instruction="Recuerda el dia de feijoada",
            menu_dish="Feijoada",
        )
    assert post.call_args.kwargs["json"]["menuDish"] == "Feijoada"


def test_schedule_reminder_raises_backend_error_on_a_non_2xx_response():
    # A 4xx here is a real refusal (past time, too far out, disabled) — never silently swallowed
    # into a fabricated confirmation.
    with patch("context.httpx.post", return_value=_reminders_response(400)):
        with pytest.raises(context.BackendError):
            context.schedule_reminder(
                conversation_id="conv-1", fire_at_iso="2026-09-01T09:00", instruction="Avisar")


def test_schedule_reminder_raises_backend_error_on_an_unexpected_body_shape():
    with patch("context.httpx.post", return_value=_reminders_response(200, {"date": "2026-09-01"})):
        with pytest.raises(context.BackendError):
            context.schedule_reminder(
                conversation_id="conv-1", fire_at_iso="2026-09-01T09:00", instruction="Avisar")


def test_request_handoff_raises_backend_error_on_failure():
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/handoff")
    response = httpx.Response(status_code=400, request=request)
    with patch("context.httpx.post", return_value=response):
        with pytest.raises(context.BackendError):
            context.request_handoff(conversation_id="conv-1", reason="")


# --- place_order: POST /checkout -----------------------------------------------------------------


def _checkout_response(status_code: int, json_body: dict | None = None) -> httpx.Response:
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/checkout")
    return httpx.Response(status_code=status_code, request=request, json=json_body)


_CHECKOUT_BODY = {
    "paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": "eur",
    "sentToWhatsapp": True,
}


def test_place_order_posts_lines_and_fulfilment():
    body = {
        "paymentId": "pay-1", "itemCount": 2, "totalMinor": 2300, "currency": "eur",
        "sentToWhatsapp": True,
    }
    with patch("context.httpx.post", return_value=_checkout_response(200, body)) as post:
        result = context.place_order(
            conversation_id="conv-1",
            lines=[{"sellableId": "sellable-1", "quantity": 2}],
            fulfilment={"mode": "DELIVERY", "address": "Ronda Magdalena 70"},
            client_order_id="order-1",
        )
    payload = post.call_args.kwargs["json"]
    assert payload["conversationId"] == "conv-1"
    assert payload["lines"] == [{"sellableId": "sellable-1", "quantity": 2}]
    assert payload["fulfilment"] == {"mode": "DELIVERY", "address": "Ronda Magdalena 70"}
    assert payload["clientOrderId"] == "order-1"
    assert payload["note"] is None
    assert result["paymentId"] == "pay-1"
    assert result["itemCount"] == 2
    assert result["totalMinor"] == 2300
    assert result["currency"] == "eur"
    assert result["sentToWhatsapp"] is True


def test_place_order_passes_note_through_when_given():
    body = {
        "paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": "eur",
        "sentToWhatsapp": True,
    }
    with patch("context.httpx.post", return_value=_checkout_response(200, body)) as post:
        context.place_order(
            conversation_id="conv-1",
            lines=[{"sellableId": "sellable-1", "quantity": 1}],
            fulfilment={"mode": "PICKUP", "address": None},
            client_order_id="order-1",
            note="sin cebolla",
        )
    assert post.call_args.kwargs["json"]["note"] == "sin cebolla"


def test_place_order_raises_backend_error_on_a_non_2xx_response():
    with patch("context.httpx.post", return_value=_checkout_response(400)):
        with pytest.raises(context.BackendError):
            context.place_order(
                conversation_id="conv-1",
                lines=[{"sellableId": "sellable-1", "quantity": 1}],
                fulfilment={"mode": "PICKUP", "address": None},
                client_order_id="order-1",
            )


def test_place_order_raises_backend_error_on_a_network_failure():
    sleeps = []
    with patch("context.httpx.post", side_effect=httpx.ConnectError("boom")):
        with pytest.raises(context.BackendError):
            context.place_order(
                conversation_id="conv-1",
                lines=[{"sellableId": "sellable-1", "quantity": 1}],
                fulfilment={"mode": "PICKUP", "address": None},
                client_order_id="order-1",
                sleep_fn=sleeps.append,
            )


# --- place_order: C2, retry inside ONE call under ONE key ----------------------------------------
# The server call mints a Stripe session AND does a WABA send (15s timeout of its own), so
# exceeding the old 10s client timeout was routine — on a request that had already succeeded. The
# tool then told the model it could try again, and the next invocation minted a FRESH
# clientOrderId, so the backend's ledger could not match the two: a second Stripe checkout and a
# second payment link, on a system with no refund capability.


def test_the_checkout_timeout_is_above_the_servers_realistic_worst_case():
    # The server's own WABA send times out at 15s and a Stripe session mint sits on top of it.
    assert context._CHECKOUT_TIMEOUT_SECONDS > 15.0
    with patch("context.httpx.post",
               return_value=_checkout_response(200, _CHECKOUT_BODY)) as post:
        context.place_order(
            conversation_id="conv-1",
            lines=[{"sellableId": "sellable-1", "quantity": 1}],
            fulfilment={"mode": "PICKUP", "address": None},
            client_order_id="order-1",
        )
    assert post.call_args.kwargs["timeout"] == context._CHECKOUT_TIMEOUT_SECONDS


def test_a_timed_out_checkout_is_retried_under_the_same_key_and_returns_the_replayed_result():
    # The load-bearing assertion: every attempt carries the SAME clientOrderId, which is what lets
    # the backend recognise attempt 2 as a replay of attempt 1 rather than mint a second checkout.
    sleeps = []
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/checkout")
    with patch(
        "context.httpx.post",
        side_effect=[
            httpx.ReadTimeout("timed out", request=request),
            _checkout_response(200, _CHECKOUT_BODY),
        ],
    ) as post:
        result = context.place_order(
            conversation_id="conv-1",
            lines=[{"sellableId": "sellable-1", "quantity": 1}],
            fulfilment={"mode": "PICKUP", "address": None},
            client_order_id="order-1",
            sleep_fn=sleeps.append,
        )

    assert post.call_count == 2
    keys = {call.kwargs["json"]["clientOrderId"] for call in post.call_args_list}
    assert keys == {"order-1"}
    assert result["paymentId"] == "pay-1"
    assert len(sleeps) == 1


def test_a_checkout_that_never_answers_raises_outcome_unknown_not_a_plain_failure():
    # "Unknown" and "failed" must be distinguishable: the caller may offer to retry a refusal, and
    # must never offer to retry a timeout.
    sleeps = []
    request = httpx.Request("POST", "http://example.invalid/api/internal/voice/checkout")
    with patch("context.httpx.post",
               side_effect=httpx.ReadTimeout("timed out", request=request)) as post:
        with pytest.raises(context.BackendOutcomeUnknown):
            context.place_order(
                conversation_id="conv-1",
                lines=[{"sellableId": "sellable-1", "quantity": 1}],
                fulfilment={"mode": "PICKUP", "address": None},
                client_order_id="order-1",
                sleep_fn=sleeps.append,
            )
    assert post.call_count == context._CHECKOUT_MAX_ATTEMPTS
    assert len(sleeps) == context._CHECKOUT_MAX_ATTEMPTS - 1


def test_a_4xx_refusal_is_definite_and_never_retried():
    # A refusal (vacation, unknown sellable, outside the service window) is a fact: nothing was
    # minted, so retrying only delays the same answer — and it is NOT an unknown outcome.
    sleeps = []
    with patch("context.httpx.post", return_value=_checkout_response(400)) as post:
        with pytest.raises(context.BackendError) as raised:
            context.place_order(
                conversation_id="conv-1",
                lines=[{"sellableId": "sellable-1", "quantity": 1}],
                fulfilment={"mode": "PICKUP", "address": None},
                client_order_id="order-1",
                sleep_fn=sleeps.append,
            )
    assert not isinstance(raised.value, context.BackendOutcomeUnknown)
    assert post.call_count == 1
    assert sleeps == []


def test_a_5xx_is_retried_because_a_replay_under_the_same_key_is_a_no_op():
    sleeps = []
    with patch(
        "context.httpx.post",
        side_effect=[_checkout_response(503), _checkout_response(200, _CHECKOUT_BODY)],
    ) as post:
        result = context.place_order(
            conversation_id="conv-1",
            lines=[{"sellableId": "sellable-1", "quantity": 1}],
            fulfilment={"mode": "PICKUP", "address": None},
            client_order_id="order-1",
            sleep_fn=sleeps.append,
        )
    assert post.call_count == 2
    assert result["sentToWhatsapp"] is True


# --- order_status: GET /orders/{paymentId} -------------------------------------------------------


def _orders_response(status_code: int, json_body: dict | None = None) -> httpx.Response:
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/orders/pay-1")
    return httpx.Response(status_code=status_code, request=request, json=json_body)


def test_order_status_reports_paid():
    body = {"paymentId": "pay-1", "status": "COMPLETED", "paid": True}
    with patch("context.httpx.get", return_value=_orders_response(200, body)):
        result = context.order_status("pay-1")
    assert result["paid"] is True
    assert result["status"] == "COMPLETED"


def test_order_status_reports_not_paid_for_a_pending_payment():
    body = {"paymentId": "pay-1", "status": "PENDING", "paid": False}
    with patch("context.httpx.get", return_value=_orders_response(200, body)):
        result = context.order_status("pay-1")
    assert result["paid"] is False
    assert result["status"] == "PENDING"


def test_order_status_reports_not_paid_for_a_refunded_payment():
    # PaymentStatus.REFUNDED is terminal but must never read as paid (see
    # GetVoiceOrderStatusUseCase's javadoc) — this only exercises that the client passes the
    # backend's own paid=false through unchanged, it doesn't special-case the status string.
    body = {"paymentId": "pay-1", "status": "REFUNDED", "paid": False}
    with patch("context.httpx.get", return_value=_orders_response(200, body)):
        result = context.order_status("pay-1")
    assert result["paid"] is False


def test_order_status_failure_is_treated_as_not_paid():
    # a poll that errors must never read as paid
    with patch("context.httpx.get", side_effect=httpx.ConnectError("boom")):
        result = context.order_status("pay-1")
    assert result["paid"] is False
    assert result["status"] == "UNKNOWN"


def test_order_status_non_2xx_is_treated_as_not_paid():
    with patch("context.httpx.get", return_value=_orders_response(500)):
        result = context.order_status("pay-1")
    assert result["paid"] is False
    assert result["status"] == "UNKNOWN"


def test_order_status_never_raises_even_on_a_totally_unexpected_failure():
    with patch("context.httpx.get", side_effect=RuntimeError("unexpected")):
        result = context.order_status("pay-1")  # must not raise
    assert result == {"paymentId": "pay-1", "status": "UNKNOWN", "paid": False}


def test_a_409_is_reported_as_already_in_flight_not_as_a_plain_refusal():
    # A 409 means an attempt is running right now and will send its own payment link. It must be
    # distinguishable from an ordinary 4xx: the caller may offer to retry a refusal, and retrying a
    # 409 mints a fresh clientOrderId, which is how one order becomes two payment links.
    sleeps = []
    with patch("context.httpx.post", return_value=_checkout_response(409)) as post:
        with pytest.raises(context.OrderAlreadyInFlight):
            context.place_order(
                conversation_id="conv-1",
                lines=[{"sellableId": "sellable-1", "quantity": 1}],
                fulfilment={"mode": "PICKUP", "address": None},
                client_order_id="order-1",
                sleep_fn=sleeps.append,
            )
    # never retried: the reservation the backend already holds is what closes the order
    assert post.call_count == 1
    assert sleeps == []


def test_already_in_flight_is_not_an_unknown_outcome():
    # Both forbid a retry, but for different reasons, and the agent says different things.
    with patch("context.httpx.post", return_value=_checkout_response(409)):
        with pytest.raises(context.BackendError) as raised:
            context.place_order(
                conversation_id="conv-1",
                lines=[{"sellableId": "sellable-1", "quantity": 1}],
                fulfilment={"mode": "PICKUP", "address": None},
                client_order_id="order-1",
                sleep_fn=lambda _: None,
            )
    assert isinstance(raised.value, context.OrderAlreadyInFlight)
    assert not isinstance(raised.value, context.BackendOutcomeUnknown)


# --- GPT-Live split (spec 2026-09-14) -------------------------------------------------------------


def test_fetch_session_parses_the_gpt_live_instruction_split():
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "full prompt",
        "greetingInstruction": "greet",
        "voiceInstructions": "voice prompt",
        "backendInstructions": "backend prompt",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
    }
    response = httpx.Response(status_code=200, request=request, json=body)
    with patch("context.httpx.get", return_value=response):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.voice_instructions == "voice prompt"
    assert session.backend_instructions == "backend prompt"


def test_fetch_session_defaults_the_split_to_blank_on_an_older_backend():
    # A backend deployed before the split still serves the realtime engine; the live engine
    # refuses a blank voice prompt itself (agent.py), so /session must not fail here.
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "full prompt",
        "greetingInstruction": "greet",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
    }
    response = httpx.Response(status_code=200, request=request, json=body)
    with patch("context.httpx.get", return_value=response):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.voice_instructions == ""
    assert session.backend_instructions == ""


# --- whose OpenAI key the call runs on (spec ai-provider-keys) ----------------------------------


def _session_response(**extra) -> httpx.Response:
    request = httpx.Request("GET", "http://example.invalid/api/internal/voice/session")
    body = {
        "botId": "bot-1",
        "conversationId": "conv-1",
        "instructions": "full prompt",
        "greetingInstruction": "greet",
        "language": "es",
        "onVacation": False,
        "transferAvailable": True,
        **extra,
    }
    return httpx.Response(status_code=200, request=request, json=body)


def test_fetch_session_parses_the_key_and_who_pays_for_the_call():
    with patch("context.httpx.get",
               return_value=_session_response(openaiApiKey="sk-owner-123", paidBy="OWNER")):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.openai_api_key == "sk-owner-123"
    assert session.paid_by == "OWNER"


def test_fetch_session_defaults_to_no_key_and_the_platform_on_an_older_backend():
    # An older backend sends neither field: the agent keeps its environment key, and the call is
    # recorded as platform-paid, which is what it is.
    with patch("context.httpx.get", return_value=_session_response()):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.openai_api_key is None
    assert session.paid_by == "PLATFORM"


def test_a_blank_key_from_the_backend_means_no_key():
    with patch("context.httpx.get", return_value=_session_response(openaiApiKey="", paidBy=None)):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert session.openai_api_key is None
    assert session.paid_by == "PLATFORM"


def test_the_session_never_prints_its_key():
    # A traceback or a log line that formats the session must not leak the owner's key.
    with patch("context.httpx.get",
               return_value=_session_response(openaiApiKey="sk-owner-123", paidBy="OWNER")):
        session = context.fetch_session(called="34600000091", caller="34600000092")
    assert "sk-owner-123" not in repr(session)
    assert "sk-owner-123" not in str(session)


def test_record_call_sends_who_paid_for_the_call():
    with patch("context.httpx.post", return_value=_response(201)) as post:
        context.record_call(**_record_call_kwargs(), paid_by="OWNER")
    assert post.call_args.kwargs["json"]["paidBy"] == "OWNER"


def test_record_call_sends_no_payer_when_the_call_never_got_a_session():
    with patch("context.httpx.post", return_value=_response(201)) as post:
        context.record_call(**_record_call_kwargs())
    assert post.call_args.kwargs["json"]["paidBy"] is None
