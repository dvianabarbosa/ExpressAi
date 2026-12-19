"""Unit tests for the pure, load-bearing logic in agent.py: SIP attribute extraction, digit
parsing, and transcript assembly. None of this touches LiveKit, OpenAI, or the network — it is
exactly the kind of parsing that was previously only checked with ad-hoc ``python -c`` snippets
during manual verification (F4: that verification belongs in a committed test, not a throwaway
shell command).

Run:  .venv/bin/pytest test_agent.py -v
"""

import asyncio
import logging
import os
import sys
import time
import uuid
from types import SimpleNamespace
from unittest.mock import AsyncMock

import pytest

from livekit.agents.llm.utils import build_legacy_openai_schema

# agent.py reads these at import time via context._headers()/_backend_url() only when a
# network call is actually attempted — none of the functions under test here do that — but
# agent.py itself has no import-time env requirement. No env setup needed before importing it.
os.environ.setdefault("EXPRESSAI_BACKEND_URL", "http://example.invalid")
os.environ.setdefault("EXPRESSAI_INTERNAL_TOKEN", "test-token")
# The session-building tests construct the real OpenAI plugin models, which refuse to exist
# without a key. Nothing here ever opens a connection, so any non-empty value will do.
os.environ.setdefault("OPENAI_API_KEY", "sk-test-dummy")

import agent  # noqa: E402
import context  # noqa: E402


class FakeParticipant:
    """Stands in for livekit.rtc.RemoteParticipant — the tests only need `.attributes` (a plain
    dict, the same shape LiveKit exposes) and `.identity`."""

    def __init__(self, attributes: dict, identity: str = "sip_abc123") -> None:
        self.attributes = attributes
        self.identity = identity


class FakeMessage:
    """Stands in for livekit.agents.llm.ChatMessage — the tests only need `.role` and
    `.text_content`."""

    def __init__(self, role: str, text_content: str | None) -> None:
        self.role = role
        self.text_content = text_content


class FakeHistory:
    def __init__(self, messages: list) -> None:
        self._messages = messages

    def messages(self) -> list:
        return self._messages


class FakeSession:
    def __init__(self, messages: list) -> None:
        self.history = FakeHistory(messages)


# --- _digits_only -----------------------------------------------------------------------------


def test_digits_only_strips_plus_and_spaces():
    assert agent._digits_only("+34 600 00 00 91") == "34600000091"


def test_digits_only_strips_other_punctuation():
    assert agent._digits_only("+1 (415) 555-0100") == "14155550100"


def test_digits_only_of_none_is_blank():
    assert agent._digits_only(None) == ""


def test_digits_only_of_empty_string_is_blank():
    assert agent._digits_only("") == ""


def test_digits_only_of_already_bare_digits_is_unchanged():
    assert agent._digits_only("34600000091") == "34600000091"


# --- _first_present -----------------------------------------------------------------------------


def test_first_present_returns_the_first_candidate_key_that_has_a_value():
    attrs = {"sip.trunkPhoneNumber": "+34600000091", "sip.to": "+9999999999"}
    assert agent._first_present(attrs, agent.CALLED_ATTR_CANDIDATES) == "+34600000091"


def test_first_present_falls_through_to_a_later_candidate_when_the_first_is_absent():
    attrs = {"sip.to": "+9999999999"}
    assert agent._first_present(attrs, agent.CALLED_ATTR_CANDIDATES) == "+9999999999"


def test_first_present_returns_blank_when_no_candidate_matches():
    assert agent._first_present({}, agent.CALLED_ATTR_CANDIDATES) == ""


def test_first_present_skips_a_present_but_empty_value():
    # An empty string is falsy — the SIP bridge setting an attribute key with no value should be
    # treated the same as the key being absent, not accepted as "resolved".
    attrs = {"sip.phoneNumber": "", "sip.callerNumber": "+34600000092"}
    assert agent._first_present(attrs, agent.CALLER_ATTR_CANDIDATES) == "+34600000092"


# --- _extract_call_identifiers ------------------------------------------------------------------


def test_extract_call_identifiers_resolves_the_brief_documented_attribute_names():
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_xyz",
    })
    caller, called, call_id = agent._extract_call_identifiers(participant)
    assert caller == "34600000092"
    assert called == "34600000091"
    assert call_id == "SCL_xyz"


def test_extract_call_identifiers_falls_back_to_later_candidate_attribute_names():
    participant = FakeParticipant({
        "sip.from": "34600000092",
        "sip.trunkNumber": "34600000091",
        "sip.call_id": "SCL_fallback",
    })
    caller, called, call_id = agent._extract_call_identifiers(participant)
    assert caller == "34600000092"
    assert called == "34600000091"
    assert call_id == "SCL_fallback"


def test_extract_call_identifiers_degrades_to_blank_without_raising_when_attributes_are_missing():
    participant = FakeParticipant({})
    caller, called, call_id = agent._extract_call_identifiers(participant)
    assert caller == ""
    assert called == ""
    assert call_id == ""


def test_extract_call_identifiers_strips_the_leading_plus_the_backend_rejects():
    participant = FakeParticipant({
        "sip.phoneNumber": "+34 600 000 092",
        "sip.trunkPhoneNumber": "+34 600 000 091",
    })
    caller, called, _ = agent._extract_call_identifiers(participant)
    assert "+" not in caller
    assert "+" not in called
    assert caller == "34600000092"
    assert called == "34600000091"


# --- _transcript_from ----------------------------------------------------------------------------


def test_transcript_from_labels_user_and_assistant_turns_in_spanish():
    session = FakeSession([
        FakeMessage("user", "hola"),
        FakeMessage("assistant", "buenos dias"),
    ])
    assert agent._transcript_from(session) == "cliente: hola\nagente: buenos dias"


def test_transcript_from_skips_messages_with_no_text_content():
    # Function-call items and similar non-text turns surface as text_content=None; they must not
    # produce a blank "cliente: " / "agente: " line.
    session = FakeSession([
        FakeMessage("user", "hola"),
        FakeMessage("assistant", None),
        FakeMessage("user", "sigues ahi?"),
    ])
    assert agent._transcript_from(session) == "cliente: hola\ncliente: sigues ahi?"


def test_transcript_from_an_empty_history_is_a_blank_string():
    assert agent._transcript_from(FakeSession([])) == ""


# --- _build_tools (F2: handoff must be offered regardless of transfer_available) ----------------


class FakeSessionContext:
    def __init__(
        self,
        conversation_id: str,
        transfer_available: bool,
        catalog: list | None = None,
        reminders_enabled: bool = False,
    ) -> None:
        self.conversation_id = conversation_id
        self.transfer_available = transfer_available
        self.catalog = catalog if catalog is not None else []
        self.reminders_enabled = reminders_enabled


def test_handoff_tool_is_available_when_transfer_is_available():
    # F2: the plan originally withheld this tool exactly when transfer_available is True,
    # reserving that case for a PSTN transfer that isn't built yet — which left an in-hours
    # caller with no escalation path at all. Ruled a defect in the plan; the tool must be
    # present here too.
    session_ctx = FakeSessionContext("conv-1", transfer_available=True)
    tools = agent._build_tools(session_ctx)
    assert len(tools) == 1
    assert tools[0].id == "request_human_handoff"


def test_handoff_tool_is_available_when_transfer_is_unavailable():
    session_ctx = FakeSessionContext("conv-1", transfer_available=False)
    tools = agent._build_tools(session_ctx)
    assert len(tools) == 1
    assert tools[0].id == "request_human_handoff"


# --- _build_tools: place_order is offered only when the catalog is non-empty --------------------
# A bot with no products — or one on vacation, or with no Stripe connection, all of which Task 2
# empties the catalog for — cannot be sold from, so the tool must not even be on the table.


def test_ordering_tool_is_offered_when_the_catalog_is_non_empty():
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=[
        {"sellableId": "s1", "name": "Feijoada", "priceMinor": 1150, "currency": "eur",
         "stock": None},
    ])
    tools = agent._build_tools(session_ctx)
    assert any(t.id == "place_order" for t in tools)
    assert len(tools) == 2


def test_ordering_tool_is_not_offered_when_the_catalog_is_empty():
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=[])
    tools = agent._build_tools(session_ctx)
    assert not any(t.id == "place_order" for t in tools)
    assert len(tools) == 1


# --- _build_tools: schedule_reminder is offered only when reminders_enabled ----------------------
# Closes the gap a real call exposed: the agent promised a reminder ("I'll remind you when you
# reopen") with no tool behind it. Deliberately NOT gated on catalog/vacation — a closed kitchen is
# exactly the case "remind me when you reopen" needs to work.


def test_reminder_tool_is_offered_when_reminders_are_enabled():
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, reminders_enabled=True)
    tools = agent._build_tools(session_ctx)
    assert any(t.id == "schedule_reminder" for t in tools)
    assert len(tools) == 2


def test_reminder_tool_is_not_offered_when_reminders_are_disabled():
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, reminders_enabled=False)
    tools = agent._build_tools(session_ctx)
    assert not any(t.id == "schedule_reminder" for t in tools)
    assert len(tools) == 1


# --- end_call: the agent hangs up once the caller is done (2026-09-14) ---------------------------


def test_end_call_is_offered_only_when_the_entrypoint_hands_over_a_hangup():
    # Tests that build tools without a call context get no end_call; the entrypoint always
    # passes the real hangup, so on a real call the tool is always there.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False)
    assert not any(t.id == "end_call" for t in agent._build_tools(session_ctx))
    tools = agent._build_tools(session_ctx, hangup=AsyncMock())
    assert any(t.id == "end_call" for t in tools)


def test_end_call_asks_for_a_goodbye_and_hangs_up_once_the_agent_is_idle(monkeypatch):
    FakeAgentSession.reset()
    hangup = AsyncMock()
    tool = agent._build_end_call_tool(hangup)
    monkeypatch.setattr(agent, "HANGUP_IDLE_SECONDS", 0.01)
    monkeypatch.setattr(agent, "HANGUP_POLL_SECONDS", 0.002)

    run_ctx = FakeRunContext()
    run_ctx.session.agent_state = "listening"
    result = asyncio.run(_run_with_background(tool(run_ctx, reason="el cliente se despidio")))

    assert "despidete" in result.lower()
    hangup.assert_awaited_once()


def test_the_hangup_waits_for_the_goodbye_to_finish_playing():
    # The tool result triggers the goodbye; dropping the SIP leg while it plays would cut the
    # agent off mid-sentence, the exact rudeness this feature is meant to remove.
    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "thinking"
        task = asyncio.create_task(agent._hangup_after_goodbye(
            session, hangup, idle_seconds=0.03, max_seconds=2.0, poll_seconds=0.002,
        ))
        await asyncio.sleep(0.02)
        session.agent_state = "speaking"
        await asyncio.sleep(0.05)
        hangup.assert_not_awaited()          # still talking: no hangup
        session.agent_state = "listening"
        await task
        hangup.assert_awaited_once()

    asyncio.run(scenario())


def test_the_hangup_happens_anyway_when_the_agent_never_goes_idle():
    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "speaking"
        await agent._hangup_after_goodbye(
            session, hangup, idle_seconds=0.03, max_seconds=0.05, poll_seconds=0.002,
        )
        hangup.assert_awaited_once()

    asyncio.run(scenario())


def test_under_live_a_tool_result_the_voice_model_never_answers_does_not_hold_the_line(
    monkeypatch, caplog
):
    # Traced live call 2026-09-16 10:46Z: end_call ran, then "line never went idle within 10s".
    # Under GPT-Live the voice model says goodbye BEFORE delegating (the delegation policy asks
    # for exactly that) and says nothing after the tool result, so the framework's post-tool
    # "thinking" state is never flipped back by a reply. "thinking" is not busy on this engine.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "thinking"
        session.user_state = "listening"
        with caplog.at_level("WARNING", logger="voice-agent"):
            hung_up = await agent._hangup_after_goodbye(
                session, hangup, idle_seconds=0.03, max_seconds=2.0, poll_seconds=0.002,
            )
        return hung_up

    loop_start = time.monotonic()
    assert asyncio.run(scenario()) is True
    assert time.monotonic() - loop_start < 1.0          # idle path, not the 2 s cap
    assert not any("never went idle" in r.message for r in caplog.records)


def test_under_live_a_goodbye_still_playing_and_a_talking_caller_still_hold_the_line():
    monkeypatch_engine = agent.VOICE_ENGINE
    agent.VOICE_ENGINE = "live"
    try:
        async def scenario():
            hangup = AsyncMock()
            session = FakeAgentSession()
            session.agent_state = "speaking"
            task = asyncio.create_task(agent._hangup_after_goodbye(
                session, hangup, idle_seconds=0.03, max_seconds=2.0, poll_seconds=0.002,
            ))
            await asyncio.sleep(0.05)
            hangup.assert_not_awaited()                  # goodbye still playing
            session.agent_state = "listening"
            session.user_state = "speaking"
            await asyncio.sleep(0.05)
            hangup.assert_not_awaited()                  # caller talking
            session.user_state = "listening"
            await task
            hangup.assert_awaited_once()

        asyncio.run(scenario())
    finally:
        agent.VOICE_ENGINE = monkeypatch_engine


def test_under_realtime_thinking_still_holds_the_line_until_the_cap(monkeypatch, caplog):
    # On the classic engine the goodbye IS the tool reply, generated after "thinking"; dropping
    # the leg during "thinking" would cut it before it starts. Unchanged behaviour, pinned.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "thinking"
        with caplog.at_level("WARNING", logger="voice-agent"):
            await agent._hangup_after_goodbye(
                session, hangup, idle_seconds=0.03, max_seconds=0.06, poll_seconds=0.002,
            )
        hangup.assert_awaited_once()

    asyncio.run(scenario())
    warning = next(r.message for r in caplog.records if "never went idle" in r.message)
    assert "agent_state=thinking" in warning and "user_state=listening" in warning


def test_a_second_end_call_does_not_schedule_a_second_hangup(monkeypatch):
    FakeAgentSession.reset()
    hangup = AsyncMock()
    tool = agent._build_end_call_tool(hangup)
    monkeypatch.setattr(agent, "HANGUP_IDLE_SECONDS", 0.01)
    monkeypatch.setattr(agent, "HANGUP_POLL_SECONDS", 0.002)
    run_ctx = FakeRunContext()
    run_ctx.session.agent_state = "listening"

    async def scenario():
        first = await tool(run_ctx, reason="adios")
        second = await tool(run_ctx, reason="adios otra vez")
        await asyncio.gather(*agent._background_tasks)
        return first, second

    first, second = asyncio.run(scenario())
    assert "despidete" in first.lower()
    assert "ya se esta cerrando" in second.lower()
    hangup.assert_awaited_once()


def test_the_hangup_is_abandoned_when_the_caller_interrupts_the_goodbye(monkeypatch):
    # "Hasta luego" + end_call, then "espera, una cosa mas": the caller is not done. The
    # hang-up must be dropped and the tool re-armed for the model's next goodbye.
    FakeAgentSession.reset()
    hangup = AsyncMock()
    tool = agent._build_end_call_tool(hangup)
    monkeypatch.setattr(agent, "HANGUP_IDLE_SECONDS", 0.05)
    monkeypatch.setattr(agent, "HANGUP_POLL_SECONDS", 0.002)
    run_ctx = FakeRunContext()

    async def scenario():
        first = await tool(run_ctx, reason="adios")
        await asyncio.sleep(0.01)
        run_ctx.speech_handle.interrupted = True
        await asyncio.gather(*agent._background_tasks)
        hangup.assert_not_awaited()
        # re-armed: the next goodbye schedules a fresh hang-up
        run_ctx.speech_handle.interrupted = False
        again = await tool(run_ctx, reason="adios de verdad")
        await asyncio.gather(*agent._background_tasks)
        return first, again

    first, again = asyncio.run(scenario())
    assert "despidete" in first.lower()
    assert "despidete" in again.lower()
    hangup.assert_awaited_once()


def test_the_caller_speaking_keeps_the_line_open_until_they_stop():
    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.user_state = "speaking"
        task = asyncio.create_task(agent._hangup_after_goodbye(
            session, hangup, idle_seconds=0.03, max_seconds=2.0, poll_seconds=0.002,
        ))
        await asyncio.sleep(0.06)
        hangup.assert_not_awaited()
        session.user_state = "listening"
        assert await task is True
        hangup.assert_awaited_once()

    asyncio.run(scenario())


# --- idle watchdog (2026-09-16) ---------------------------------------------------------------
# end_call only fires if the voice model chooses to delegate, and on GPT-Live that is its choice
# alone: traced calls on 2026-09-16 delegated on one and not on the next two, so a caller who
# says goodbye (or simply stops talking) could leave the SIP leg open, billed by the minute,
# until they hang up themselves. The watchdog is the deterministic floor under that.


def test_the_idle_watchdog_hangs_up_after_mutual_silence(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "listening"
        session.user_state = "listening"
        hung_up = await agent._hangup_when_idle(
            session, hangup, idle_seconds=0.05, poll_seconds=0.002,
        )
        hangup.assert_awaited_once()
        return hung_up

    assert asyncio.run(scenario()) is True


def test_the_idle_watchdog_window_restarts_whenever_either_side_speaks(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "listening"
        session.user_state = "listening"
        task = asyncio.create_task(agent._hangup_when_idle(
            session, hangup, idle_seconds=0.1, poll_seconds=0.002,
        ))
        for state_attr, value in (("user_state", "speaking"), ("agent_state", "speaking")):
            await asyncio.sleep(0.06)
            setattr(session, state_attr, value)      # someone talks: the window restarts
            await asyncio.sleep(0.06)
            hangup.assert_not_awaited()
            setattr(session, state_attr, "listening")
        await task
        hangup.assert_awaited_once()

    asyncio.run(scenario())


def test_the_idle_watchdog_never_cuts_off_a_caller_waiting_to_pay(monkeypatch):
    # place_order returns at once and a background announcer polls for payment for up to two
    # minutes, during which the caller is silent and, under live, agent_state is not "busy".
    # Hanging up on them there would drop a paying customer mid-checkout.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")
    agent._cancel_background_tasks()

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "listening"
        session.user_state = "listening"
        waiting = asyncio.Event()
        announcer = asyncio.create_task(waiting.wait(), name="announce-payment-pay_1")
        agent._track_background(announcer)
        task = asyncio.create_task(agent._hangup_when_idle(
            session, hangup, idle_seconds=0.05, poll_seconds=0.002,
        ))
        await asyncio.sleep(0.15)
        hangup.assert_not_awaited()                  # still waiting on the payment
        waiting.set()
        await announcer
        await task
        hangup.assert_awaited_once()                 # payment settled, then silence

    asyncio.run(scenario())


def test_the_idle_watchdog_stands_down_once_the_line_is_already_closing(monkeypatch):
    # end_call hung up: the watchdog must not fire a second hang-up behind it.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "listening"
        session.user_state = "listening"
        closing = {"done": True}
        hung_up = await agent._hangup_when_idle(
            session, hangup, stop=lambda: closing["done"],
            idle_seconds=0.01, poll_seconds=0.002,
        )
        hangup.assert_not_awaited()
        return hung_up

    assert asyncio.run(scenario()) is False


def test_the_idle_watchdog_treats_thinking_as_busy_on_the_realtime_engine(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")

    async def scenario():
        hangup = AsyncMock()
        session = FakeAgentSession()
        session.agent_state = "thinking"
        session.user_state = "listening"
        task = asyncio.create_task(agent._hangup_when_idle(
            session, hangup, idle_seconds=0.05, poll_seconds=0.002,
        ))
        await asyncio.sleep(0.12)
        hangup.assert_not_awaited()
        session.agent_state = "listening"
        await task
        hangup.assert_awaited_once()

    asyncio.run(scenario())


def test_a_real_call_arms_the_idle_watchdog(monkeypatch):
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    agent._cancel_background_tasks()
    monkeypatch.setattr(agent, "IDLE_HANGUP_SECONDS", 0.05)
    monkeypatch.setattr(agent, "IDLE_POLL_SECONDS", 0.002)
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_idle1",
    }, identity="sip_+34600000092")
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1", conversation_id="conv-1", instructions="full prompt",
        greeting_instruction="greet", language="es", on_vacation=False,
        transfer_available=False, reminders_enabled=False, catalog=[],
    )
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(context, "record_call", lambda **kwargs: None)

    async def scenario():
        await agent.entrypoint(ctx)
        assert any(t.get_name() == "idle-hangup" for t in agent._background_tasks)
        await asyncio.gather(*agent._background_tasks)

    asyncio.run(scenario())
    ctx.api.room.remove_participant.assert_awaited_once()


def test_hangup_is_skipped_when_the_caller_already_left():
    participant = FakeParticipant({"sip.phoneNumber": "+34600000092"}, identity="sip_gone")
    ctx = FakeJobContext(participant)
    ctx.room.remote_participants = {}  # the caller dropped the line first

    asyncio.run(agent._hangup(ctx, participant))

    ctx.api.room.remove_participant.assert_not_awaited()


def test_end_call_on_a_real_call_removes_the_sip_participant(monkeypatch):
    # Entrypoint wiring: the tool the model sees is bound to THIS call's SIP participant.
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    monkeypatch.setattr(agent, "HANGUP_IDLE_SECONDS", 0.01)
    monkeypatch.setattr(agent, "HANGUP_POLL_SECONDS", 0.002)
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    }, identity="sip_+34600000092")
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1", conversation_id="conv-1", instructions="full prompt",
        greeting_instruction="greet", language="es", on_vacation=False,
        transfer_available=False, reminders_enabled=False, catalog=[],
    )
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(context, "record_call", lambda **kwargs: None)

    async def scenario():
        await agent.entrypoint(ctx)
        session = FakeAgentSession.instances[-1]
        end_call = next(t for t in session.agent.tools if t.id == "end_call")
        result = await end_call(FakeRunContext(), reason="cliente despedido")
        await asyncio.gather(*agent._background_tasks)
        return result

    result = asyncio.run(scenario())
    assert "despidete" in result.lower()
    ctx.api.room.remove_participant.assert_awaited_once()
    removed = ctx.api.room.remove_participant.await_args.args[0]
    assert removed.identity == "sip_+34600000092"
    assert removed.room == "room-1"


# --- entrypoint (realtime-model-failure fix: a session.start()/generate_reply() failure must not
# leave the caller on a silent open line) ---------------------------------------------------------


class FakeSpeechHandle:
    """Mirrors the SDK contract (livekit-agents SpeechHandle): awaiting / wait_for_playout never
    raises; ``exception()`` reports a failed generation once the handle is done."""

    def __init__(self, error: BaseException | None = None) -> None:
        self._error = error

    def __await__(self):
        # ``await handle`` (the greeting path) resolves once playout is done and never raises.
        return self.wait_for_playout().__await__()

    async def wait_for_playout(self):
        return None

    def done(self) -> bool:
        return True

    def exception(self) -> BaseException | None:
        return self._error


# The exact message livekit-agents (1.6.x and 1.8.x, AgentActivity.say) raises on a session whose
# only model is a RealtimeModel that does not declare ``supports_say`` — which the OpenAI realtime
# plugin never does. Straight from the 2026-09-05 production call log.
SAY_WITHOUT_TTS_ERROR = (
    "trying to generate speech from text without a TTS model or a RealtimeSession that "
    "supports say(); add a TTS model to AgentSession to enable say()"
)


class FakeAgentSession:
    """Stands in for livekit.agents.AgentSession with the realtime-only behaviour the production
    agent actually runs: ``say`` raises exactly as the SDK does (no TTS, realtime model without
    ``supports_say``), so any path that still leans on it fails here the way it failed on a real
    call. ``generate_reply`` records the instructions it was given and raises only when a failure
    has been scripted in ``scripted_failures`` (consumed in order): one scripted failure means "the
    first generate_reply of this test fails", which is how a routine OpenAI 429/5xx on the greeting
    is simulated while the fallback session's own generate_reply still succeeds."""

    instances: list["FakeAgentSession"] = []
    scripted_failures: list[str] = []
    # A "decline": generate_reply returns normally but the handle carries an exception — the
    # GPT-Live shape, where the model may not start speaking when asked (10 s adapter timeout).
    scripted_declines: list[str] = []

    @classmethod
    def reset(cls) -> None:
        cls.instances.clear()
        cls.scripted_failures.clear()
        cls.scripted_declines.clear()

    def __init__(self, llm=None, **kwargs) -> None:
        # **kwargs so session tuning (turn handling, interruption thresholds) can be added
        # without this stand-in having to track every option the real session accepts.
        self.llm = llm
        # Mirrors AgentSession.tts: None on a realtime-only session (say() raises exactly as the
        # SDK does), set on the live session (say() works and records the line).
        self.tts = kwargs.get("tts")
        self.agent_state = "listening"
        self.user_state = "listening"
        self.options = SimpleNamespace(interruption=kwargs.get("turn_handling", {}))
        self.history = SimpleNamespace(messages=lambda: [])
        self.closed = False
        self.agent = None
        # Mirrors AgentSession.on: listeners the production builder attaches (tool tracing).
        self.listeners: list[tuple[str, object]] = []
        self.replies: list = []
        self.said: list[str] = []
        FakeAgentSession.instances.append(self)

    async def start(self, *, room=None, agent=None, room_input_options=None) -> None:
        self.agent = agent

    def on(self, name, fn):
        self.listeners.append((name, fn))

    def generate_reply(self, *, instructions=None) -> FakeSpeechHandle:
        self.replies.append(instructions)
        if FakeAgentSession.scripted_failures:
            raise RuntimeError(FakeAgentSession.scripted_failures.pop(0))
        if FakeAgentSession.scripted_declines:
            return FakeSpeechHandle(error=RuntimeError(FakeAgentSession.scripted_declines.pop(0)))
        return FakeSpeechHandle()

    def say(self, text: str) -> FakeSpeechHandle:
        self.said.append(text)
        if self.tts is None:
            raise RuntimeError(SAY_WITHOUT_TTS_ERROR)
        return FakeSpeechHandle()

    async def aclose(self) -> None:
        self.closed = True


class FakeJobContext:
    """Stands in for livekit.agents.JobContext — only the surface entrypoint() actually touches."""

    def __init__(self, participant: FakeParticipant) -> None:
        self.job = SimpleNamespace(id="job-1")
        self.room = SimpleNamespace(name="room-1")
        self.api = SimpleNamespace(room=SimpleNamespace(remove_participant=AsyncMock()))
        self.connect = AsyncMock()
        self.wait_for_participant = AsyncMock(return_value=participant)
        self._shutdown_callbacks: list = []

    def add_shutdown_callback(self, cb) -> None:
        self._shutdown_callbacks.append(cb)

    async def run_shutdown_callbacks(self) -> None:
        for cb in self._shutdown_callbacks:
            await cb()


def test_a_realtime_model_failure_speaks_the_fallback_hangs_up_and_still_posts_a_failed_record(
    monkeypatch,
):
    # Before this fix, a session.start()/generate_reply() exception here was only logged — the
    # caller stayed connected to a live, silent call. It must now go through the exact same
    # say-one-honest-line-and-hang-up path the /session failure a few lines above already uses,
    # and the shutdown callback (registered unconditionally at the top of entrypoint) must still
    # post a call record with outcome FAILED.
    FakeAgentSession.reset()
    FakeAgentSession.scripted_failures.append("simulated OpenAI 429")
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    })
    ctx = FakeJobContext(participant)

    session_ctx = context.VoiceSession(
        bot_id="bot-1",
        conversation_id="conv-1",
        instructions="be nice",
        greeting_instruction="say hi",
        language="es",
        on_vacation=False,
        transfer_available=False,
        reminders_enabled=False,
        catalog=[],
    )
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    recorded: dict = {}
    monkeypatch.setattr(context, "record_call", lambda **kwargs: recorded.update(kwargs))

    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(agent, "Agent", lambda **kwargs: kwargs)
    monkeypatch.setattr(agent.openai.realtime, "RealtimeModel", lambda **kwargs: object())

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())

    # Two sessions: the real one (whose generate_reply failed) and _say_and_hangup's own — both
    # closed, proving the failed session isn't just abandoned mid-call.
    assert len(FakeAgentSession.instances) == 2
    assert all(session.closed for session in FakeAgentSession.instances)
    # The SIP leg was actually terminated, not left open and silent.
    ctx.api.room.remove_participant.assert_awaited_once()

    assert recorded["outcome"] == "FAILED"
    assert recorded["conversation_id"] == "conv-1"
    # ...and the fallback line was actually spoken — through the realtime model, never say().
    fallback_session = FakeAgentSession.instances[1]
    assert fallback_session.said == []
    assert any(agent.FALLBACK_LINE in (reply or "") for reply in fallback_session.replies)


# --- the fallback line itself (2026-09-05 production call log: session.say() raised "trying to
# generate speech from text without a TTS model or a RealtimeSession that supports say()" because
# the fallback session's only model is the OpenAI realtime model — so a caller whose GET /session
# failed got a silent hang-up instead of the Spanish apology) -------------------------------------


def _fallback_call(monkeypatch) -> tuple[FakeJobContext, dict]:
    """Shared wiring for the pre-session failure tests: a SIP participant with a resolvable
    caller/called pair, fakes for the LiveKit surface, a recorder for POST /calls. Deliberately
    does NOT touch context.fetch_session — each test decides how the backend fails."""
    FakeAgentSession.reset()
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    })
    ctx = FakeJobContext(participant)
    recorded: dict = {}
    monkeypatch.setattr(context, "record_call", lambda **kwargs: recorded.update(kwargs))
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(agent, "Agent", lambda **kwargs: kwargs)
    monkeypatch.setattr(agent.openai.realtime, "RealtimeModel", lambda **kwargs: object())
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    return ctx, recorded


def _raise(exc: Exception):
    raise exc


def _assert_fallback_spoken_and_hung_up(ctx: FakeJobContext, recorded: dict) -> FakeAgentSession:
    assert len(FakeAgentSession.instances) == 1, "only the fallback session should have been built"
    fallback_session = FakeAgentSession.instances[0]
    # Spoken through the realtime model (generate_reply) with the line itself inside the
    # instruction, so the model says it verbatim — never through say(), which has no TTS behind it.
    assert fallback_session.said == []
    assert len(fallback_session.replies) == 1
    assert agent.FALLBACK_LINE in fallback_session.replies[0]
    assert fallback_session.closed
    # The SIP leg was terminated exactly once — the caller is not left connected.
    ctx.api.room.remove_participant.assert_awaited_once()
    assert recorded["outcome"] == "FAILED"
    assert recorded["conversation_id"] is None
    assert recorded["called"] == "34600000091"
    assert recorded["caller"] == "34600000092"
    return fallback_session


def test_the_live_engine_gives_the_agent_the_voice_prompt_and_the_model_the_backend_prompt(
    monkeypatch,
):
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    })
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1",
        conversation_id="conv-1",
        instructions="full prompt",
        greeting_instruction="greet",
        language="es",
        on_vacation=False,
        transfer_available=False,
        reminders_enabled=False,
        catalog=[],
        voice_instructions="voice prompt",
        backend_instructions="backend prompt",
    )
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(context, "record_call", lambda **kwargs: None)

    asyncio.run(agent.entrypoint(ctx))

    session = FakeAgentSession.instances[-1]
    assert session.agent.instructions == "voice prompt"
    # FakeAgentSession keeps the raw model it was given (no DuplexRealtimeAdapter wrapping)
    assert session.llm._opts.responses["instructions"] == "backend prompt"
    assert session.replies == ["greet"]
    # a real call always carries end_call, bound to the SIP hangup
    assert any(t.id == "end_call" for t in session.agent.tools)


def test_the_live_engine_refuses_a_blank_voice_prompt_and_speaks_the_fallback(monkeypatch):
    # A backend deployed before the split answers with no voiceInstructions. A voice model with
    # no persona must not answer a customer: fallback line, hang-up, FAILED record.
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    })
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1",
        conversation_id="conv-1",
        instructions="full prompt",
        greeting_instruction="greet",
        language="es",
        on_vacation=False,
        transfer_available=False,
        reminders_enabled=False,
        catalog=[],
    )
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    records: list[dict] = []
    monkeypatch.setattr(context, "record_call", lambda **kwargs: records.append(kwargs))

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())

    fallback = FakeAgentSession.instances[-1]
    assert fallback.said == [agent.FALLBACK_LINE]
    assert all(s.replies != ["greet"] for s in FakeAgentSession.instances)
    ctx.api.room.remove_participant.assert_awaited_once()
    assert records[0]["outcome"] == "FAILED"


def test_a_declined_greeting_is_logged_and_the_call_goes_on(monkeypatch, caplog):
    # GPT-Live may not start speaking when asked (the adapter fails the handle after 10 s).
    # The caller is on a live line the model answers when they speak, so this is logged, not
    # routed to the fallback-and-hangup path.
    FakeAgentSession.reset()
    FakeAgentSession.scripted_declines.append("the model did not start speaking when asked")
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    })
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1", conversation_id="conv-1", instructions="full prompt",
        greeting_instruction="greet", language="es", on_vacation=False,
        transfer_available=False, reminders_enabled=False, catalog=[],
        voice_instructions="voice prompt", backend_instructions="backend prompt",
    )
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(context, "record_call", lambda **kwargs: None)

    with caplog.at_level("WARNING", logger="voice-agent"):
        asyncio.run(agent.entrypoint(ctx))

    assert len(FakeAgentSession.instances) == 1  # no fallback session was opened
    assert FakeAgentSession.instances[0].closed is False
    ctx.api.room.remove_participant.assert_not_awaited()
    assert any("greeting" in r.message and "declined" in r.message for r in caplog.records)


def test_call_shutdown_cancels_a_pending_payment_announcer(monkeypatch):
    FakeAgentSession.reset()
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_abc123",
    })
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1", conversation_id="conv-1", instructions="full prompt",
        greeting_instruction="greet", language="es", on_vacation=False,
        transfer_available=False, reminders_enabled=False, catalog=[],
    )
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(context, "record_call", lambda **kwargs: None)

    async def scenario():
        await agent.entrypoint(ctx)
        pending = asyncio.create_task(asyncio.sleep(3600))
        agent._track_background(pending)
        await ctx.run_shutdown_callbacks()
        await asyncio.sleep(0.01)  # one loop turn for the CancelledError to land
        return pending.cancelled()

    assert asyncio.run(scenario()) is True


def test_a_session_fetch_failure_speaks_the_fallback_line_through_the_realtime_model(monkeypatch):
    ctx, recorded = _fallback_call(monkeypatch)
    monkeypatch.setattr(
        context,
        "fetch_session",
        lambda *, called, caller: _raise(context.BackendError("GET /session failed: 502")),
    )

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())

    _assert_fallback_spoken_and_hung_up(ctx, recorded)


def test_the_fallback_agent_is_told_to_say_the_line_verbatim(monkeypatch):
    ctx, recorded = _fallback_call(monkeypatch)
    monkeypatch.setattr(
        context, "fetch_session", lambda *, called, caller: _raise(RuntimeError("boom"))
    )

    asyncio.run(agent.entrypoint(ctx))

    fallback_session = FakeAgentSession.instances[0]
    # Agent(...) is faked as its kwargs; the session-level instructions carry the line too, so
    # the model has one job and one text whichever instruction it weighs more.
    assert agent.FALLBACK_LINE in fallback_session.agent["instructions"]


def test_the_fallback_line_goes_through_say_when_a_tts_is_attached(monkeypatch):
    # GPT-Live cannot speak a script word for word and may decline a generate_reply; with a TTS
    # attached (the live session) the line goes through say(), verbatim by construction.
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
    })
    ctx = FakeJobContext(participant)

    asyncio.run(agent._say_and_hangup(ctx, participant, agent.FALLBACK_LINE))

    session = FakeAgentSession.instances[-1]
    assert session.tts is not None
    # TTS only: no GPT-Live connection is opened (and paid for) to speak one apology, and no
    # duplex model is listening that could talk over the line.
    assert session.llm is None
    assert session.said == [agent.FALLBACK_LINE]
    assert session.replies == []
    assert session.closed is True
    ctx.api.room.remove_participant.assert_awaited_once()


def test_the_fallback_line_stays_verbatim_through_generate_reply_on_the_realtime_engine(monkeypatch):
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
    })
    ctx = FakeJobContext(participant)

    asyncio.run(agent._say_and_hangup(ctx, participant, agent.FALLBACK_LINE))

    session = FakeAgentSession.instances[-1]
    assert session.tts is None
    assert session.said == []
    assert session.replies == [agent._verbatim_instruction(agent.FALLBACK_LINE)]


def test_an_unset_backend_url_speaks_the_fallback_and_hangs_up(monkeypatch):
    # The real context.fetch_session with no backend URL at all (the misconfiguration the
    # runbook's pre-flight item 1 warns about): it raises before any network I/O, and the caller
    # must still hear the apology and be hung up on.
    ctx, recorded = _fallback_call(monkeypatch)
    monkeypatch.delenv("EXPRESSAI_BACKEND_URL", raising=False)

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())

    _assert_fallback_spoken_and_hung_up(ctx, recorded)


def test_an_unreachable_backend_speaks_the_fallback_and_hangs_up(monkeypatch):
    # The real context.fetch_session against a port nothing listens on: connection refused is an
    # httpx.HTTPError, wrapped as BackendError, and must land on the same fallback path.
    ctx, recorded = _fallback_call(monkeypatch)
    monkeypatch.setenv("EXPRESSAI_BACKEND_URL", "http://127.0.0.1:9")
    monkeypatch.setenv("EXPRESSAI_INTERNAL_TOKEN", "test-token")

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())

    _assert_fallback_spoken_and_hung_up(ctx, recorded)


def test_a_failure_while_speaking_the_fallback_still_hangs_up(monkeypatch):
    # If the realtime model itself is what is broken (the fallback's generate_reply raises), the
    # one thing that must still happen is the hang-up: a caller must never be left connected in
    # silence.
    ctx, recorded = _fallback_call(monkeypatch)
    monkeypatch.setattr(
        context, "fetch_session", lambda *, called, caller: _raise(RuntimeError("boom"))
    )
    FakeAgentSession.scripted_failures.append("simulated realtime outage on the fallback")

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())

    assert FakeAgentSession.instances[0].closed
    ctx.api.room.remove_participant.assert_awaited_once()
    assert recorded["outcome"] == "FAILED"


def test_a_failure_closing_the_fallback_session_still_hangs_up(monkeypatch):
    ctx, _ = _fallback_call(monkeypatch)
    monkeypatch.setattr(
        context, "fetch_session", lambda *, called, caller: _raise(RuntimeError("boom"))
    )

    class ExplodingOnClose(FakeAgentSession):
        async def aclose(self) -> None:
            raise RuntimeError("websocket already gone")

    monkeypatch.setattr(agent, "AgentSession", ExplodingOnClose)

    asyncio.run(agent.entrypoint(ctx))

    ctx.api.room.remove_participant.assert_awaited_once()


def test_a_fallback_playout_that_never_finishes_is_bounded_and_still_hangs_up(monkeypatch):
    # wait_for_playout() on a realtime handle can hang when the model never produces audio; the
    # fallback bounds it so the SIP leg is dropped instead of held open indefinitely.
    ctx, _ = _fallback_call(monkeypatch)
    monkeypatch.setattr(
        context, "fetch_session", lambda *, called, caller: _raise(RuntimeError("boom"))
    )
    monkeypatch.setattr(agent, "FALLBACK_SPEECH_TIMEOUT_SECONDS", 0.01)

    class NeverEndingHandle(FakeSpeechHandle):
        async def wait_for_playout(self):
            await asyncio.sleep(3600)

    class HangingSession(FakeAgentSession):
        def generate_reply(self, *, instructions=None):
            self.replies.append(instructions)
            return NeverEndingHandle()

    monkeypatch.setattr(agent, "AgentSession", HangingSession)

    started = time.monotonic()
    asyncio.run(agent.entrypoint(ctx))

    assert time.monotonic() - started < 5
    assert FakeAgentSession.instances[0].closed
    ctx.api.room.remove_participant.assert_awaited_once()


# --- _poll_for_payment (stays on the line up to PAYMENT_WAIT_SECONDS, never optimistic) ---------


def test_polling_reports_paid_as_soon_as_the_backend_does(monkeypatch):
    sleeps: list = []

    async def fake_sleep(seconds: float) -> None:
        sleeps.append(seconds)

    statuses = iter([
        {"paid": False, "status": "PENDING"},
        {"paid": True, "status": "COMPLETED"},
    ])
    monkeypatch.setattr(context, "order_status", lambda payment_id: next(statuses))

    result = asyncio.run(agent._poll_for_payment("pay-1", sleep_fn=fake_sleep))

    assert result is True
    # Two intervals: the first poll was still pending, the second came back paid.
    assert sleeps == [agent.POLL_INTERVAL_SECONDS, agent.POLL_INTERVAL_SECONDS]


def test_polling_stops_at_the_bound_and_never_reports_paid(monkeypatch):
    # a customer who wanders off must not hold the call open forever
    async def fake_sleep(seconds: float) -> None:
        return None

    monkeypatch.setattr(
        context, "order_status", lambda payment_id: {"paid": False, "status": "PENDING"}
    )

    started = time.monotonic()
    result = asyncio.run(agent._poll_for_payment("pay-1", sleep_fn=fake_sleep))
    elapsed = time.monotonic() - started

    assert result is False
    assert elapsed <= agent.PAYMENT_WAIT_SECONDS


def test_polling_treats_an_errored_poll_as_pending_never_paid(monkeypatch):
    # context.order_status already collapses transport errors to not-paid (status "UNKNOWN") —
    # this proves the poll loop trusts that flag rather than adding its own optimistic reading.
    async def fake_sleep(seconds: float) -> None:
        return None

    monkeypatch.setattr(
        context, "order_status", lambda payment_id: {"paid": False, "status": "UNKNOWN"}
    )

    result = asyncio.run(agent._poll_for_payment("pay-1", sleep_fn=fake_sleep))
    assert result is False


# --- place_order tool body (built via _build_order_tool) -----------------------------------------


class FakeRunContext:
    """Stands in for livekit.agents.RunContext — the tool under test reads ``.session`` to hand
    the payment announcer the AgentSession it must speak through."""

    def __init__(self) -> None:
        self.session = FakeAgentSession()
        # the speech the tool call belongs to; ``interrupted`` flips when the caller barges in
        self.speech_handle = SimpleNamespace(interrupted=False)


async def _immediate_true(payment_id: str, **kwargs) -> bool:
    return True


async def _immediate_false(payment_id: str, **kwargs) -> bool:
    return False


async def _run_with_background(coro):
    """Runs a tool call and then every background task it spawned, so a test observes what the
    announcer did instead of leaking a pending task past the event loop."""
    result = await coro
    await asyncio.gather(*agent._background_tasks)
    return result


def _order_catalog() -> list[dict]:
    return [{"sellableId": "s1", "name": "Feijoada", "priceMinor": 1150, "currency": "eur",
              "stock": None}]


def test_place_order_returns_as_soon_as_the_link_is_sent_and_announces_the_payment_later(monkeypatch):
    # Under GPT-Live the voice model keeps talking while a tool runs and is documented to guess
    # outcomes, so the tool must not hold the model for 120 s of polling. It returns "link sent,
    # do NOT confirm payment", and a background task speaks up when the backend reports paid.
    FakeAgentSession.reset()
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    checkout_calls: list[dict] = []

    def fake_place_order(**kwargs):
        checkout_calls.append(kwargs)
        return {"paymentId": "pay-1", "itemCount": 2, "totalMinor": 2300, "currency": "eur",
                "sentToWhatsapp": True}

    monkeypatch.setattr(context, "place_order", fake_place_order)
    polled: list[str] = []

    async def poll(payment_id: str, **kwargs) -> bool:
        polled.append(payment_id)
        return True

    monkeypatch.setattr(agent, "_poll_for_payment", poll)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=2)]
    result = asyncio.run(_run_with_background(tool(
        run_ctx, items=items, fulfilment_mode="DELIVERY", address="Ronda Magdalena 70", note=None,
    )))

    assert checkout_calls[0]["conversation_id"] == "conv-1"
    assert checkout_calls[0]["lines"] == [{"sellableId": "s1", "quantity": 2}]
    assert checkout_calls[0]["fulfilment"] == {"mode": "DELIVERY", "address": "Ronda Magdalena 70"}
    assert checkout_calls[0]["client_order_id"]  # generated, non-blank
    # the model is told the link is out and NOT to confirm payment on its own
    assert "WhatsApp" in result
    assert "NO confirmes el pago" in result
    assert "http" not in result.lower()
    # the announcer polled this payment and spoke once
    assert polled == ["pay-1"]
    assert run_ctx.session.replies == [agent.PAYMENT_RECEIVED_INSTRUCTION]


def test_the_announcer_stays_silent_when_the_payment_never_lands(monkeypatch):
    FakeAgentSession.reset()
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    monkeypatch.setattr(context, "place_order", lambda **kwargs: {
        "paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": "eur",
        "sentToWhatsapp": True,
    })
    monkeypatch.setattr(agent, "_poll_for_payment", _immediate_false)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    result = asyncio.run(_run_with_background(tool(
        run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None,
    )))

    assert "NO confirmes el pago" in result
    assert run_ctx.session.replies == []


def test_cancelling_background_tasks_stops_a_pending_announcer():
    async def scenario():
        started = asyncio.Event()

        async def never_paid(payment_id: str, **kwargs) -> bool:
            started.set()
            await asyncio.sleep(3600)
            return False

        session = FakeAgentSession()
        task = asyncio.create_task(agent._announce_payment(session, "pay-1", poll=never_paid))
        agent._track_background(task)
        await started.wait()
        agent._cancel_background_tasks()
        await asyncio.sleep(0.01)  # one loop turn for the CancelledError to land
        return task.cancelled(), session.replies

    cancelled, replies = asyncio.run(scenario())
    assert cancelled is True
    assert replies == []


def test_the_announcer_stays_quiet_when_the_payment_lands_after_the_caller_hung_up():
    # The common path: "the link is on your WhatsApp", the caller hangs up, then pays from the
    # phone. RoomIO has already closed the AgentSession (generate_reply raises "AgentSession
    # isn't running") while the job — and its shutdown cancel — only ends when the room does.
    class ClosedSession(FakeAgentSession):
        def generate_reply(self, *, instructions=None):
            raise RuntimeError("AgentSession isn't running")

    session = ClosedSession()
    paid = asyncio.run(agent._announce_payment(session, "pay-1", poll=_immediate_true))

    assert paid is True  # the poll's answer is still reported, just not spoken


def test_place_order_tool_reports_failure_and_spawns_no_announcer_when_checkout_raises(monkeypatch):
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    def raise_error(**kwargs):
        raise context.BackendError("boom")

    monkeypatch.setattr(context, "place_order", raise_error)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    result = asyncio.run(tool(
        run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None,
    ))

    # Nothing was placed, so nothing was told to the customer about a link that doesn't exist.
    assert run_ctx.session.replies == []
    assert isinstance(result, str) and result


def test_place_order_tool_gives_two_separate_orders_two_separate_client_order_ids(monkeypatch):
    # F1 (post-review fix): a caller who orders, pays, then adds "y un refresco tambien" before
    # hanging up places TWO distinct orders in one call. Binding a single clientOrderId to the
    # whole tool (the old, buggy behaviour this test replaces) made the second checkout collide
    # with the first one's idempotency key — the backend correctly treated it as a replay and
    # handed back the FIRST order's paymentId/totals, which the agent would then poll and confirm
    # as paid: a false payment confirmation for an item that was never charged. Each invocation
    # must mint its own key and poll its own paymentId.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    checkout_calls: list[dict] = []
    responses = iter([
        {"paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": "eur",
         "sentToWhatsapp": True},
        {"paymentId": "pay-2", "itemCount": 1, "totalMinor": 500, "currency": "eur",
         "sentToWhatsapp": True},
    ])

    def fake_place_order(**kwargs):
        checkout_calls.append(kwargs)
        return next(responses)

    polled_payment_ids: list[str] = []

    async def fake_poll(payment_id: str, **kwargs) -> bool:
        polled_payment_ids.append(payment_id)
        return True

    monkeypatch.setattr(context, "place_order", fake_place_order)
    monkeypatch.setattr(agent, "_poll_for_payment", fake_poll)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    asyncio.run(_run_with_background(
        tool(run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None)))
    asyncio.run(_run_with_background(
        tool(run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None)))

    assert len(checkout_calls) == 2
    first_key = checkout_calls[0]["client_order_id"]
    second_key = checkout_calls[1]["client_order_id"]
    assert first_key and second_key
    assert first_key != second_key

    # The exact assertion that would have caught the bug: the agent polls each order's OWN
    # paymentId, never the first order's stale id for the second order.
    assert polled_payment_ids == ["pay-1", "pay-2"]


def _sellable_id_values(tool) -> list[str]:
    """The ids the tool's JSON schema will actually accept. Pydantic renders a multi-value
    ``Literal`` as ``enum`` and a single-value one as ``const``; both are restrictions."""
    schema = build_legacy_openai_schema(tool)["function"]["parameters"]
    field = schema["$defs"]["OrderItem"]["properties"]["sellable_id"]
    if "enum" in field:
        return list(field["enum"])
    assert "const" in field, f"sellable_id is unrestricted: {field}"
    return [field["const"]]


def test_the_tool_schema_restricts_sellable_id_to_this_calls_catalog(monkeypatch):
    # C1: sellable_id used to be an open string describing a catalog the model had never been
    # shown, so it could not produce a valid id at all. The chat channel has always pinned it to
    # an enum of the real ids (AnthropicAiGateway); voice must too.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=[
        {"sellableId": "sel_feijoada", "name": "Feijoada", "priceMinor": 1150, "currency": "eur",
         "stock": 5},
        {"sellableId": "sel_coxinha", "name": "Coxinhas", "priceMinor": 300, "currency": "eur",
         "stock": None},
    ])
    tool = agent._build_order_tool(session_ctx)

    assert _sellable_id_values(tool) == ["sel_feijoada", "sel_coxinha"]


def test_the_tool_schema_enum_follows_a_different_catalog(monkeypatch):
    # The enum is per call, not a constant: proves it is built from session_ctx.catalog rather
    # than baked in at import.
    session_ctx = FakeSessionContext("conv-2", transfer_available=False, catalog=[
        {"sellableId": "other-1", "name": "Otra cosa", "priceMinor": 100, "currency": "eur",
         "stock": None},
    ])
    tool = agent._build_order_tool(session_ctx)

    assert _sellable_id_values(tool) == ["other-1"]


def test_catalog_ids_skips_blanks_and_duplicates():
    assert agent._catalog_ids([
        {"sellableId": "a"}, {"sellableId": ""}, {"name": "no id"}, {"sellableId": "a"},
        {"sellableId": "b"},
    ]) == ["a", "b"]


# --- C3: the agent must honour sentToWhatsapp -----------------------------------------------------


def test_place_order_never_claims_delivery_when_the_link_was_not_sent(monkeypatch):
    # The old tool ignored sentToWhatsapp entirely: it told the caller "ya esta en tu WhatsApp"
    # and then waited 120 seconds for a payment that could never arrive, because the link had
    # never reached them.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    monkeypatch.setattr(context, "place_order", lambda **kwargs: {
        "paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": "eur",
        "sentToWhatsapp": False,
    })
    handoffs: list = []
    monkeypatch.setattr(context, "request_handoff",
                        lambda **kwargs: handoffs.append(kwargs))
    polled: list = []

    async def fake_poll(payment_id: str, **kwargs) -> bool:
        polled.append(payment_id)
        return True

    monkeypatch.setattr(agent, "_poll_for_payment", fake_poll)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    result = asyncio.run(tool(
        run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None,
    ))

    # No claim of delivery, anywhere.
    assert run_ctx.session.replies == []
    assert "NO ha llegado" in result
    # A human is told, and the call is not held open polling a link nobody has.
    assert len(handoffs) == 1
    assert polled == []


# --- C2: a timeout is unknown, not failed ---------------------------------------------------------


def test_place_order_treats_an_unknown_outcome_as_unknown_and_forbids_re_placing(monkeypatch):
    # A timeout may well have left a real Stripe checkout and a real payment link behind. Telling
    # the model "puedes intentarlo de nuevo" there is how one order becomes two charges on a
    # system with no refund capability.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    def raise_unknown(**kwargs):
        raise context.BackendOutcomeUnknown("timeout")

    monkeypatch.setattr(context, "place_order", raise_unknown)
    handoffs: list = []
    monkeypatch.setattr(context, "request_handoff", lambda **kwargs: handoffs.append(kwargs))

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    result = asyncio.run(tool(
        run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None,
    ))

    assert run_ctx.session.replies == []
    assert "no lo vuelvas a registrar" in result.lower()
    assert "intentarlo de nuevo" not in result.lower()
    assert len(handoffs) == 1


# --- minor: a null currency must not raise AFTER the checkout succeeded --------------------------


def test_place_order_survives_a_null_currency(monkeypatch):
    # currency is null when the backend's payment-item snapshot came back empty; .upper() on it
    # raised an AttributeError *after* the checkout had already succeeded, which the model read as
    # a failure — the duplicate-order shape again.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    monkeypatch.setattr(context, "place_order", lambda **kwargs: {
        "paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": None,
        "sentToWhatsapp": True,
    })
    monkeypatch.setattr(agent, "_poll_for_payment", _immediate_true)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    result = asyncio.run(_run_with_background(tool(
        run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None,
    )))

    assert "10.00" in result
    assert run_ctx.session.replies == [agent.PAYMENT_RECEIVED_INSTRUCTION]


def test_place_order_tool_uses_one_stable_client_order_id_for_the_whole_invocation(monkeypatch):
    # The flip side of the fix above: within a SINGLE invocation, the key must still be one fixed
    # value for the duration of that order attempt — that's what would let a retry of the checkout
    # call inside this same invocation reuse it safely, per context.place_order's idempotency
    # contract. uuid4 is frozen to a known value so the test can assert the exact key used, proving
    # it's generated once per invocation (not once at tool-build time — the F1 bug — and not
    # re-minted mid-invocation).
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    fixed_id = uuid.UUID("11111111-1111-1111-1111-111111111111")
    monkeypatch.setattr(agent.uuid, "uuid4", lambda: fixed_id)

    checkout_calls: list[dict] = []

    def fake_place_order(**kwargs):
        checkout_calls.append(kwargs)
        return {"paymentId": "pay-1", "itemCount": 1, "totalMinor": 1000, "currency": "eur",
                "sentToWhatsapp": True}

    monkeypatch.setattr(context, "place_order", fake_place_order)
    monkeypatch.setattr(agent, "_poll_for_payment", _immediate_true)

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    asyncio.run(_run_with_background(
        tool(run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None)))

    assert checkout_calls[0]["client_order_id"] == str(fixed_id)


# --- schedule_reminder tool body (built via _build_reminder_tool) --------------------------------


def test_reminder_tool_confirms_the_date_and_time_the_backend_computed(monkeypatch):
    calls: list[dict] = []

    def fake_schedule_reminder(**kwargs):
        calls.append(kwargs)
        return {"date": "2026-09-01", "time": "09:00"}

    monkeypatch.setattr(context, "schedule_reminder", fake_schedule_reminder)
    tool = agent._build_reminder_tool("conv-1")

    result = asyncio.run(tool(
        FakeRunContext(), fire_at_iso="2026-09-01T09:00", instruction="El negocio ha reabierto",
        menu_dish=None,
    ))

    assert calls[0]["conversation_id"] == "conv-1"
    assert calls[0]["fire_at_iso"] == "2026-09-01T09:00"
    assert calls[0]["instruction"] == "El negocio ha reabierto"
    assert calls[0]["menu_dish"] is None
    assert "2026-09-01" in result
    assert "09:00" in result


def test_reminder_tool_passes_menu_dish_through(monkeypatch):
    calls: list[dict] = []

    def fake_schedule_reminder(**kwargs):
        calls.append(kwargs)
        return {"date": "2026-08-10", "time": "10:00"}

    monkeypatch.setattr(context, "schedule_reminder", fake_schedule_reminder)
    tool = agent._build_reminder_tool("conv-1")

    asyncio.run(tool(
        FakeRunContext(), fire_at_iso="2026-08-10T10:00",
        instruction="Recuerda el dia de feijoada", menu_dish="Feijoada",
    ))

    assert calls[0]["menu_dish"] == "Feijoada"


def test_reminder_tool_reports_a_backend_refusal_without_claiming_success(monkeypatch):
    # A refusal (past time, more than 30 days out, reminders disabled) must never be reported as
    # scheduled — the model self-checks the 30-day rule from the tool description, but this is the
    # server-side backstop for when it doesn't.
    def raise_error(**kwargs):
        raise context.BackendError("boom")

    monkeypatch.setattr(context, "schedule_reminder", raise_error)
    tool = agent._build_reminder_tool("conv-1")

    result = asyncio.run(tool(
        FakeRunContext(), fire_at_iso="2027-01-01T09:00", instruction="Avisar", menu_dish=None,
    ))

    assert isinstance(result, str) and result
    assert "2027" not in result  # no fabricated confirmation of a date that was never scheduled


def test_place_order_never_invites_a_retry_when_the_order_is_already_in_flight(monkeypatch):
    # A 409 says an attempt is running right now and will send its own payment link. The generic
    # failure branch invites a retry, and every retry mints a fresh client_order_id — so the
    # backend's ledger cannot match it and the caller ends up holding two links for one order.
    session_ctx = FakeSessionContext("conv-1", transfer_available=False, catalog=_order_catalog())
    tool = agent._build_order_tool(session_ctx)

    def raise_in_flight(**kwargs):
        raise context.OrderAlreadyInFlight("409")

    monkeypatch.setattr(context, "place_order", raise_in_flight)
    handoffs: list = []
    monkeypatch.setattr(context, "request_handoff", lambda **kwargs: handoffs.append(kwargs))

    run_ctx = FakeRunContext()
    items = [agent.OrderItem(sellable_id="s1", quantity=1)]
    result = asyncio.run(tool(
        run_ctx, items=items, fulfilment_mode="PICKUP", address=None, note=None,
    ))

    assert "no lo vuelvas a registrar" in result.lower()
    assert "intentarlo de nuevo" not in result.lower()
    # the customer is told the link is coming, not that anything failed
    assert "falla" not in result.lower() and "fallado" not in result.lower()
    assert len(handoffs) == 1


# --- audio quality: turn detection, denoising, noise cancellation -------------------------------


def test_session_pins_the_model_and_configures_turn_detection(monkeypatch):
    # An unconfigured AgentSession is what shipped first, and a real caller reported the agent
    # cutting itself off on background noise. Defaults must not silently return.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    async def build():
        return agent._build_session()

    session = asyncio.run(build())
    llm = session.llm

    assert llm.model == agent.REALTIME_MODEL
    assert llm._opts.turn_detection is not None
    # the plugin normalises the string into a NoiseReduction object
    assert llm._opts.input_audio_noise_reduction.type == agent.INPUT_NOISE_REDUCTION


def test_server_vad_mode_applies_the_tuned_thresholds(monkeypatch):
    # The tuning only matters if it reaches the model: assert the values, not merely the type.
    monkeypatch.setattr(agent, "VAD_MODE", "server")
    monkeypatch.setattr(agent, "VAD_THRESHOLD", 0.8)
    monkeypatch.setattr(agent, "VAD_SILENCE_MS", 900)

    td = agent._turn_detection()

    assert td.type == "server_vad"
    assert td.threshold == 0.8
    assert td.silence_duration_ms == 900


def test_semantic_vad_is_the_default_for_a_noisy_phone_line(monkeypatch):
    monkeypatch.setattr(agent, "VAD_MODE", "semantic")
    assert agent._turn_detection().type == "semantic_vad"


def test_room_input_options_enable_telephony_noise_cancellation():
    opts = agent._room_input_options()
    assert opts.noise_cancellation is not None


def test_the_agent_still_answers_when_the_noise_plugin_is_absent(monkeypatch):
    # Degrade to plain audio rather than failing to answer a customer's call.
    monkeypatch.setattr(agent, "noise_cancellation", None)
    opts = agent._room_input_options()
    assert opts.noise_cancellation is None


def test_a_single_stray_word_does_not_count_as_an_interruption(monkeypatch):
    # Reported from a live call: saying one word during the greeting made the agent restart the
    # greeting from the beginning. Interruptions must require sustained, multi-word speech —
    # while still letting a caller who genuinely starts talking cut in.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    async def build():
        return agent._build_session()

    session = asyncio.run(build())
    opts = session.options

    assert opts.interruption["min_duration"] == agent.MIN_INTERRUPTION_SECONDS
    assert opts.interruption["min_words"] == agent.MIN_INTERRUPTION_WORDS


def test_a_false_interruption_resumes_instead_of_regenerating():
    # Regeneration is what replayed the greeting from the top; resuming the paused audio is the
    # behaviour a caller expects.
    async def build():
        return agent._build_session()

    session = asyncio.run(build())
    opts = session.options

    assert opts.interruption["resume_false_interruption"] is True
    assert opts.interruption["false_interruption_timeout"] == agent.FALSE_INTERRUPTION_TIMEOUT


# --- engine switch (spec 2026-09-14): GPT-Live is the default, realtime is the rollback --------


def test_live_is_the_default_engine():
    # Read from the env at import: an unset secret must mean GPT-Live, so a secret set rewritten by
    # `lk agent update-secrets --overwrite` without VOICE_ENGINE cannot put callers back on realtime.
    if "VOICE_ENGINE" in os.environ:
        pytest.skip("VOICE_ENGINE is set in this environment")

    assert agent.VOICE_ENGINE == "live"


def test_the_realtime_engine_attaches_no_tts(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")

    async def build():
        return agent._build_session()

    session = asyncio.run(build())

    assert session.llm.model == agent.REALTIME_MODEL
    assert session.tts is None


def _elevenlabs_configured(monkeypatch, voice_id="voice-es-1"):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "elevenlabs")
    monkeypatch.setattr(agent, "ELEVENLABS_VOICE_ID", voice_id)
    monkeypatch.setenv("ELEVEN_API_KEY", "test-key")


def test_the_elevenlabs_engine_makes_the_realtime_model_answer_in_text_and_elevenlabs_speak(
    monkeypatch,
):
    # OpenAI's voices drift to a Latin American accent whatever the prompt says; the ElevenLabs
    # engine keeps the realtime model for hearing, turns and tools, and hands the words to a
    # native-speaker voice.
    from livekit.plugins import elevenlabs
    from livekit.plugins import openai as openai_plugin

    _elevenlabs_configured(monkeypatch)

    async def build():
        return agent._build_session()

    session = asyncio.run(build())

    assert session.llm.model == agent.REALTIME_MODEL
    assert session.llm._opts.modalities == ["text"]
    # ElevenLabs first; the OpenAI voice takes over if ElevenLabs refuses (quota used, outage),
    # so the caller never hears silence.
    from livekit.agents import tts as lk_tts

    assert isinstance(session.tts, lk_tts.FallbackAdapter)
    primary, backup = session.tts._tts_instances
    assert isinstance(primary, elevenlabs.TTS)
    assert primary._opts.voice_id == "voice-es-1"
    assert primary._opts.model == agent.ELEVENLABS_MODEL
    assert isinstance(backup, openai_plugin.TTS)


def test_the_elevenlabs_engine_reads_like_the_realtime_engine(monkeypatch):
    # Not live: the realtime prompt, the realtime busy states.
    _elevenlabs_configured(monkeypatch)

    assert agent._is_live() is False
    assert agent._busy_agent_states() == ("thinking", "speaking")


def test_the_elevenlabs_engine_without_a_voice_id_falls_back_to_the_realtime_voice(
    monkeypatch, caplog
):
    # Without a voice id the plugin would read Spanish in its English default voice.
    _elevenlabs_configured(monkeypatch, voice_id="")

    async def build():
        return agent._build_session()

    with caplog.at_level(logging.WARNING, logger="voice-agent"):
        session = asyncio.run(build())

    assert session.tts is None
    assert "VOICE_ELEVENLABS_VOICE_ID" in caplog.text


def test_the_elevenlabs_engine_without_a_key_falls_back_to_the_realtime_voice(monkeypatch, caplog):
    # A missing key would fail on the greeting, the first word of the call.
    _elevenlabs_configured(monkeypatch)
    monkeypatch.delenv("ELEVEN_API_KEY")

    async def build():
        return agent._build_session()

    with caplog.at_level(logging.WARNING, logger="voice-agent"):
        session = asyncio.run(build())

    assert session.tts is None
    assert "ELEVEN_API_KEY" in caplog.text


def test_the_fallback_line_is_read_by_the_elevenlabs_voice_without_a_realtime_connection(
    monkeypatch,
):
    FakeAgentSession.reset()
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    _elevenlabs_configured(monkeypatch)
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
    })
    ctx = FakeJobContext(participant)

    asyncio.run(agent._say_and_hangup(ctx, participant, agent.FALLBACK_LINE))

    session = FakeAgentSession.instances[-1]
    assert session.tts is not None
    assert session.llm is None
    assert session.said == [agent.FALLBACK_LINE]
    assert session.replies == []


def test_live_engine_builds_a_duplex_model_with_the_pinned_ids_and_a_tts(monkeypatch):
    # GPTLiveModel is a DuplexModel: AgentSession wraps it, so the pinned ids are read off the
    # plugin's own options rather than off session.llm.
    from livekit.agents.llm.duplex_adapter import DuplexRealtimeAdapter

    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def build():
        return agent._build_session(backend_instructions="backend prompt")

    session = asyncio.run(build())

    assert isinstance(session.llm, DuplexRealtimeAdapter)
    opts = session.llm._duplex_model._opts
    assert opts.model == agent.LIVE_MODEL
    assert opts.voice == agent.REALTIME_VOICE
    assert opts.delegation == "responses"
    assert opts.responses["model"] == agent.LIVE_BACKEND_MODEL
    assert opts.responses["instructions"] == "backend prompt"
    assert opts.responses["reasoning"] == {"effort": agent.LIVE_BACKEND_REASONING}
    # say() needs a TTS on a duplex session — this is what lets the fallback line be spoken
    assert session.tts is not None


def test_live_engine_sends_no_backend_instructions_when_there_are_none(monkeypatch):
    # The fallback-line session has no business prompt; an empty string must not reach OpenAI
    # as an instruction.
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def build():
        return agent._build_session()

    session = asyncio.run(build())

    assert "instructions" not in session.llm._duplex_model._opts.responses


# --- call tracing (2026-09-15) ---------------------------------------------------------------
# The first live end_call test produced a call with NO log line between the greeting and the
# caller's own hang-up: the framework logs tool execution only at DEBUG and the GPT-Live plugin
# logs delegations only under LK_OPENAI_DEBUG. Without these lines a call that ignores a tool is
# indistinguishable from one where the voice model never delegated.


def _tools_executed_event(*names):
    from livekit.agents.llm import FunctionCall, FunctionCallOutput
    from livekit.agents.voice.events import FunctionToolsExecutedEvent

    calls = [FunctionCall(call_id=f"c{i}", name=n, arguments="{}") for i, n in enumerate(names)]
    outs = [FunctionCallOutput(call_id=c.call_id, output="ok", is_error=False) for c in calls]
    return FunctionToolsExecutedEvent(function_calls=calls, function_call_outputs=outs)


def test_every_executed_tool_is_logged_by_name_on_the_realtime_engine(monkeypatch, caplog):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")

    async def build():
        return agent._build_session()

    session = asyncio.run(build())
    with caplog.at_level("INFO", logger="voice-agent"):
        session.emit("function_tools_executed", _tools_executed_event("end_call", "place_order"))

    lines = [r.message for r in caplog.records if "tools executed" in r.message]
    assert lines == ["tools executed: end_call, place_order"]


def test_every_executed_tool_is_logged_by_name_on_the_live_engine(monkeypatch, caplog):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def build():
        return agent._build_session(backend_instructions="backend prompt")

    session = asyncio.run(build())
    with caplog.at_level("INFO", logger="voice-agent"):
        session.emit("function_tools_executed", _tools_executed_event("end_call"))

    assert any(r.message == "tools executed: end_call" for r in caplog.records)


def test_the_live_engine_attaches_the_server_event_tracer_to_every_session(monkeypatch):
    # GPTLiveSession opens the websocket from its constructor, so the constructor is replaced
    # and only the wiring is asserted: the tracer must be registered on the raw-event stream.
    # Patched where session() looks it up: plugin 1.8.8 moved the engine into livekit.agents.
    session_owner = next(c for c in agent.GPTLiveModel.__mro__ if "session" in vars(c))
    gpt_live_module = sys.modules[session_owner.__module__]

    registered = []

    class FakeSession:
        def __init__(self, model):
            self.model = model

        def on(self, name, fn):
            registered.append((name, fn))

    monkeypatch.setattr(gpt_live_module, "GPTLiveSession", FakeSession)
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def build():
        return agent._build_session(backend_instructions="backend prompt")

    session = asyncio.run(build())
    live_session = session.llm._duplex_model.session()

    assert isinstance(live_session, FakeSession)
    assert ("openai_server_event_received", agent._trace_live_server_event) in registered


def test_the_live_tracer_logs_delegations_tool_calls_and_outcomes_and_nothing_else(caplog):
    events = [
        {"type": "session.started", "session": {"id": "sess_1"}},
        {"type": "session.output_audio.delta", "delta": "AAAA"},
        {"type": "session.output_transcript.delta", "delta": "hasta luego"},
        {"type": "session.delegation.created", "delegation": {"id": "dlg_1", "target": "responses"}},
        {"type": "response.event", "delegation_id": "dlg_1", "event": {"type": "response.created"}},
        {
            "type": "response.event",
            "delegation_id": "dlg_1",
            "event": {
                "type": "response.output_item.done",
                "item": {"type": "function_call", "name": "end_call", "call_id": "call_1",
                         "arguments": "{\"reason\": \"caller said goodbye\"}"},
            },
        },
        {
            "type": "response.event",
            "delegation_id": "dlg_1",
            "event": {"type": "response.output_item.done", "item": {"type": "message"}},
        },
        {"type": "response.event", "delegation_id": "dlg_1", "event": {"type": "response.completed"}},
        {"type": "response.event", "delegation_id": "dlg_2", "event": {"type": "response.failed"}},
        {"type": "error", "error": {"type": "invalid_request_error", "code": "bad", "message": "boom"}},
    ]

    with caplog.at_level("INFO", logger="voice-agent"):
        for e in events:
            agent._trace_live_server_event(e)

    messages = [(r.levelname, r.message) for r in caplog.records if r.name == "voice-agent"]
    assert messages == [
        # Proof the tracer is alive on this call: without it, "no delegation lines" is
        # indistinguishable from "the tracer never attached" — which is exactly the doubt the
        # 2026-09-16 15:11Z silent call left behind.
        ("INFO", "gpt-live: session sess_1 started"),
        ("INFO", "gpt-live: delegation dlg_1 created (target=responses)"),
        ("INFO", "gpt-live: delegation dlg_1 response.created"),
        ("INFO", "gpt-live: delegation dlg_1 backend called end_call"),
        ("INFO", "gpt-live: delegation dlg_1 response.completed"),
        ("WARNING", "gpt-live: delegation dlg_2 response.failed"),
        ("WARNING", "gpt-live: error invalid_request_error/bad: boom"),
    ]
    # transcripts and audio never reach the log
    assert not any("hasta luego" in m or "AAAA" in m for _, m in messages)


def test_the_live_tracer_survives_a_malformed_event(caplog):
    with caplog.at_level("INFO", logger="voice-agent"):
        agent._trace_live_server_event({"type": "response.event", "event": None})
        agent._trace_live_server_event({})
        agent._trace_live_server_event({"type": "session.delegation.created"})
    assert any("delegation ? created" in r.message for r in caplog.records)


# --- the call's OpenAI models run on the instance's own key (spec ai-allowance) -----------------


def test_realtime_engine_builds_its_model_on_the_environment_key(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")

    async def build():
        return agent._build_session()

    session = asyncio.run(build())

    assert session.llm._opts.api_key == os.environ["OPENAI_API_KEY"]


def test_live_engine_builds_its_model_and_tts_on_the_environment_key(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def build():
        return agent._build_session(backend_instructions="b")

    session = asyncio.run(build())

    assert session.llm._duplex_model._opts.api_key == os.environ["OPENAI_API_KEY"]
    assert session.tts._client.api_key == os.environ["OPENAI_API_KEY"]


def test_the_fallback_session_uses_the_environment_key_too(monkeypatch):
    monkeypatch.setattr(agent, "VOICE_ENGINE", "live")

    async def build():
        return agent._build_fallback_session()

    session = asyncio.run(build())

    assert session.tts._client.api_key == os.environ["OPENAI_API_KEY"]


def _whole_call(monkeypatch, *, fail_the_greeting: bool):
    """Runs one whole call; returns what the models were built with and what was posted back."""
    FakeAgentSession.reset()
    if fail_the_greeting:
        FakeAgentSession.scripted_failures.append("simulated OpenAI 429")
    participant = FakeParticipant({
        "sip.phoneNumber": "+34600000092",
        "sip.trunkPhoneNumber": "+34600000091",
        "sip.callID": "SCL_owner1",
    })
    ctx = FakeJobContext(participant)
    session_ctx = context.VoiceSession(
        bot_id="bot-1", conversation_id="conv-1", instructions="be nice",
        greeting_instruction="say hi", language="es", on_vacation=False,
        transfer_available=False, reminders_enabled=False, catalog=[],
    )
    monkeypatch.setattr(agent, "VOICE_ENGINE", "realtime")
    monkeypatch.setattr(context, "fetch_session", lambda *, called, caller: session_ctx)
    recorded: dict = {}
    monkeypatch.setattr(context, "record_call", lambda **kwargs: recorded.update(kwargs))
    built: list[dict] = []
    monkeypatch.setattr(agent, "AgentSession", FakeAgentSession)
    monkeypatch.setattr(agent, "Agent", lambda **kwargs: kwargs)
    monkeypatch.setattr(
        agent.openai.realtime, "RealtimeModel", lambda **kwargs: built.append(kwargs) or object()
    )

    asyncio.run(agent.entrypoint(ctx))
    asyncio.run(ctx.run_shutdown_callbacks())
    return built, recorded


def test_a_call_builds_its_models_with_no_explicit_key_and_reports_no_payer(monkeypatch):
    built, recorded = _whole_call(monkeypatch, fail_the_greeting=False)

    assert len(built) == 1
    assert "api_key" not in built[0]
    assert "paid_by" not in recorded


def test_a_call_that_fails_midway_builds_its_fallback_with_no_explicit_key_either(monkeypatch):
    built, recorded = _whole_call(monkeypatch, fail_the_greeting=True)

    # the call's own model and the fallback session's model
    assert len(built) == 2
    assert all("api_key" not in kwargs for kwargs in built)
    assert recorded["outcome"] == "FAILED"
