"""Production LiveKit voice agent for ExpressAi.

Replaces the throwaway spike at ``spikes/voice-phase0/agent.py``. The agent holds no
business logic of its own: the bot's personality, menu, hours, vacation notice, transfer
window and the AI-disclosure preamble all come from ``GET /api/internal/voice/session``
(see ``context.py``). The one exception is ``FALLBACK_LINE`` below, spoken only when the
backend cannot be reached at all — a caller must never be left in silence.

Engine: ``VOICE_ENGINE=live`` (default, GPT-Live, spec 2026-09-14), ``realtime`` (the rollback),
or ``elevenlabs`` (the realtime model answering in text, spoken by an ElevenLabs voice: native
Spain voices that OpenAI's voices cannot imitate). See ``_build_session``.

Run:  .venv/bin/python agent.py dev
"""

from __future__ import annotations

import asyncio
import logging
import os
import uuid
from asyncio import to_thread
from datetime import datetime, timezone
from typing import Literal, Optional

from dotenv import load_dotenv
from livekit import agents, api, rtc
from livekit.agents import NOT_GIVEN, Agent, AgentSession, RunContext, function_tool, tts
from livekit.plugins import elevenlabs, openai
from livekit.plugins.openai.realtime import GPTLiveModel
from openai.types.realtime.realtime_audio_input_turn_detection import (
    SemanticVad,
    ServerVad,
)

try:  # LiveKit Cloud enhanced noise cancellation. Optional so the agent still runs without it.
    from livekit.plugins import noise_cancellation
except ImportError:  # pragma: no cover - exercised by the import-guard test
    noise_cancellation = None
from pydantic import BaseModel, Field, create_model

import context

load_dotenv()
logging.basicConfig(level=logging.INFO)
log = logging.getLogger("voice-agent")

# The ONLY hardcoded customer-facing line in this file. Spoken when /session cannot be
# reached (backend down, network partition, misconfiguration) — a dead connection is worse
# than a short, honest apology. Everything else the caller hears is assembled by the
# backend from bots.personality.
FALLBACK_LINE = (
    "Lo siento, ahora mismo no puedo consultar la informacion del negocio. "
    "Escribenos por WhatsApp y te responderemos en cuanto podamos. Gracias por llamar."
)

REALTIME_VOICE = os.environ.get("VOICE_REALTIME_VOICE", "marin")

# Pinned rather than left to the plugin's default: a plugin upgrade silently changing which
# realtime snapshot answers a customer's phone is not a change we want to discover in production.
REALTIME_MODEL = os.environ.get("VOICE_REALTIME_MODEL", "gpt-realtime")

# Which OpenAI engine answers the call (spec 2026-09-14). "realtime" is the classic Realtime API
# path this file was built on; "live" is full-duplex GPT-Live, which owns turn-taking itself and
# delegates every tool call to a backend Responses model. "live" is the default since it has been
# the production engine since 2026-09-14: a secret set dropped by `update-secrets --overwrite` must
# not silently put callers back on realtime. Rollback is VOICE_ENGINE=realtime.
VOICE_ENGINE = os.environ.get("VOICE_ENGINE", "live")  # "live" | "realtime"
LIVE_MODEL = os.environ.get("VOICE_LIVE_MODEL", "gpt-live-1")
LIVE_BACKEND_MODEL = os.environ.get("VOICE_LIVE_BACKEND_MODEL", "gpt-5.6-luna")
LIVE_BACKEND_REASONING = os.environ.get("VOICE_LIVE_BACKEND_REASONING", "low")
# GPT-Live cannot speak a script verbatim and may decline a generate_reply, so the fallback line
# goes through session.say(), which needs a TTS attached (livekit-agents 1.8 GPT-Live docs).
# The voice is NOT the realtime one: "marin" is a Realtime/GPT-Live voice and is not in the TTS
# plugin's voice list, and openai.TTS only validates the voice at first synthesis — inside the
# never-silence fallback, which is the worst place to find out.
TTS_MODEL = os.environ.get("VOICE_TTS_MODEL", "gpt-4o-mini-tts")
TTS_VOICE = os.environ.get("VOICE_TTS_VOICE", "coral")

# VOICE_ENGINE=elevenlabs: the realtime model (REALTIME_MODEL) still hears the caller, takes the
# turns and calls the tools, but replies in text, and ElevenLabs speaks it with a voice chosen from
# its library. OpenAI's voices are the same few voices in every language and drift to a Latin
# American accent whatever the prompt asks; an ElevenLabs voice is a native speaker. The key is
# the plugin's own ELEVEN_API_KEY. Flash is ElevenLabs' low-latency model: on a phone line the
# pause before each reply matters more than the last bit of studio quality. No language is pinned,
# so a caller who switches to English or Portuguese is still read in that language.
ELEVENLABS_VOICE_ID = os.environ.get("VOICE_ELEVENLABS_VOICE_ID", "").strip()
ELEVENLABS_MODEL = os.environ.get("VOICE_ELEVENLABS_MODEL", "eleven_flash_v2_5")

# Turn-detection tuning. The stock settings assume a headset in a quiet room; this answers a
# phone, where a passing car or a kitchen behind the caller reads as speech and cuts the agent
# off mid-sentence — reported by a real caller. A higher threshold takes more energy to count as
# speech; a longer silence window stops a breath between words ending the turn.
VAD_MODE = os.environ.get("VOICE_VAD_MODE", "semantic")  # "semantic" | "server"
VAD_THRESHOLD = float(os.environ.get("VOICE_VAD_THRESHOLD", "0.7"))
VAD_SILENCE_MS = int(os.environ.get("VOICE_VAD_SILENCE_MS", "700"))
VAD_PREFIX_MS = int(os.environ.get("VOICE_VAD_PREFIX_MS", "300"))

# OpenAI-side input denoising, independent of LiveKit's. "near_field" suits a phone held to the
# ear; "far_field" suits a speakerphone or a distant mic.
INPUT_NOISE_REDUCTION = os.environ.get("VOICE_INPUT_NOISE_REDUCTION", "near_field")

# Interruption handling. Reported from a live call: saying a single word during the greeting made
# the agent restart the greeting from the beginning instead of carrying on. Two causes — a stray
# word counted as a full interruption, and the resulting regeneration re-ran the greeting
# instruction from the top. So: require sustained, multi-word speech before yielding, and when an
# interruption turns out to be false, resume the paused audio instead of generating again.
MIN_INTERRUPTION_SECONDS = float(os.environ.get("VOICE_MIN_INTERRUPTION_SECONDS", "0.6"))
MIN_INTERRUPTION_WORDS = int(os.environ.get("VOICE_MIN_INTERRUPTION_WORDS", "2"))
FALSE_INTERRUPTION_TIMEOUT = float(os.environ.get("VOICE_FALSE_INTERRUPTION_TIMEOUT", "2.0"))

# How long the agent stays on the line polling for payment after a successful checkout, and how
# often it checks. 120s / 3s = 40 polls — generous enough for a customer to open WhatsApp and pay,
# bounded so a customer who wanders off doesn't hold the call (and the SIP leg) open forever.
PAYMENT_WAIT_SECONDS = 120
POLL_INTERVAL_SECONDS = 3

# What the model is asked to say once the backend reports the order paid. A tool RESULT told it
# not to confirm payment on its own; this is the one signal that lifts that rule.
PAYMENT_RECEIVED_INSTRUCTION = (
    "El pago del pedido acaba de llegar. Diselo al cliente en una frase y confirma que el "
    "pedido queda registrado."
)

# end_call (2026-09-14): the agent never hung up on its own before — the SIP leg stayed open
# until the caller dropped it, which GPT-Live bills per second. The tool must not cut the goodbye
# off, so the hang-up waits until the agent has been idle (not thinking, not speaking) for
# HANGUP_IDLE_SECONDS, and happens anyway after HANGUP_MAX_SECONDS so a model that never says
# goodbye cannot hold the line open.
# The deterministic floor under end_call. That tool only ever fires if the voice model chooses to
# delegate, and under GPT-Live that is its choice alone: of three traced calls on 2026-09-16 it
# delegated on one. A caller who says goodbye and gets no hang-up keeps the SIP leg (and the
# per-minute GPT-Live billing) open until they drop it themselves. 45 s of COMPLETE mutual silence
# is not a pause in a phone conversation, it is a call that has ended.
IDLE_HANGUP_SECONDS = float(os.environ.get("VOICE_IDLE_HANGUP_SECONDS", "45"))
IDLE_POLL_SECONDS = 0.5

HANGUP_IDLE_SECONDS = float(os.environ.get("VOICE_HANGUP_IDLE_SECONDS", "1.5"))
HANGUP_MAX_SECONDS = float(os.environ.get("VOICE_HANGUP_MAX_SECONDS", "10"))
HANGUP_POLL_SECONDS = 0.25

# Upper bound on waiting for the fallback line to play out. FALLBACK_LINE is ~10s of speech;
# a realtime handle whose model never produces audio would otherwise hold the SIP leg open
# forever — exactly the silent open line the fallback exists to prevent.
FALLBACK_SPEECH_TIMEOUT_SECONDS = float(os.environ.get("VOICE_FALLBACK_SPEECH_TIMEOUT_SECONDS", "20"))

# Attribute names the LiveKit SIP bridge is documented to set on the SIP participant.
# UNVERIFIED against a live call as of writing this file (see docs/self-hosting/voice.md)
# — _extract_numbers logs the full attribute dict on
# every call specifically so a real call can confirm or correct this list.
CALLER_ATTR_CANDIDATES = ("sip.phoneNumber", "sip.callerNumber", "sip.from")
CALLED_ATTR_CANDIDATES = ("sip.trunkPhoneNumber", "sip.calledNumber", "sip.to", "sip.trunkNumber")
CALL_ID_ATTR_CANDIDATES = ("sip.callID", "sip.callId", "sip.call_id")


def _digits_only(value: str | None) -> str:
    """Strips everything but digits — the backend rejects a leading '+' (and anything else
    that isn't a bare E.164 digit string) on both `called` and `caller`."""
    return "".join(ch for ch in (value or "") if ch.isdigit())


def _first_present(attributes: dict[str, str], candidates: tuple[str, ...]) -> str:
    for key in candidates:
        value = attributes.get(key)
        if value:
            return value
    return ""


async def _wait_for_sip_participant(ctx: agents.JobContext) -> rtc.RemoteParticipant:
    participant = await ctx.wait_for_participant(kind=rtc.ParticipantKind.PARTICIPANT_KIND_SIP)
    # Logged on every call, not just "the first run": this is the only ground truth for which
    # attribute keys the SIP bridge actually sets, and it costs nothing to keep confirming it.
    log.info(
        "sip participant joined identity=%s attributes=%s",
        participant.identity,
        dict(participant.attributes),
    )
    return participant


def _extract_call_identifiers(participant: rtc.RemoteParticipant) -> tuple[str, str, str]:
    attrs = dict(participant.attributes)
    caller = _digits_only(_first_present(attrs, CALLER_ATTR_CANDIDATES))
    called = _digits_only(_first_present(attrs, CALLED_ATTR_CANDIDATES))
    external_call_id = _first_present(attrs, CALL_ID_ATTR_CANDIDATES)
    if not caller or not called:
        log.warning(
            "could not resolve caller/called from SIP attributes (caller=%r called=%r); "
            "full attributes=%s",
            caller,
            called,
            attrs,
        )
    return caller, called, external_call_id


async def _hangup(ctx: agents.JobContext, participant: rtc.RemoteParticipant) -> None:
    """Ends the SIP leg. Leaving the agent's room without doing this can strand the caller on
    an open, silent line instead of an actual hangup.

    A no-op once the caller has already left: ``end_call``'s delayed hang-up often lands after
    the caller dropped the line themselves, and removing a gone identity is not an error worth a
    traceback on every such call."""
    remote = getattr(ctx.room, "remote_participants", None)
    if isinstance(remote, dict) and participant.identity not in remote:
        log.info("hangup: SIP participant %s already left", participant.identity)
        return
    try:
        await ctx.api.room.remove_participant(
            api.RoomParticipantIdentity(room=ctx.room.name, identity=participant.identity)
        )
    except Exception:
        log.exception("failed to remove SIP participant %s after hangup", participant.identity)


def _turn_detection():
    """Semantic turn detection asks the model whether the caller actually finished a thought,
    instead of trusting raw audio energy — markedly better on a noisy line, which is why it is
    the default here. Server VAD stays available because it is cheaper and more predictable."""
    if VAD_MODE == "server":
        return ServerVad(
            type="server_vad",
            threshold=VAD_THRESHOLD,
            prefix_padding_ms=VAD_PREFIX_MS,
            silence_duration_ms=VAD_SILENCE_MS,
        )
    return SemanticVad(type="semantic_vad")


def _is_live() -> bool:
    return VOICE_ENGINE == "live"


def _uses_elevenlabs() -> bool:
    """ElevenLabs speaks only when it is asked for AND can work. A missing voice id would make the
    plugin read Spanish in its English default voice, and a missing key fails at the first word —
    the greeting — so either one puts the call on the plain realtime voice instead, with a WARN.
    A caller must never be left in silence because a secret was not set."""
    if VOICE_ENGINE != "elevenlabs":
        return False
    missing = [
        name
        for name, value in (
            ("VOICE_ELEVENLABS_VOICE_ID", ELEVENLABS_VOICE_ID),
            ("ELEVEN_API_KEY", os.environ.get("ELEVEN_API_KEY", "").strip()),
        )
        if not value
    ]
    if missing:
        log.warning(
            "VOICE_ENGINE=elevenlabs but %s not set: using the realtime voice", ", ".join(missing)
        )
        return False
    return True


def _build_session(backend_instructions: str = "") -> AgentSession:
    """One place where the model is configured, so both session sites — the real call and the
    fallback-line session — behave identically.

    The models are pinned rather than left to the plugin default: a plugin upgrade silently
    changing which snapshot answers a customer's phone is not something to discover in
    production.

    ``backend_instructions`` is what the GPT-Live backend Responses model reads (the ids, the
    tool rules — see the backend's ``BuildVoiceSessionContextService``); the realtime engine
    ignores it, and the fallback session passes none.

    Every OpenAI model of the call runs on the instance's own ``OPENAI_API_KEY``, which the plugins
    read from the environment; no key travels in ``/session``."""
    if _is_live():
        session = _build_live_session(backend_instructions)
    elif _uses_elevenlabs():
        session = _build_realtime_session(text_tts=_build_elevenlabs_tts())
    else:
        session = _build_realtime_session()
    session.on("function_tools_executed", _log_tools_executed)
    return session


# --- call tracing (2026-09-15) ----------------------------------------------------------------
# The first live end_call test left NO log line between the greeting and the caller's own
# hang-up. The framework logs tool execution only at DEBUG and the GPT-Live plugin logs
# delegations only under LK_OPENAI_DEBUG, so a call where the backend ignored a tool looked
# exactly like one where the voice model never delegated. These two hooks are the evidence:
# names, ids and outcomes only — never a transcript or audio.


def _log_tools_executed(event) -> None:
    """One INFO line per batch of executed tools, on both engines."""
    names = ", ".join(call.name for call in event.function_calls)
    log.info("tools executed: %s", names)


def _trace_live_server_event(event) -> None:
    """The GPT-Live delegation lifecycle, from the raw server-event stream: a delegation being
    created, the backend's responses, each tool it called, and errors. Tolerates any shape —
    a tracer must never be what takes a call down."""
    try:
        etype = event.get("type", "") if isinstance(event, dict) else ""
        if etype == "session.started":
            # One line per call, and the only one that is NOT about delegation: it is what makes
            # the absence of the others evidence. A silent trace used to mean either "the model
            # delegated nothing" or "the tracer never attached", and the two are the opposite
            # diagnosis (2026-09-16).
            session = event.get("session") or {}
            log.info("gpt-live: session %s started", session.get("id") or "?")
        elif etype == "session.delegation.created":
            d = event.get("delegation") or {}
            log.info(
                "gpt-live: delegation %s created (target=%s)",
                d.get("id") or "?",
                d.get("target") or "?",
            )
        elif etype == "response.event":
            d_id = event.get("delegation_id") or "?"
            inner = event.get("event") or {}
            itype = inner.get("type", "")
            if itype == "response.output_item.done":
                item = inner.get("item") or {}
                if item.get("type") == "function_call":
                    log.info(
                        "gpt-live: delegation %s backend called %s", d_id, item.get("name") or "?"
                    )
            elif itype in ("response.created", "response.completed"):
                log.info("gpt-live: delegation %s %s", d_id, itype)
            elif itype in ("response.failed", "response.incomplete"):
                log.warning("gpt-live: delegation %s %s", d_id, itype)
        elif etype == "error":
            err = event.get("error") or {}
            log.warning(
                "gpt-live: error %s/%s: %s",
                err.get("type") or "?",
                err.get("code") or "?",
                err.get("message") or "",
            )
    except Exception:  # pragma: no cover - defensive, see docstring
        log.exception("gpt-live: tracer failed on event")


class _TracedGPTLiveModel(GPTLiveModel):
    """``GPTLiveModel`` whose every session reports its delegation lifecycle through
    ``_trace_live_server_event``. ``session()`` is the one place the plugin creates a
    ``GPTLiveSession``, so this is the one hook needed."""

    def session(self):
        live_session = super().session()
        live_session.on("openai_server_event_received", _trace_live_server_event)
        return live_session


def _build_live_session(backend_instructions: str) -> AgentSession:
    """GPT-Live owns turn detection and barge-in itself (the LiveKit adapter's interrupt() and
    truncate() are no-ops), so none of the VAD / noise-reduction / interruption tuning in
    ``_build_realtime_session`` applies here. LiveKit's own BVCTelephony cancellation still runs
    on the room input (``_room_input_options``)."""
    responses: dict = {
        "model": LIVE_BACKEND_MODEL,
        "reasoning": {"effort": LIVE_BACKEND_REASONING},
    }
    if backend_instructions:
        responses["instructions"] = backend_instructions
    return AgentSession(
        llm=_TracedGPTLiveModel(
            model=LIVE_MODEL,
            voice=REALTIME_VOICE,
            delegation="responses",
            responses_options=responses,
        ),
        tts=_build_tts(),
    )


def _build_tts():
    return openai.TTS(model=TTS_MODEL, voice=TTS_VOICE)


def _build_elevenlabs_tts():
    """The ElevenLabs voice, backed by the OpenAI TTS. ElevenLabs refuses every word once the
    account's monthly characters are used, and an outage does the same; without a second voice
    the caller would hear the model think in silence. The adapter moves to the OpenAI voice for
    the rest of the call (one retry first, so a blip does not change voices)."""
    return tts.FallbackAdapter(
        [elevenlabs.TTS(voice_id=ELEVENLABS_VOICE_ID, model=ELEVENLABS_MODEL), _build_tts()],
        max_retry_per_tts=1,
    )


def _build_fallback_session() -> AgentSession:
    """The session that speaks ``FALLBACK_LINE``.

    Realtime: the same session as a real call, so the two sites behave identically. Live: TTS
    only — a full-duplex model would be listening (and free to talk over the apology) and a
    GPT-Live connection would be opened and paid for just to say one line; ``say()`` needs
    nothing but the TTS."""
    if _is_live():
        return AgentSession(tts=_build_tts())
    if _uses_elevenlabs():
        # Same voice as the call, and no realtime connection opened just to read one line.
        return AgentSession(tts=_build_elevenlabs_tts())
    return _build_realtime_session()


def _build_realtime_session(text_tts=None) -> AgentSession:
    """The realtime engine. With ``text_tts`` (VOICE_ENGINE=elevenlabs) the model replies in text
    and that TTS speaks it; without, the model speaks in its own voice."""
    return AgentSession(
        llm=openai.realtime.RealtimeModel(
            model=REALTIME_MODEL,
            voice=REALTIME_VOICE,
            modalities=["text"] if text_tts is not None else NOT_GIVEN,
            turn_detection=_turn_detection(),
            input_audio_noise_reduction=INPUT_NOISE_REDUCTION,
        ),
        tts=text_tts,
        turn_handling=agents.TurnHandlingOptions(
            interruption=agents.InterruptionOptions(
                # A caller who genuinely starts talking must still be able to cut in — this
                # raises the bar for what counts as talking, rather than disabling interruptions.
                min_duration=MIN_INTERRUPTION_SECONDS,
                min_words=MIN_INTERRUPTION_WORDS,
                # When the "interruption" produced no real speech, resume the paused audio.
                # Without this the agent starts its line again from the top, which on the
                # greeting is unmistakable — and is what a caller actually reported.
                resume_false_interruption=True,
                false_interruption_timeout=FALSE_INTERRUPTION_TIMEOUT,
            ),
        ),
    )


def _room_input_options() -> agents.RoomInputOptions:
    """Enhanced noise cancellation when the plugin is available.

    BVCTelephony is the telephony-tuned variant: narrowband, single speaker, noisy background —
    exactly a customer calling from a street or a kitchen. Degrades to plain audio rather than
    failing to answer when the plugin is absent."""
    if noise_cancellation is None:
        return agents.RoomInputOptions()
    return agents.RoomInputOptions(noise_cancellation=noise_cancellation.BVCTelephony())


def _verbatim_instruction(line: str) -> str:
    """The instruction that makes the realtime model *be* a TTS for one line."""
    return (
        "Di exactamente esta frase, palabra por palabra, sin anadir, quitar ni cambiar nada, "
        f'y no digas nada mas ni antes ni despues: "{line}"'
    )


def _speak_line(session: AgentSession, line: str):
    """One honest line, whichever engine is on the call.

    With a TTS attached (the live session, ``_build_live_session``) ``say()`` is the documented
    path and speaks the text verbatim by construction — GPT-Live itself cannot be made to read a
    script word for word. Without one (the realtime session) ``say()`` raises
    ``RuntimeError: trying to generate speech from text without a TTS model …`` (livekit-agents
    1.6–1.8, ``AgentActivity.say``) — the 2026-09-05 silent hang-up — so the line rides a
    ``generate_reply`` that tells the model to be a TTS for one sentence."""
    if getattr(session, "tts", None) is not None:
        return session.say(line)
    return session.generate_reply(instructions=_verbatim_instruction(line))


async def _say_and_hangup(
    ctx: agents.JobContext,
    participant: rtc.RemoteParticipant,
    line: str,
) -> None:
    """Never leave a caller in silence: speak one honest line, then end the call.

    The line goes through ``_speak_line``: ``say()`` when the session carries a TTS (live
    engine), otherwise the same ``generate_reply`` that produces the greeting — NOT a bare
    ``session.say()``. A realtime-only session's model does not declare ``supports_say``, so with
    no TTS attached ``say()`` raises ``RuntimeError: trying to generate speech from text without
    a TTS model …`` (livekit-agents 1.6–1.8, ``AgentActivity.say``). That is what a production
    call hit on 2026-09-05: the apology was never spoken and the caller got a silent hang-up.

    Awaiting a ``SpeechHandle`` never raises (SDK contract), so a failed generation is read off
    ``handle.exception()`` afterwards; the wait is bounded; and the hang-up runs no matter what
    fails above it — including ``aclose()`` — because the one non-negotiable is that the SIP leg
    is dropped."""
    session = _build_fallback_session()
    try:
        await session.start(
            room=ctx.room,
            agent=Agent(instructions=_verbatim_instruction(line)),
            room_input_options=_room_input_options(),
        )
        handle = _speak_line(session, line)
        await asyncio.wait_for(handle.wait_for_playout(), timeout=FALLBACK_SPEECH_TIMEOUT_SECONDS)
        error = handle.exception() if handle.done() else None
        if error is not None:
            log.error("fallback line generation failed: %r", error)
    except Exception:
        log.exception("failed to speak the fallback line")
    finally:
        try:
            await session.aclose()
        except Exception:
            log.exception("failed to close the fallback session")
        await _hangup(ctx, participant)


def _transcript_from(session: AgentSession) -> str:
    lines: list[str] = []
    for message in session.history.messages():
        text = message.text_content
        if not text:
            continue
        speaker = "cliente" if message.role == "user" else "agente"
        lines.append(f"{speaker}: {text}")
    return "\n".join(lines)


def _build_handoff_tool(conversation_id: str):
    """Builds the ``request_human_handoff`` tool bound to one call's conversation."""

    @function_tool
    async def request_human_handoff(run_ctx: RunContext, reason: str) -> str:
        """Escalate this call to a human colleague when the caller needs something you
        cannot resolve yourself — a complaint, a request you don't have information for,
        or an explicit request to speak to a person. Call this once, then tell the caller
        a person will follow up on WhatsApp; do not promise a callback.

        Args:
            reason: A short, concrete summary of what the caller needs, for the owner to
                read later.
        """
        try:
            await to_thread(context.request_handoff, conversation_id=conversation_id, reason=reason)
        except Exception:
            log.exception("POST /handoff failed for conversation=%s", conversation_id)
            return "No se pudo avisar a una persona ahora mismo."
        return "Aviso enviado. Una persona seguira la conversacion por WhatsApp."

    return request_human_handoff


def _build_reminder_tool(conversation_id: str):
    """Builds the ``schedule_reminder`` tool bound to one call's conversation — the voice
    counterpart of the chat ``set_oneshot_reminder`` tool, and the fix for the gap a real
    production call exposed: the agent promised this on the phone with no capability behind it.

    The 30-day cap and future-only rule are enforced by the backend (see
    ``context.schedule_reminder``); this tool's description only tells the model about them in
    words, so it can self-check and phrase things honestly before ever calling the tool — it does
    not re-implement either rule."""

    @function_tool
    async def schedule_reminder(
        run_ctx: RunContext,
        fire_at_iso: str,
        instruction: str,
        menu_dish: Optional[str] = None,
    ) -> str:
        """Schedule a ONE-TIME reminder for the caller — "avisame cuando abrais", "recuerdame el
        jueves a las 10", "avisame el 1 de septiembre". This is a real, backend-scheduled
        reminder, not a promise you make on your own: only call this tool once you can state a
        concrete date back to the caller.

        Before calling this tool:
        - Resolve any relative phrase ("cuando abrais", "el jueves que viene", "manana") into a
          concrete local date and time, using the current date already given to you in your
          instructions. Never guess a year or a weekday — compute it from that date.
        - If the caller ties the reminder to a menu dish instead of a specific date ("el dia que
          hagais feijoada"), pass menu_dish with the exact dish name from the menu, and put your
          best-guess time (the date can be approximate) in fire_at_iso — the backend looks up the
          real date from the weekly menu.
        - State the resolved date back to the caller in your own words and get an explicit
          confirmation before calling this tool.
        - Reminders can be scheduled at most 30 days ahead. If the caller asks for something
          further out, say so naturally and do NOT call this tool.

        Args:
            fire_at_iso: The local datetime the reminder should fire, ISO 8601
                (YYYY-MM-DDTHH:MM), resolved against the current date in your instructions.
            instruction: A short description, in your own words, of what to remind the caller
                about.
            menu_dish: The exact weekly-menu dish name, only when the caller tied the reminder to
                a dish rather than a specific date. Omit (None) otherwise.
        """
        try:
            result = await to_thread(
                context.schedule_reminder,
                conversation_id=conversation_id,
                fire_at_iso=fire_at_iso,
                instruction=instruction,
                menu_dish=menu_dish,
            )
        except Exception:
            log.exception("POST /reminders failed for conversation=%s", conversation_id)
            return (
                "No se pudo programar el recordatorio ahora mismo. Comprueba que la fecha sea "
                "futura y como mucho dentro de 30 dias, y prueba de nuevo."
            )
        return (
            f"Recordatorio programado para el {result['date']} a las {result['time']}. "
            "Confirmaselo al cliente repitiendo la fecha y la hora."
        )

    return schedule_reminder


class OrderItem(BaseModel):
    """One line of the order, exactly as confirmed with the caller in the read-back.

    This is the unconstrained base. The tool the model actually sees is built from
    :func:`_order_item_model`, which narrows ``sellable_id`` to the ids in *this call's* catalog —
    an open string invites a hallucinated or mis-transcribed id that only fails at the backend."""

    sellable_id: str = Field(
        ..., description="The catalog sellableId for this item — never a name transcribed from "
        "speech; use the id the session's catalog gave this item."
    )
    quantity: int = Field(..., ge=1, description="How many of this item the caller wants.")


def _catalog_ids(catalog: list[dict]) -> list[str]:
    """The sellable ids offered on this call, in catalog order, de-duplicated and blank-free."""
    ids: list[str] = []
    for item in catalog or []:
        sellable_id = item.get("sellableId")
        if sellable_id and sellable_id not in ids:
            ids.append(str(sellable_id))
    return ids


def _order_item_model(ids: list[str]) -> type[BaseModel]:
    """An ``OrderItem`` whose ``sellable_id`` is an enum of exactly ``ids``.

    Mirrors what the chat channel has always done for the same tool (``AnthropicAiGateway`` pins
    ``create_order_checkout``'s ``sellable_id`` to an enum of the bot's real sellable ids). Built
    per call rather than once at import: the catalog is per bot, and per moment — stock, vacation
    and Stripe readiness all change it."""
    return create_model(
        "OrderItem",
        __base__=OrderItem,
        sellable_id=(
            Literal[tuple(ids)],  # type: ignore[valid-type]
            Field(..., description="The catalog id of this item, exactly as the instructions "
                  "listed it. Never a name you transcribed from speech."),
        ),
    )


async def _poll_for_payment(payment_id: str, *, sleep_fn=asyncio.sleep) -> bool:
    """Stays on the line after a successful checkout, polling ``GET /orders/{paymentId}`` every
    ``POLL_INTERVAL_SECONDS`` up to ``PAYMENT_WAIT_SECONDS``. Returns ``True`` only once the
    backend reports ``paid`` — ``context.order_status`` already collapses a transport failure or
    an unexpected response into "not paid" (F: every ambiguous state resolves to not paid, not
    confirmed), so this loop adds no optimism of its own on top of it. Returns ``False`` once the
    bound is reached without ever claiming payment: a customer who hangs up or wanders off must
    not hold the call (and the SIP leg) open forever."""
    elapsed = 0
    while elapsed < PAYMENT_WAIT_SECONDS:
        await sleep_fn(POLL_INTERVAL_SECONDS)
        elapsed += POLL_INTERVAL_SECONDS
        status = await to_thread(context.order_status, payment_id)
        if status.get("paid"):
            return True
    return False


# Background work spawned by tools (the payment announcer, the end_call hang-up). Held here so
# the tasks are not garbage-collected mid-flight and so the call's shutdown can cancel whatever
# is still polling.
_background_tasks: set[asyncio.Task] = set()


def _track_background(task: asyncio.Task) -> None:
    _background_tasks.add(task)
    task.add_done_callback(_background_tasks.discard)


def _cancel_background_tasks() -> None:
    for task in list(_background_tasks):
        task.cancel()


async def _announce_payment(session, payment_id: str, *, poll=None) -> bool:
    """Waits for the payment off the tool's critical path and, once the backend says ``paid``,
    asks the model to tell the caller. Silent on timeout: the tool result already told the model
    the link stays valid, and there is nothing new to say. Under GPT-Live this matters doubly —
    the voice model keeps talking while a tool runs, so a tool that blocks for 120 s leaves it
    narrating an outcome it does not know."""
    paid = await (poll or _poll_for_payment)(payment_id)
    if paid:
        try:
            session.generate_reply(instructions=PAYMENT_RECEIVED_INSTRUCTION)
        except RuntimeError as exc:
            # The common path: the caller hung up after "the link is on your WhatsApp" and paid
            # from the phone. RoomIO closed the session when they left; the job (and its
            # shutdown cancel) only ends when the room does. Nothing to say to nobody.
            log.info("payment %s landed after the call ended; not announced (%s)", payment_id, exc)
    return paid


def _busy_agent_states() -> tuple[str, ...]:
    """Which ``agent_state`` values hold the line open before a hang-up — see
    ``_hangup_after_goodbye``: "thinking" means a reply is coming on realtime, and nothing on
    GPT-Live."""
    return ("speaking",) if _is_live() else ("thinking", "speaking")


async def _hangup_after_goodbye(
    session,
    hangup,
    *,
    speech_handle=None,
    on_abort=None,
    idle_seconds: float | None = None,
    max_seconds: float | None = None,
    poll_seconds: float | None = None,
) -> bool:
    """Drops the SIP leg once the agent has finished talking and the caller is quiet.

    Realtime: ``end_call``'s result is what makes the model say goodbye, so at the moment the
    tool returns the farewell has not been spoken yet — the session sits at "thinking" from the
    tool call until the tool-reply's playout ends, and "thinking" is busy.

    GPT-Live (traced call 2026-09-16 10:46Z): the voice model says goodbye BEFORE it delegates
    — the delegation policy asks for exactly that — and says nothing after the tool result. The
    framework still parks ``agent_state`` at "thinking" once a tool has run and only a following
    reply flips it back, so on this engine "thinking" would hold the line until ``max_seconds``
    (it did: "line never went idle within 10s"). Under live only "speaking" — audio actually
    playing — counts as the agent being busy; a follow-up the voice model does choose to say
    arrives as a burst and shows up as "speaking" again.

    On both engines the caller speaking holds the line, and the ``max_seconds`` cap is the
    guarantee: the line closes even if nothing ever goes idle.

    A caller who cuts the goodbye off ("espera, una cosa mas") is not done: when the speech the
    tool belongs to is marked interrupted, the hang-up is abandoned, ``on_abort`` re-arms the
    tool, and the model may call it again after its next goodbye. Returns whether it hung up."""
    idle_seconds = HANGUP_IDLE_SECONDS if idle_seconds is None else idle_seconds
    max_seconds = HANGUP_MAX_SECONDS if max_seconds is None else max_seconds
    poll_seconds = HANGUP_POLL_SECONDS if poll_seconds is None else poll_seconds
    loop = asyncio.get_running_loop()
    deadline = loop.time() + max_seconds
    idle_since: float | None = None
    while loop.time() < deadline:
        if speech_handle is not None and getattr(speech_handle, "interrupted", False):
            log.info("end_call: the caller interrupted the goodbye; keeping the line open")
            if on_abort is not None:
                on_abort()
            return False
        agent_state = getattr(session, "agent_state", "listening")
        user_state = getattr(session, "user_state", "listening")
        busy = agent_state in _busy_agent_states() or user_state == "speaking"
        if busy:
            idle_since = None
        else:
            now = loop.time()
            idle_since = now if idle_since is None else idle_since
            if now - idle_since >= idle_seconds:
                break
        await asyncio.sleep(poll_seconds)
    else:
        log.warning(
            "end_call: line never went idle within %.0fs; hanging up anyway (agent_state=%s "
            "user_state=%s)",
            max_seconds,
            getattr(session, "agent_state", "?"),
            getattr(session, "user_state", "?"),
        )
    await hangup()
    return True


def _work_in_flight() -> bool:
    """Whether a tool has left work running that the caller is waiting on.

    ``place_order`` returns as soon as the payment link is sent and leaves an announcer polling
    for up to ``PAYMENT_WAIT_SECONDS``; through all of it the caller is reading WhatsApp, saying
    nothing, and under GPT-Live the session is not "busy". Dropping the line there would hang up
    on a customer mid-checkout, so any live announcer holds it open."""
    return any(
        not task.done() and task.get_name().startswith("announce-payment")
        for task in _background_tasks
    )


async def _hangup_when_idle(
    session,
    hangup,
    *,
    stop=None,
    idle_seconds: float | None = None,
    poll_seconds: float | None = None,
) -> bool:
    """Ends the call once nobody has spoken for ``idle_seconds``, whatever the model does.

    Armed for the whole call, not by a tool: ``end_call`` depends on the voice model delegating,
    and it cannot be made to. This is what guarantees the leg closes — the same busy test as
    ``_hangup_after_goodbye`` (so "thinking" holds the line only where a reply is still coming),
    plus ``_work_in_flight`` so a pending payment is never cut off. ``stop`` is how the line's
    own hang-up stands it down — once ``end_call`` (or the fallback) has closed the leg there is
    nothing left to watch. Returns whether it hung up; the call's shutdown cancels it through
    ``_cancel_background_tasks``."""
    idle_seconds = IDLE_HANGUP_SECONDS if idle_seconds is None else idle_seconds
    poll_seconds = IDLE_POLL_SECONDS if poll_seconds is None else poll_seconds
    loop = asyncio.get_running_loop()
    idle_since: float | None = None
    while True:
        if stop is not None and stop():
            return False
        busy = (
            getattr(session, "agent_state", "listening") in _busy_agent_states()
            or getattr(session, "user_state", "listening") == "speaking"
            or _work_in_flight()
        )
        if busy:
            idle_since = None
        else:
            now = loop.time()
            idle_since = now if idle_since is None else idle_since
            if now - idle_since >= idle_seconds:
                break
        await asyncio.sleep(poll_seconds)
    log.info("idle watchdog: no one spoke for %.0fs; ending the call", idle_seconds)
    await hangup()
    return True


def _build_end_call_tool(hangup):
    """Builds the ``end_call`` tool bound to one call's SIP hang-up (``hangup`` is an async
    callable, ``_hangup(ctx, participant)`` on a real call). Idempotent while a hang-up is
    pending: a second call reports that the line is already closing rather than racing a second
    hang-up; an abandoned hang-up (interrupted goodbye) re-arms the tool."""
    closing = False

    def reopen() -> None:
        nonlocal closing
        closing = False

    @function_tool
    async def end_call(run_ctx: RunContext, reason: str) -> str:
        """End the call. Use this ONLY when the conversation is finished: the caller said
        goodbye, or their request is fully handled and there is nothing left to ask or confirm.
        Never while an order, a reminder or a handoff is still being settled, and never without
        saying goodbye. If it is not clear the caller is done, ask whether they need anything
        else instead. The line closes by itself a moment after you finish speaking.

        Args:
            reason: A few words on why the call is ending, for the owner's record.
        """
        nonlocal closing
        if closing:
            return "La llamada ya se esta cerrando. No hace falta hacer nada mas."
        closing = True
        log.info("end_call requested: %s", reason)
        _track_background(asyncio.create_task(
            _hangup_after_goodbye(
                run_ctx.session,
                hangup,
                speech_handle=getattr(run_ctx, "speech_handle", None),
                on_abort=reopen,
            ),
            name="hangup-after-goodbye",
        ))
        return (
            "Despidete del cliente en una frase corta. La llamada se cerrara sola en cuanto "
            "termines de hablar; no digas nada mas despues de la despedida."
        )

    return end_call


def _build_order_tool(session_ctx):
    """Builds the ``place_order`` tool bound to one call's conversation.

    F1 (post-review fix): the idempotency key is generated **inside** ``place_order``, fresh on
    every invocation — not once here at tool-build time. One call can legitimately place more than
    one order (the caller pays, then adds something before hanging up); binding a single
    ``clientOrderId`` for the whole tool's lifetime made a second, entirely different order collide
    with the first one's key. ``context.place_order``'s backend then correctly treats the second
    POST as a replay of the first and hands back the *first* order's ``paymentId``/totals — which
    the agent would poll and confirm as paid, a false payment confirmation for an item that was
    never charged. Scoping the key to one function invocation (one order attempt) instead of one
    call fixes that, while still satisfying the idempotency contract: any retry that happens
    *within* that same invocation reuses the one key generated at its top, exactly as
    ``context.place_order``'s docstring requires — it's just that "one order attempt" is now
    correctly one invocation, not one phone call.

    C1 (final review): ``sellable_id`` is narrowed to the ids in this call's catalog. Previously it
    was an open string describing a catalog the model had never been shown, so it could not produce
    a valid id at all. The backend now renders the catalog into the instructions; this is the other
    half — the same pairing the chat channel has always had.

    The payment wait runs in ``_announce_payment`` off the tool's critical path (spec 2026-09-14):
    the tool returns as soon as the link is sent, and the announcer asks the model to confirm the
    order the moment the backend reports it paid."""
    conversation_id = session_ctx.conversation_id
    order_item = _order_item_model(_catalog_ids(session_ctx.catalog))

    async def place_order(
        run_ctx,
        items,
        fulfilment_mode,
        address,
        note,
    ) -> str:
        """Take and close this call's order — finish it with the caller end to end whenever you
        can. Escalating to a person (``request_human_handoff``) is the emergency exit, not the
        default: use it only for the two situations below that you must never decide on your own.
        Everything else — explaining the menu, applying the cutoff, choosing delivery or pickup,
        assembling the order, taking the payment — is yours to complete on this call.

        Before you call this tool you must, in this order: read the whole order back aloud (every
        item, its quantity, the total, delivery or pickup, the address if it's a delivery, and
        which service day it is for), say explicitly if the order falls after the cutoff and is
        therefore for the next service day, and get an explicit yes from the caller. Only call
        this tool once you have that confirmation.

        Always escalate instead of calling this tool:
        - The caller asks about an allergen or an ingredient. Never guess or invent an answer
          about what is or isn't in a dish — hand off.
        - The caller wants to change or cancel an existing order, or asks for a refund. No
          voice-safe way to do that exists — hand off.

        Try to resolve it yourself first, and escalate only if the caller refuses both
        alternatives:
        - The delivery address is outside the known delivery area: offer the pickup point
          instead, and if the caller accepts, place the order as a pickup.
        - The caller wants to pay by any method other than the link: explain that payment is by
          link, sent in advance, and offer to send it now. Escalate only if they still refuse.

        Once this returns, the payment link is already in the caller's WhatsApp — never read out
        a URL, there isn't one to read. Do not claim the payment has arrived: you will be told
        separately the moment it does.

        Args:
            items: Every line of the order the caller confirmed, one entry per distinct item.
            fulfilment_mode: "DELIVERY" or "PICKUP", exactly as agreed in the read-back.
            address: The delivery address, required when fulfilment_mode is "DELIVERY"; omit
                (None) for pickup.
            note: Anything else the caller explicitly asked to attach to the order; omit (None)
                if nothing was said.
        """
        # Generated fresh for this invocation (F1) — one order attempt, one key. Any retry of the
        # checkout call within this same invocation must reuse this exact value; a later, separate
        # invocation (a second order placed later in the same call) gets its own.
        client_order_id = str(uuid.uuid4())
        lines = [{"sellableId": item.sellable_id, "quantity": item.quantity} for item in items]
        fulfilment = {"mode": fulfilment_mode, "address": address}
        try:
            # context.place_order retries internally, under this one client_order_id — so by the
            # time an exception reaches here, retrying is no longer the answer.
            order = await to_thread(
                context.place_order,
                conversation_id=conversation_id,
                lines=lines,
                fulfilment=fulfilment,
                note=note,
                client_order_id=client_order_id,
            )
        except context.BackendOutcomeUnknown:
            # We never got an answer. The order may well exist and the link may already have been
            # sent. "Try again" here is how one order becomes two charges, and this system has no
            # refund capability — so the honest line is "I can't confirm it", and a person picks
            # it up. Never "no salio".
            log.exception("POST /checkout outcome unknown for conversation=%s", conversation_id)
            await _escalate(conversation_id, "Pedido por voz sin confirmar: el sistema no pudo "
                            "confirmar si el pedido y el enlace de pago se crearon.")
            return (
                "No se ha podido confirmar el pedido. NO digas que ha fallado y NO lo vuelvas a "
                "registrar: puede que ya se haya creado. Di al cliente que lo estamos "
                "comprobando y que una persona le escribira por WhatsApp enseguida."
            )
        except context.OrderAlreadyInFlight:
            # A 409: the backend already holds a reservation for this order and is finishing it.
            # The generic branch below would invite a retry, and every retry mints a fresh
            # client_order_id — so the ledger could not match it and the caller would end up with
            # two payment links for one order. Waiting is the fix; racing it is the bug.
            log.warning("POST /checkout already in flight for conversation=%s", conversation_id)
            await _escalate(conversation_id, "Pedido por voz en curso: ya habia un intento en "
                            "marcha, conviene comprobar que el enlace de pago llego una sola vez.")
            return (
                "El pedido ya se esta registrando. NO lo vuelvas a registrar. Di al cliente que "
                "el enlace de pago le llega por WhatsApp en un momento y que si no le llega, una "
                "persona le escribira."
            )
        except Exception:
            log.exception("POST /checkout failed for conversation=%s", conversation_id)
            return "No se ha podido registrar el pedido ahora mismo. Puedes intentarlo de nuevo."

        total = order["totalMinor"] / 100
        # currency is null whenever the backend's payment-item snapshot came back empty. Calling
        # .upper() on it raised an AttributeError *after* the checkout had already succeeded —
        # which the model saw as a failure, i.e. the duplicate-order shape again.
        currency = (order.get("currency") or "").upper()
        amount = f"{total:.2f} {currency}".strip()

        if not order.get("sentToWhatsapp"):
            # The backend could not deliver the link. Saying "ya esta en tu WhatsApp" here is a
            # plain untruth, and the old code then waited 120 seconds for a payment that could
            # never arrive. The Payment row exists, so nothing is lost — a person finishes it.
            log.warning(
                "voice order %s was not delivered to WhatsApp (conversation=%s)",
                order["paymentId"], conversation_id,
            )
            await _escalate(conversation_id, "Pedido por voz registrado pero el enlace de pago no "
                            "se pudo enviar al WhatsApp del cliente.")
            return (
                f"Pedido registrado por {amount}, pero el enlace de pago NO ha llegado al "
                "WhatsApp del cliente. No digas que ya lo tiene. Dile que ha habido un problema "
                "al enviarlo y que una persona se lo hara llegar por WhatsApp enseguida."
            )

        _track_background(asyncio.create_task(
            _announce_payment(run_ctx.session, order["paymentId"]),
            name=f"announce-payment-{order['paymentId']}",
        ))
        return (
            f"Pedido registrado: {order['itemCount']} articulos, {amount}. El enlace de pago ya "
            "esta en el WhatsApp del cliente. NO confirmes el pago todavia: se te avisara en "
            "cuanto llegue. Si el cliente pregunta, di que el enlace sigue valido y que puede "
            "pagar cuando quiera. NO vuelvas a registrar el pedido: ya existe."
        )

    # Annotations are attached after the fact because ``items``' type is built per call (the
    # catalog enum above) and so cannot be written as a source annotation — this module uses
    # ``from __future__ import annotations``, which would leave a string that LiveKit's
    # ``get_type_hints`` could not resolve. Both ``__annotations__`` (Python <= 3.13, which
    # ``functools.update_wrapper`` copies) and ``__annotate__`` (3.14+, which it copies instead)
    # are set so the resolved types survive ``function_tool``'s wrapper on either runtime.
    resolved_annotations = {
        "run_ctx": RunContext,
        "items": list[order_item],
        "fulfilment_mode": Literal["DELIVERY", "PICKUP"],
        "address": Optional[str],
        "note": Optional[str],
        "return": str,
    }
    place_order.__annotations__ = resolved_annotations
    place_order.__annotate__ = lambda _format: dict(resolved_annotations)
    return function_tool(place_order)


async def _escalate(conversation_id: str, reason: str) -> None:
    """Best-effort handoff for the two states where the agent must not claim success: the link
    could not be delivered, and the checkout's outcome is unknown. Failing to escalate must not
    also fail the call — the caller is still on the line."""
    try:
        await to_thread(context.request_handoff, conversation_id=conversation_id, reason=reason)
    except Exception:
        log.exception("escalation after a voice order failed for conversation=%s", conversation_id)


def _build_tools(session_ctx, hangup=None) -> list:
    """Tools offered to the model for this call.

    ``end_call`` is offered whenever the entrypoint hands over a ``hangup`` (always, on a real
    call); tool-building tests without a call context get no such tool.

    ``request_human_handoff`` is offered **unconditionally** — deliberately ignoring
    ``session_ctx.transfer_available``. The brief originally withheld this tool whenever a PSTN
    transfer was available, reserving that case for a transfer this task does not implement — but
    that inverted the intended behaviour: an out-of-hours caller could reach a human (handoff)
    while an in-hours caller could not (transfer not built yet, and handoff withheld). Ruled a
    defect in the plan, not the code (coordinator, Task 5 fix round, F2). Until PSTN transfer
    ships, handoff is the only escalation path there is, so every caller gets it regardless of
    ``transfer_available``. See ``test_agent.py`` for the test asserting this holds in both
    states.

    ``place_order`` is offered only when ``session_ctx.catalog`` is non-empty — a bot with no
    products, on vacation, or with no Stripe connection (all of which Task 2 empties the catalog
    for) cannot be sold from, so the tool must not even be on the table.

    ``schedule_reminder`` is offered only when ``session_ctx.reminders_enabled`` is true — mirrors
    ``bot.dailyReminderEnabled()``. Deliberately NOT withheld on vacation the way ``place_order``
    is: "tell me when you reopen" is exactly the reminder a closed business still needs to take.
    """
    tools = [_build_handoff_tool(session_ctx.conversation_id)]
    if session_ctx.catalog:
        tools.append(_build_order_tool(session_ctx))
    if session_ctx.reminders_enabled:
        tools.append(_build_reminder_tool(session_ctx.conversation_id))
    if hangup is not None:
        tools.append(_build_end_call_tool(hangup))
    return tools


async def entrypoint(ctx: agents.JobContext) -> None:
    await ctx.connect()
    started_at = datetime.now(timezone.utc)
    log.info("voice engine=%s model=%s", VOICE_ENGINE, LIVE_MODEL if _is_live() else REALTIME_MODEL)
    if VOICE_ENGINE == "elevenlabs":
        log.info("elevenlabs voice=%s model=%s", ELEVENLABS_VOICE_ID or "-", ELEVENLABS_MODEL)

    # F1: mutable, closed-over state the shutdown callback reads at call time — populated as the
    # call progresses, read whenever the job actually ends. This is what lets the callback post a
    # record even when something fails *before* a conversationId was ever resolved: the callback
    # is registered below, before anything that can fail, rather than after a successful
    # /session call the way the first version of this file did (which meant a /session failure —
    # bot not found, capability missing, bad input, a transient error, all cases where the
    # backend itself is reachable — produced no call record at all: exactly the "customer called,
    # something broke, nobody knows" scenario this write-back exists to prevent).
    call_state: dict = {
        "failed": False,
        "record_posted": False,
        "external_call_id": ctx.job.id,  # placeholder; replaced once the SIP call id is known
        "called": None,
        "caller": None,
        "conversation_id": None,
        "session": None,
    }

    async def _post_call_record(_reason: str = "") -> None:
        # Whatever a tool left polling (the payment announcer, the end_call hang-up) has no
        # session to speak through once the call ends — and the room is already gone, so a
        # cancelled hang-up has nothing left to drop.
        _cancel_background_tasks()
        if call_state["record_posted"]:
            return
        call_state["record_posted"] = True
        ended_at = datetime.now(timezone.utc)
        duration_seconds = max(0, int((ended_at - started_at).total_seconds()))
        session = call_state["session"]
        transcript = _transcript_from(session) if session is not None else ""
        if call_state["failed"]:
            outcome = "FAILED"
        elif transcript:
            outcome = "COMPLETED"
        else:
            outcome = "NO_ANSWER"

        conversation_id = call_state["conversation_id"]
        called = call_state["called"]
        caller = call_state["caller"]
        if not conversation_id and not (called and caller):
            # Never resolved enough to know who called at all (SIP attributes didn't yield a
            # caller/called pair) — there is nothing to attach a record to, the same residual gap
            # as an unresolvable bot number. Logged, not silently lost.
            log.error(
                "cannot post call record: no conversationId and no called/caller resolved "
                "(external_call_id=%s)",
                call_state["external_call_id"],
            )
            return

        # record_call requires EXACTLY ONE of conversation_id or (called, caller) — once
        # /session succeeds, call_state holds BOTH (conversation_id from the response, and
        # called/caller from the SIP attributes captured earlier). Prefer the resolved
        # conversation_id and drop the numbers, rather than sending both and tripping the
        # backend's ambiguity check on every ordinary, successful call.
        if conversation_id:
            called, caller = None, None

        try:
            await to_thread(
                context.record_call,
                external_call_id=call_state["external_call_id"],
                direction="INBOUND",
                outcome=outcome,
                started_at=started_at,
                ended_at=ended_at,
                duration_seconds=duration_seconds,
                transcript=transcript,
                summary=None,
                conversation_id=conversation_id,
                called=called,
                caller=caller,
            )
        except Exception:
            log.exception(
                "POST /calls failed for external_call_id=%s (conversation=%s called=%s caller=%s)",
                call_state["external_call_id"], conversation_id, called, caller,
            )

    ctx.add_shutdown_callback(_post_call_record)

    sip_participant = await _wait_for_sip_participant(ctx)
    caller, called, external_call_id = _extract_call_identifiers(sip_participant)
    call_state["caller"] = caller or None
    call_state["called"] = called or None
    if external_call_id:
        call_state["external_call_id"] = external_call_id

    if not caller or not called:
        call_state["failed"] = True
        await _say_and_hangup(ctx, sip_participant, FALLBACK_LINE)
        return

    try:
        session_ctx = await to_thread(context.fetch_session, called=called, caller=caller)
    except Exception:
        log.exception("GET /session failed for called=%s caller=%s", called, caller)
        # caller/called are already in call_state, so the shutdown callback above still posts a
        # FAILED record via the (called, caller) resolution path — this is the case F1 exists
        # for.
        call_state["failed"] = True
        await _say_and_hangup(ctx, sip_participant, FALLBACK_LINE)
        return

    call_state["conversation_id"] = session_ctx.conversation_id

    if _is_live() and not session_ctx.voice_instructions:
        # A backend from before the GPT-Live split (spec 2026-09-14) sends no voice prompt. The
        # realtime engine never needed one; a voice model with no persona must not answer.
        call_state["failed"] = True
        log.error(
            "live engine refused: /session returned no voiceInstructions for conversation=%s",
            session_ctx.conversation_id,
        )
        await _say_and_hangup(ctx, sip_participant, FALLBACK_LINE)
        return

    session = _build_session(backend_instructions=session_ctx.backend_instructions)
    call_state["session"] = session
    agent_instructions = (
        session_ctx.voice_instructions if _is_live() else session_ctx.instructions
    )

    # Set by whichever path closes the leg, so the idle watchdog stands down instead of firing
    # again behind a hang-up that already happened.
    closing = {"done": False}

    async def hangup() -> None:
        await _hangup(ctx, sip_participant)
        closing["done"] = True

    tools = _build_tools(session_ctx, hangup=hangup)
    _track_background(asyncio.create_task(
        _hangup_when_idle(session, hangup, stop=lambda: closing["done"]), name="idle-hangup",
    ))

    try:
        await session.start(
            room=ctx.room,
            agent=Agent(instructions=agent_instructions, tools=tools),
            room_input_options=_room_input_options(),
        )
        greeting = session.generate_reply(instructions=session_ctx.greeting_instruction)
        await greeting
        declined = greeting.exception() if greeting.done() else None
        if declined is not None:
            # GPT-Live may not start speaking when asked (the adapter fails the handle after
            # 10 s). The caller is on a live line the model answers when they speak, so this is
            # worth a log line, not the fallback-and-hangup path.
            log.warning("greeting declined by the model: %r", declined)
    except Exception:
        # F2: a realtime-model failure here (OpenAI 429/5xx, routine) used to be logged and
        # nothing else — the caller was left on a live, silent line, because nothing closed the
        # real-time session or hung up the SIP leg. Route it through the same say-one-honest-line-
        # and-hang-up path the /session failure above already uses. session.aclose() is safe even
        # when session.start() itself is what raised (AgentSession._aclose_impl no-ops if the
        # session never started), so it's unconditional here rather than guarded on which call
        # failed.
        call_state["failed"] = True
        log.exception("voice session failed for conversation=%s", session_ctx.conversation_id)
        await session.aclose()
        await _say_and_hangup(ctx, sip_participant, FALLBACK_LINE)
        closing["done"] = True


if __name__ == "__main__":
    agents.cli.run_app(agents.WorkerOptions(entrypoint_fnc=entrypoint))
