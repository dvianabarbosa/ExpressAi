# ExpressAi voice agent

License: AGPL-3.0-only (see `LICENSE` at the repository root).

Production LiveKit agent that answers inbound WhatsApp calls. It holds **no business
logic** — the bot's personality, menu, hours, vacation notice, transfer window and the
AI-disclosure preamble all come from the ExpressAi backend
(`GET /api/internal/voice/session`). The only text hardcoded here is `FALLBACK_LINE` in
`agent.py`, spoken only when the backend cannot be reached at all.

Replaces the throwaway spike at `spikes/voice-phase0/` (deleted once this shipped). See
`docs/self-hosting/voice.md` for the hard-won LiveKit ⇄ Meta
SIP configuration this agent runs behind (SDES key exchange, PCMA/PCMU codecs, no trunk
auth, `SIP_MEDIA_ENCRYPT_ALLOW`) — `inbound-trunk.json` in this directory is the trunk
config that produced a working call.

## Files

- `agent.py` — the LiveKit job entrypoint: waits for the SIP participant, resolves
  caller/called numbers from its attributes, fetches session context, runs the
  conversation, posts the call record on shutdown, offers a `request_human_handoff`
  tool when no PSTN transfer is available, and an `end_call` tool that drops the SIP leg once
  the agent has finished its goodbye and the caller is quiet (`VOICE_HANGUP_IDLE_SECONDS` of
  idle, default 1.5; forced after `VOICE_HANGUP_MAX_SECONDS`, default 10; abandoned if the
  caller interrupts the goodbye).
- `context.py` — the only code that talks to the ExpressAi backend: one function per
  endpoint (`fetch_session`, `record_call`, `request_handoff`), each raising
  `BackendError` on any non-2xx response or network failure. `agent.py` decides the
  fallback; this module never guesses at content.
- `requirements.txt` — `livekit-agents[openai]~=1.8.1` (i.e. `>=1.8.1,<1.9`: `GPTLiveModel`
  needs 1.8, and the old `>=1.2` floor let the cloud image drift), `python-dotenv`, `httpx`.
- `inbound-trunk.json` — the LiveKit SIP inbound trunk config that worked in the Phase 0
  spike (kept for reference/recreation, not applied automatically).

## Environment

Copy the values below into a local `.env` (gitignored — never commit it):

```
LIVEKIT_URL=wss://<project>.livekit.cloud
LIVEKIT_API_KEY=...
LIVEKIT_API_SECRET=...
OPENAI_API_KEY=...
EXPRESSAI_BACKEND_URL=http://localhost:8080      # or the deployed backend URL
EXPRESSAI_INTERNAL_TOKEN=...                      # must match the backend's
                                                   # expressai.backend.internal-token
                                                   # (env var EXPRESSAI_BACKEND_INTERNAL_TOKEN)
```

Optional:

- `VOICE_ENGINE` — `live` (default, full-duplex GPT-Live), `realtime` (classic Realtime API on
  `gpt-realtime`) or `elevenlabs` (the realtime model answering in text, spoken by an ElevenLabs
  voice). Rollback is `VOICE_ENGINE=realtime`; an unset secret means GPT-Live, so
  `lk agent update-secrets --overwrite` without it cannot silently switch engines.
- `elevenlabs` needs `ELEVEN_API_KEY` and `VOICE_ELEVENLABS_VOICE_ID` (a voice id from the
  ElevenLabs library); `VOICE_ELEVENLABS_MODEL` defaults to `eleven_flash_v2_5`, the low-latency
  model. Without the key or the voice id the call runs on the plain realtime voice, with a
  warning in the log. If ElevenLabs refuses during a call (monthly characters used, outage), the
  OpenAI TTS voice (`VOICE_TTS_*`) reads the rest of the call. Use it when the OpenAI voices do
  not sound local enough: they are the same voices in every language.
- `VOICE_REALTIME_VOICE` (default `marin`), `VOICE_REALTIME_MODEL` (default `gpt-realtime`).
- `VOICE_LIVE_MODEL` (default `gpt-live-1`), `VOICE_LIVE_BACKEND_MODEL` (default
  `gpt-5.6-luna`, the Responses model every tool call is delegated to),
  `VOICE_LIVE_BACKEND_REASONING` (default `low`).
- `VOICE_HANGUP_IDLE_SECONDS` (default `1.5`) / `VOICE_HANGUP_MAX_SECONDS` (default `10`): how
  long the line must be idle after `end_call` before the agent hangs up, and the cap after
  which it hangs up regardless.
- `VOICE_TTS_MODEL` / `VOICE_TTS_VOICE` (defaults `gpt-4o-mini-tts` / `coral`): the TTS
  attached in `live` mode so the fallback line can be spoken with `say()`. The voice must be one
  the TTS endpoint accepts (`marin` is Realtime-only); a bad voice only fails at first synthesis,
  i.e. inside the fallback. In `live` mode the fallback session is TTS-only (no model).

Under `live` the VAD / noise-reduction / interruption tuning in `agent.py` does not apply: the
model owns turn-taking. The backend must serve `voiceInstructions` + `backendInstructions` on
`/session`; a
backend without them makes the live engine speak the fallback line and hang up.

## Run locally

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python agent.py dev
```

Requires a running ExpressAi backend reachable at `EXPRESSAI_BACKEND_URL`, and a bot in
that backend with the `VOICE_CALLS` capability and a `whatsapp_number` matching the
number being dialled. A real call additionally requires the LiveKit SIP trunk + dispatch
rule + Meta WhatsApp Calling configuration described in the Phase 0 findings doc — those
live objects are provisioned outside this repo (LiveKit Cloud project / Meta Business
Manager), not by anything in `voice/`.

**First real call**: `_wait_for_sip_participant` logs the full SIP participant attribute
dict (`sip participant joined identity=... attributes=...`) on every call. The attribute
names this agent reads for caller/called/call-id (`CALLER_ATTR_CANDIDATES` /
`CALLED_ATTR_CANDIDATES` / `CALL_ID_ATTR_CANDIDATES` in `agent.py`) were not verified
against a live call as of writing — confirm or correct them from that log line.

## Tests

Unit tests for the pure logic (SIP attribute extraction/digit parsing in `agent.py`; the
exactly-one-of validation and retry-with-backoff in `context.py`'s `record_call`) — no
LiveKit runtime and no real network calls involved:

```bash
.venv/bin/pip install -r requirements-dev.txt
.venv/bin/pytest test_agent.py test_context.py -v
```

## Deploy to LiveKit Cloud

```bash
cd voice
lk agent create
lk agent deploy
```

Set `EXPRESSAI_BACKEND_URL`, `EXPRESSAI_INTERNAL_TOKEN` and `OPENAI_API_KEY` as agent
secrets (`lk agent secrets set` or via the LiveKit Cloud dashboard) — do not bake them
into the deployed image. Confirm with `lk agent list` that it's running, then place a
call with your laptop worker stopped to prove the hosted agent (not your machine)
answered it.

## What the agent will never say on its own

Menu items, prices, opening hours, the greeting text, the vacation notice, and any policy
about what the bot may promise are never hardcoded here — all of it is assembled
server-side from `bots.personality` plus live business context (see
`BuildVoiceSessionContextUseCase` in the backend). This file's only fixed line is the
fallback spoken when `/session` itself is unreachable.
