"""Thin HTTP client for the ExpressAi backend's internal voice endpoints.

The agent holds no business logic of its own — every word it may say (menu, prices,
opening hours, vacation notice, the AI-disclosure preamble) comes from
``GET /api/internal/voice/session``. This module is deliberately dumb: one function per
backend call, each raising :class:`BackendError` on any non-2xx response or network
failure. Callers (``agent.py``) decide what to do about a failure — usually "say one
honest line and hang up", never "guess the content".

Every request carries the ``X-ExpressAi-Internal-Token`` header the backend's
``InternalApiAuthenticationFilter`` requires for the whole ``/api/internal/**`` surface.

The functions here are synchronous (blocking) HTTP calls — the same shape the task brief
sketches (``fetch_session(...)`` used with no ``await``). ``agent.py`` runs them off the
asyncio event loop via ``asyncio.to_thread`` so a slow backend never stalls the room's
audio/event loop.
"""

from __future__ import annotations

import logging
import os
import time
from dataclasses import dataclass, field
from datetime import datetime, timezone

import httpx

log = logging.getLogger("voice-agent.context")

INTERNAL_TOKEN_HEADER = "X-ExpressAi-Internal-Token"

_DEFAULT_TIMEOUT_SECONDS = 10.0

# /checkout is the one call that does real work on the far side before it answers: it mints a
# Stripe Checkout Session (one synchronous Stripe API call) AND sends the payment link through the
# WABA gateway, whose own client timeout is 15s. 10s therefore expired *routinely* on a request
# that had already succeeded — and a timeout that lands after the money side is done is precisely
# the duplicate-checkout shape this channel cannot recover from, since it has no refund capability.
# Set above the server's realistic worst case (Stripe + a WABA send that times out at 15s + slack).
_CHECKOUT_TIMEOUT_SECONDS = 45.0

# Retries happen INSIDE one place_order call, under the caller's single clientOrderId — that is
# what makes them safe: the backend dedupes on the key before Stripe is touched, so a retry of a
# request that actually succeeded replays the first result instead of minting a second checkout.
# (The agent generating a *fresh* key per attempt is the bug this exists to prevent.)
_CHECKOUT_MAX_ATTEMPTS = 3
_CHECKOUT_BACKOFF_SECONDS = (1.0, 2.0)  # sleep before attempt 2 and attempt 3

# F3: POST /calls is idempotent on externalCallId by design — a retry of the same call is a
# no-op on the backend, never a duplicate row or a duplicate customer-visible bubble (see
# RecordVoiceCallService.requireSameConversation). That is exactly what makes it safe to retry
# blindly here rather than accept a single network blip permanently losing the record. Bounded
# and short: this runs from the job's shutdown callback, where the process is already tearing
# down and has no business hanging around for a slow backend.
_RECORD_CALL_MAX_ATTEMPTS = 3
_RECORD_CALL_BACKOFF_SECONDS = (0.5, 1.5)  # sleep before attempt 2 and attempt 3


class BackendError(RuntimeError):
    """Raised whenever the ExpressAi backend rejects or cannot be reached for a voice-agent
    request. Deliberately a single exception type: the caller's fallback behaviour ("say one
    line and hang up", "log and swallow the write-back failure") does not depend on which of
    the many ways an HTTP call can fail actually happened."""


class BackendOutcomeUnknown(BackendError):
    """Raised by :func:`place_order` when every attempt ended without an answer — a timeout, a
    dropped connection, a 5xx — so we genuinely do not know whether the order went through.

    Deliberately NOT the same as a plain :class:`BackendError`. A refusal ("checkout refused",
    "bot is on vacation", a validation error) is a fact: nothing happened, and the agent may say
    so and offer to try again. A timeout is not: the server may well have minted a real Stripe
    checkout and sent a real payment link before the connection gave up. Telling the caller "no
    salió, ¿lo intentamos otra vez?" in that state is how one order becomes two charges on a
    system with no refund capability. Callers must treat this as "cannot confirm", never as
    "failed"."""


class OrderAlreadyInFlight(BackendError):
    """Raised by :func:`place_order` on a 409 — the backend is already placing an order under a
    reservation that has not completed yet.

    Split out of the plain-4xx path because the two demand opposite reactions. An ordinary 4xx
    means nothing was minted and the agent may offer to try again. A 409 means the opposite: an
    attempt is *in progress* right now, and it will finish and send its own payment link. Re-placing
    under a fresh ``clientOrderId`` — which every new invocation mints — is precisely how the caller
    ends up holding two links for one order, on a system with no refund capability. The reservation
    the backend already holds is what closes the order; the agent's job is to wait, not to race it."""


@dataclass(frozen=True)
class VoiceSession:
    """Mirrors ``InternalVoiceController.VoiceSessionResponse`` field-for-field.
    ``voice_instructions`` / ``backend_instructions`` are the GPT-Live split of ``instructions``
    (see agent.py's engine switch).

    ``catalog`` is the list of sellables the agent may offer and order by id (each a dict with
    ``sellableId``, ``name``, ``priceMinor``, ``currency`` and ``stock`` — ``stock`` is ``None``
    when untracked/unlimited, never treated as zero). It is empty whenever the bot cannot be sold
    from right now — on vacation, no products, or no Stripe connection (see Task 2) — and
    ``agent.py`` offers the ordering tool only when it is non-empty.

    ``reminders_enabled`` mirrors ``bot.dailyReminderEnabled()`` on the backend — unlike
    ``catalog``, it is NOT withheld on vacation: "tell me when you reopen" is exactly the reminder
    a closed business still needs to take. ``agent.py`` offers the reminder tool only when this is
    true, the same gating shape it already applies to ``catalog``."""

    bot_id: str
    conversation_id: str
    instructions: str
    greeting_instruction: str
    language: str
    on_vacation: bool
    transfer_available: bool
    reminders_enabled: bool
    catalog: list[dict]
    # GPT-Live split (spec 2026-09-14). Blank on a backend deployed before the split; the
    # realtime engine never reads them and the live engine refuses to answer on a blank voice
    # prompt (agent.py), so they default rather than fail /session.
    voice_instructions: str = ""
    backend_instructions: str = ""
    # Whose OpenAI key the call runs on (spec ai-provider-keys): ``openai_api_key`` is the key to
    # build every OpenAI model with — the owner's own when ``paid_by`` is ``OWNER`` — and None on a
    # backend that has none to give (the agent then keeps its environment key). A credential, so
    # ``repr=False``: no log line or traceback that prints the session may carry it.
    openai_api_key: str | None = field(default=None, repr=False)
    paid_by: str = "PLATFORM"


def _backend_url() -> str:
    url = os.environ.get("EXPRESSAI_BACKEND_URL")
    if not url:
        raise BackendError("EXPRESSAI_BACKEND_URL is not set")
    return url.rstrip("/")


def _headers() -> dict[str, str]:
    token = os.environ.get("EXPRESSAI_INTERNAL_TOKEN")
    if not token:
        raise BackendError("EXPRESSAI_INTERNAL_TOKEN is not set")
    return {INTERNAL_TOKEN_HEADER: token}


def _to_iso(value: datetime) -> str:
    """Renders a UTC instant the way Jackson's ``Instant`` deserializer expects
    (``2026-08-06T09:00:00Z``, not the ``+00:00`` offset form ``datetime.isoformat()``
    produces)."""
    if value.tzinfo is None:
        value = value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc).isoformat(timespec="milliseconds").replace(
        "+00:00", "Z"
    )


def fetch_session(*, called: str, caller: str, timeout: float = _DEFAULT_TIMEOUT_SECONDS) -> VoiceSession:
    """``GET /api/internal/voice/session``. Both numbers must already be E.164 digits only
    (no ``+``) — the backend rejects anything else with a 400."""
    url = f"{_backend_url()}/api/internal/voice/session"
    try:
        response = httpx.get(
            url,
            params={"called": called, "caller": caller},
            headers=_headers(),
            timeout=timeout,
        )
        response.raise_for_status()
        body = response.json()
    except httpx.HTTPError as exc:
        raise BackendError(f"GET /session failed: {exc}") from exc

    try:
        return VoiceSession(
            bot_id=body["botId"],
            conversation_id=body["conversationId"],
            instructions=body["instructions"],
            greeting_instruction=body["greetingInstruction"],
            language=body["language"],
            on_vacation=body["onVacation"],
            transfer_available=body["transferAvailable"],
            # .get, not [...]: unlike the other fields, an absent/mismatched catalog or
            # remindersEnabled should withhold that one capability (no selling, no reminders)
            # rather than fail the whole /session call over an unrelated field.
            reminders_enabled=bool(body.get("remindersEnabled", False)),
            catalog=body.get("catalog", []),
            voice_instructions=body.get("voiceInstructions") or "",
            backend_instructions=body.get("backendInstructions") or "",
            openai_api_key=body.get("openaiApiKey") or None,
            paid_by=body.get("paidBy") or "PLATFORM",
        )
    except KeyError as exc:
        raise BackendError(f"GET /session returned an unexpected shape: missing {exc}") from exc


def record_call(
    *,
    external_call_id: str,
    direction: str,
    outcome: str,
    started_at: datetime,
    ended_at: datetime | None,
    duration_seconds: int,
    transcript: str,
    summary: str | None,
    conversation_id: str | None = None,
    called: str | None = None,
    caller: str | None = None,
    paid_by: str | None = None,
    timeout: float = _DEFAULT_TIMEOUT_SECONDS,
    max_attempts: int = _RECORD_CALL_MAX_ATTEMPTS,
    backoff_seconds: tuple[float, ...] = _RECORD_CALL_BACKOFF_SECONDS,
    sleep_fn=time.sleep,
) -> None:
    """``POST /api/internal/voice/calls``. ``external_call_id`` is the idempotency key (the
    LiveKit SIP call id, e.g. ``SCL_...``) — a retry carrying the same id and the same
    conversation is a successful no-op on the backend side; a retry carrying a *different*
    conversation under a known id is rejected, so callers must send the same identifiers every
    time for a given call.

    Exactly one of ``conversation_id`` or (``called`` and ``caller``) must be given — the second
    shape (F1) is for when the agent's earlier ``/session`` call never resolved a
    ``conversation_id`` at all (backend was up, but that specific lookup failed: bot not found,
    capability missing, bad input, a transient error). Without it, that call would leave no trace
    anywhere — exactly the scenario this write-back exists to prevent. The backend resolves
    (or creates) the conversation server-side the same way ``/session`` does.

    Retries up to ``max_attempts`` times with the given backoff (F3) on network failures and 5xx
    responses — safe by design, since a retry under the same ``external_call_id`` is a no-op, not
    a duplicate. A 4xx is **not** retried: the request itself is malformed or refers to something
    that doesn't exist, and retrying it would just delay the same failure while the process is
    trying to shut down."""
    has_conversation_id = bool(conversation_id)
    has_numbers = bool(called and caller)
    if has_conversation_id == has_numbers:
        raise ValueError("exactly one of conversation_id or (called, caller) is required")

    url = f"{_backend_url()}/api/internal/voice/calls"
    payload = {
        "conversationId": conversation_id,
        "called": called,
        "caller": caller,
        "externalCallId": external_call_id,
        "direction": direction,
        "outcome": outcome,
        "startedAt": _to_iso(started_at),
        "endedAt": _to_iso(ended_at) if ended_at is not None else None,
        "durationSeconds": duration_seconds,
        "transcript": transcript,
        "summary": summary,
        # Whose OpenAI key the call ran on, as /session reported it — so the backend books the
        # call's minutes to the owner or to the platform allowance.
        "paidBy": paid_by,
    }

    last_error: BackendError | None = None
    for attempt in range(max_attempts):
        try:
            response = httpx.post(url, json=payload, headers=_headers(), timeout=timeout)
            response.raise_for_status()
            return
        except httpx.HTTPStatusError as exc:
            if exc.response.status_code < 500:
                # Not retryable: a validation error, an unknown conversation, an
                # externalCallId/conversationId mismatch. More attempts would not change the
                # outcome.
                raise BackendError(f"POST /calls failed: {exc}") from exc
            last_error = BackendError(f"POST /calls failed: {exc}")
        except httpx.HTTPError as exc:
            last_error = BackendError(f"POST /calls failed: {exc}")

        if attempt < max_attempts - 1:
            log.warning(
                "POST /calls attempt %d/%d failed (%s); retrying",
                attempt + 1, max_attempts, last_error,
            )
            sleep_fn(backoff_seconds[min(attempt, len(backoff_seconds) - 1)])

    assert last_error is not None
    raise last_error


def request_handoff(*, conversation_id: str, reason: str, timeout: float = _DEFAULT_TIMEOUT_SECONDS) -> None:
    """``POST /api/internal/voice/handoff``. Pauses the bot on the thread so the owner takes
    over in WhatsApp; ``reason`` must not be blank (the backend rejects it)."""
    url = f"{_backend_url()}/api/internal/voice/handoff"
    payload = {"conversationId": conversation_id, "reason": reason}
    try:
        response = httpx.post(url, json=payload, headers=_headers(), timeout=timeout)
        response.raise_for_status()
    except httpx.HTTPError as exc:
        raise BackendError(f"POST /handoff failed: {exc}") from exc


def schedule_reminder(
    *,
    conversation_id: str,
    fire_at_iso: str,
    instruction: str,
    menu_dish: str | None = None,
    timeout: float = _DEFAULT_TIMEOUT_SECONDS,
) -> dict:
    """``POST /api/internal/voice/reminders``. Schedules a one-time reminder for this
    conversation — the voice counterpart of the ``set_oneshot_reminder`` chat tool, and the fix
    for the gap that prompted this module: the agent used to promise this on a call with no
    backend capability behind it.

    The backend owns every rule (reminders-enabled gate, the bot's timezone, the future-only and
    30-day-cap checks, resolving ``menu_dish`` against the weekly menu) — this function
    contributes none of its own, only the request/response shape. A refusal (past time, too far
    out, reminders disabled) comes back as a non-2xx and is raised as :class:`BackendError`,
    exactly like every other write in this module; there is no separate "soft failure" shape to
    swallow into a fabricated success.

    Returns the spoken-safe confirmation the backend computed: ``{"date": "YYYY-MM-DD", "time":
    "HH:MM"}``, both in the bot's own local timezone — never an internal reminder id, never a URL.
    """
    url = f"{_backend_url()}/api/internal/voice/reminders"
    payload = {
        "conversationId": conversation_id,
        "fireAtIso": fire_at_iso,
        "instruction": instruction,
        "menuDish": menu_dish,
    }
    try:
        response = httpx.post(url, json=payload, headers=_headers(), timeout=timeout)
        response.raise_for_status()
        body = response.json()
    except httpx.HTTPError as exc:
        raise BackendError(f"POST /reminders failed: {exc}") from exc

    try:
        return {"date": body["date"], "time": body["time"]}
    except KeyError as exc:
        raise BackendError(f"POST /reminders returned an unexpected shape: missing {exc}") from exc


def place_order(
    *,
    conversation_id: str,
    lines: list[dict],
    fulfilment: dict,
    client_order_id: str,
    note: str | None = None,
    timeout: float = _CHECKOUT_TIMEOUT_SECONDS,
    max_attempts: int = _CHECKOUT_MAX_ATTEMPTS,
    backoff_seconds: tuple[float, ...] = _CHECKOUT_BACKOFF_SECONDS,
    sleep_fn=time.sleep,
) -> dict:
    """``POST /api/internal/voice/checkout``. Closes the order the agent assembled during the
    call and mints a real Stripe checkout for it, sent to the customer's own WhatsApp thread — the
    response deliberately carries no URL and never will (see ``PlaceVoiceOrderUseCase``'s class
    javadoc): an agent that never receives a link cannot read one aloud, garble a digit of it, or
    invent one.

    ``client_order_id`` is the caller's idempotency key: generate it once per order attempt and
    resend it unchanged on any retry (a network timeout, a reconnect mid-call). The backend dedupes
    on it before Stripe is ever touched, so a retry under the same key is a successful no-op, never
    a second checkout or a second payment link; a retry carrying a different ``conversation_id``
    under a known key is rejected.

    **Retries happen here, inside one call, under the one key the caller passed in** (up to
    ``max_attempts``, on timeouts / transport failures / 5xx). That placement is the whole point:
    the previous shape — return the timeout to the agent and let the model decide to "try again" —
    produced a *fresh* ``clientOrderId`` on the next invocation, so the ledger could not match the
    two and a ``/checkout`` that had actually succeeded became a second Stripe checkout and a
    second payment link. A 4xx is never retried: the request is malformed or refers to something
    that doesn't exist, and retrying only delays the same failure.

    Raises :class:`BackendError` on a definite failure (a 4xx refusal, an unusable body) and
    :class:`BackendOutcomeUnknown` when every attempt timed out or failed in transit — see that
    class for why the caller must not conflate the two. Unlike ``order_status``, neither is
    swallowed into a false "nothing happened"."""
    url = f"{_backend_url()}/api/internal/voice/checkout"
    payload = {
        "conversationId": conversation_id,
        "lines": lines,
        "fulfilment": fulfilment,
        "note": note,
        "clientOrderId": client_order_id,
    }

    body = None
    last_error: BackendOutcomeUnknown | None = None
    for attempt in range(max_attempts):
        try:
            response = httpx.post(url, json=payload, headers=_headers(), timeout=timeout)
            response.raise_for_status()
            body = response.json()
            break
        except httpx.HTTPStatusError as exc:
            if exc.response.status_code == 409:
                # Not "nothing happened" — an attempt is in flight and will send its own link.
                raise OrderAlreadyInFlight(f"POST /checkout is already in flight: {exc}") from exc
            if exc.response.status_code < 500:
                # A definite answer: refused, malformed, unknown conversation. Nothing was minted.
                raise BackendError(f"POST /checkout failed: {exc}") from exc
            last_error = BackendOutcomeUnknown(f"POST /checkout failed: {exc}")
        except httpx.HTTPError as exc:
            # Timeout, connection reset, DNS — we never saw an answer, so we do not know whether
            # the far side minted a checkout. Retrying under the SAME key is how we find out.
            last_error = BackendOutcomeUnknown(f"POST /checkout failed: {exc}")
        except ValueError as exc:
            # 2xx with a body that isn't JSON. Definite, and not retryable.
            raise BackendError(f"POST /checkout returned an unreadable body: {exc}") from exc

        if attempt < max_attempts - 1:
            log.warning(
                "POST /checkout attempt %d/%d failed (%s); retrying under the same clientOrderId",
                attempt + 1, max_attempts, last_error,
            )
            sleep_fn(backoff_seconds[min(attempt, len(backoff_seconds) - 1)])

    if body is None:
        assert last_error is not None
        raise last_error

    try:
        return {
            "paymentId": body["paymentId"],
            "itemCount": body["itemCount"],
            "totalMinor": body["totalMinor"],
            "currency": body["currency"],
            "sentToWhatsapp": body["sentToWhatsapp"],
        }
    except KeyError as exc:
        raise BackendError(f"POST /checkout returned an unexpected shape: missing {exc}") from exc


def order_status(payment_id: str, *, timeout: float = _DEFAULT_TIMEOUT_SECONDS) -> dict:
    """``GET /api/internal/voice/orders/{paymentId}``. Polled by the agent, mid-call, while the
    customer is still on the line waiting to hear whether their payment landed.

    Deliberately the only function in this module that never raises: a transport failure, a
    non-2xx response, or an unexpected body shape here must read as "pending", never crash the
    call and never — the property this whole function exists to guarantee — read as paid. That
    mirrors the backend's own contract (``GetVoiceOrderStatusUseCase``): ``paid`` is ``True`` only
    for a status of ``COMPLETED``; every other state, including a failed poll, is not paid. Callers
    that need to tell "genuinely pending" apart from "we couldn't tell" can check
    ``status == "UNKNOWN"``."""
    url = f"{_backend_url()}/api/internal/voice/orders/{payment_id}"
    try:
        response = httpx.get(url, headers=_headers(), timeout=timeout)
        response.raise_for_status()
        body = response.json()
        return {
            "paymentId": body["paymentId"],
            "status": body["status"],
            "paid": bool(body["paid"]),
        }
    except Exception:
        log.exception("GET /orders/%s failed; treating as not paid", payment_id)
        return {"paymentId": payment_id, "status": "UNKNOWN", "paid": False}
