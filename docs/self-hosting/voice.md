# Voice calls

An owner's WhatsApp number can answer **inbound calls with an AI agent**. The call path is:

```
caller's WhatsApp ──► Meta (WhatsApp Business Calling) ──SIP/TLS──► LiveKit SIP ──► a LiveKit room
                                                                                   │
                                          the voice agent (voice/) joins the room ◄┘
                                                    │ asks for the bot's personality, menu, hours...
                                                    ▼
                                              ExpressAi backend
```

You need three things that are not part of this repository's containers: the Meta app and a
WhatsApp number with calling enabled ([`meta-app.md`](meta-app.md)), a **LiveKit** project with
SIP telephony (LiveKit Cloud or your own), and an **OpenAI** key for the agent. Everything below was
found by getting a real call through; the failure signatures at the end are the quickest way to
find which step is missing.

The agent holds no business logic: the bot's personality, hours and the spoken AI disclosure all
come from the backend. Callers are always told they are talking to an AI.

Voice cost depends on the engine, the call length and your provider prices. It has not been
measured for this release, so `SPEND_VOICE_USD_PER_MINUTE` is only a placeholder estimate: measure
your own provider bills before you rely on it for the spend cap.

## 1. LiveKit: an inbound SIP trunk and a dispatch rule

Create a LiveKit project and enable SIP. Write down its **SIP host** (for example
`abc123.sip.livekit.cloud`): it goes in `VOICE_SIP_HOSTNAME`. Using the `lk` CLI:

**Inbound trunk.** The settings that work with Meta are in [`voice/inbound-trunk.json`](../../voice/inbound-trunk.json):

```sh
lk sip inbound create voice/inbound-trunk.json
```

- `allowed_addresses` is `["0.0.0.0/0"]`: Meta's SIP addresses are not published as a fixed list.
- `media_encryption` is `SIP_MEDIA_ENCRYPT_ALLOW`. Do not use `REQUIRE`.
- **Do not set digest authentication** (username and password) on the trunk. Meta's SIP
  invitation then fails with "invalid credentials were provided".

**Dispatch rule.** Without one, LiveKit answers the call but creates no room and the agent never
joins. The rule has to be **Individual**, one room per caller:

```sh
lk sip dispatch create --name wa-per-call --trunks <TRUNK_ID> --caller "wa-call-"
```

A *Direct* rule that points every call at one fixed room looks fine in a first test and then
silently stops answering once that room lingers.

## 2. The voice agent

The agent is the Python program in [`voice/`](../../voice/). Run it in one of two ways.

**With the compose stack**, put its settings in `voice.env` next to `docker-compose.yml`:

```sh
LIVEKIT_URL=wss://<project>.livekit.cloud
LIVEKIT_API_KEY=...
LIVEKIT_API_SECRET=...
OPENAI_API_KEY=...
```

```sh
docker compose --profile voice up -d --build
```

Compose already supplies `EXPRESSAI_BACKEND_URL` and passes the backend's internal token to the
agent as `EXPRESSAI_INTERNAL_TOKEN`.

**On LiveKit Cloud**, deploy the same code with `cd voice && lk agent deploy`, setting the same
variables plus `EXPRESSAI_BACKEND_URL` (a URL the agent can reach) and `EXPRESSAI_INTERNAL_TOKEN`
(equal to the backend's `EXPRESSAI_BACKEND_INTERNAL_TOKEN`).

Optional tuning (`VOICE_ENGINE`, `VOICE_REALTIME_VOICE`, `VOICE_HANGUP_*`, `VOICE_TTS_*`,
`VOICE_LIVE_*`, `VOICE_ELEVENLABS_*` for a native-speaker ElevenLabs voice) is described in [`voice/README.md`](../../voice/README.md). Two of the agent's
Python dependencies are not open source; see [`../licenses/README.md`](../licenses/README.md).

## 3. The backend

In `backend.env`:

```sh
VOICE_SIP_HOSTNAME=abc123.sip.livekit.cloud   # your LiveKit SIP host
# VOICE_SIP_PORT=5061
OPENAI_API_KEY=...                            # also used for the voicemail announcement
```

With `VOICE_SIP_HOSTNAME` empty the feature is off. There is **no default**: the backend never
points at anyone's LiveKit project but yours. Then `docker compose up -d`.

## 4. Meta: turn calling on for the number

Calling is a setting of the WhatsApp **phone number**. Call the Graph API with the system-user
token (`WABA_ACCESS_TOKEN`). Replace the placeholders:

```sh
curl -sS -X POST "https://graph.facebook.com/v23.0/<PHONE_NUMBER_ID>/settings" \
  -H "Authorization: Bearer $WABA_ACCESS_TOKEN" -H "Content-Type: application/json" \
  -d '{
    "calling": {
      "status": "ENABLED",
      "call_icon_visibility": "DEFAULT",
      "srtp_key_exchange_protocol": "SDES",
      "audio": { "additional_codecs": ["PCMA", "PCMU"] },
      "sip": { "status": "ENABLED", "servers": [ { "hostname": "abc123.sip.livekit.cloud", "port": "5061" } ] },
      "call_hours": {
        "status": "ENABLED",
        "timezone_id": "Europe/Madrid",
        "weekly_operating_hours": [
          { "day_of_week": "MONDAY",    "open_time": "0000", "close_time": "2359" },
          { "day_of_week": "TUESDAY",   "open_time": "0000", "close_time": "2359" },
          { "day_of_week": "WEDNESDAY", "open_time": "0000", "close_time": "2359" },
          { "day_of_week": "THURSDAY",  "open_time": "0000", "close_time": "2359" },
          { "day_of_week": "FRIDAY",    "open_time": "0000", "close_time": "2359" },
          { "day_of_week": "SATURDAY",  "open_time": "0000", "close_time": "2359" },
          { "day_of_week": "SUNDAY",    "open_time": "0000", "close_time": "2359" }
        ]
      }
    }
  }'
```

The settings that matter, and why:

- **`srtp_key_exchange_protocol: SDES`.** Meta defaults to DTLS; LiveKit's SIP speaks SDES.
- **`audio.additional_codecs: ["PCMA", "PCMU"]`.** Without them the call fails with "common audio
  codec not found".
- **`sip.servers`** is your LiveKit SIP host, port `5061` (TLS).
- **`call_hours`: keep the line always open.** `call_hours.status: DISABLED` means *no calls are
  accepted at all*, whatever Meta's console advice suggests. Open all seven days, `0000` to
  `2359`, with your time zone. Let the bot's own hours and vacation notice (which come from the
  backend) decide what the agent says, not Meta.
- Meta merges updates per top-level `calling` field, so send the whole block when you change it.

Check it with `GET /<PHONE_NUMBER_ID>/settings`. **Never add `include_sip_credentials=true` to
that request and paste the output anywhere**: it returns a live SIP password.

**Emergency stop**, which stops calls being accepted on the number:

```sh
curl -sS -X POST "https://graph.facebook.com/v23.0/<PHONE_NUMBER_ID>/settings" \
  -H "Authorization: Bearer $WABA_ACCESS_TOKEN" -H "Content-Type: application/json" \
  -d '{"calling":{"status":"DISABLED"}}'
```

Meta sets its own eligibility requirements for Business Calling on a number. Check Meta's current
documentation for them.

## 5. Turn it on for a bot

Every bot can use the feature; nothing answers a call until the owner turns it on. As the owner,
open **Settings → Automations → Voice calls** for the bot and enable it. Calls need a plan other than
FREE (or a sponsored account) and an `OPENAI_API_KEY` on the instance: every call runs on your key,
never on one the owner supplies. The account's monthly AI allowance (`SPEND_CAP_<PLAN>_USD`) still
applies, and once it is used the agent answers with its fallback line.

### Voicemail

Voicemail is the safety net for a downed agent: with the line always open, it is the only thing
between a failure and a phone that rings silently. When the owner saves the voice-call settings,
the platform generates the announcement (OpenAI text-to-speech, `gpt-4o-mini-tts`, voice `marin`,
configurable with `VOICEMAIL_TTS_*`), uploads it to Meta and enables voicemail. The settings page
shows a status of PENDING, READY or FAILED, has a re-apply action, and a one-minute background
task resubmits a failed one. A caller's recording arrives as an ordinary inbound audio message in
the WhatsApp conversation and is transcribed and answered by the text bot.

If you have to do it by hand, the shape Meta stores is nested under `calling.voicemail`:

```json
{ "calling": { "voicemail": {
    "status": "ENABLED",
    "triggers": ["REJECT", "TIMEOUT"],
    "audio": { "default": { "announcement_media_id": "<MEDIA_ID>", "timeout_seconds": 20 } } } } }
```

- `timeout_seconds` (0 to 30) is required for the `TIMEOUT` trigger: leaving it out silently
  disables that trigger.
- The announcement must be **`audio/ogg` with the OPUS codec, under 60 seconds**.
- Upload it with `POST /<PHONE_NUMBER_ID>/media` as `multipart/form-data` with the file and the
  form field **`use_case=CALL_VOICEMAIL_ANNOUNCEMENT`, in upper case** (Meta's reference shows
  lower case, which fails with code 100). Sending `use_case` as a query parameter is silently
  ignored and the media then expires after 30 days. Do not add a separate `type=audio/ogg` form
  field next to `file=@...;type=audio/ogg`.
- [`voice/voicemail/generate-announcement.sh`](../../voice/voicemail/generate-announcement.sh) and
  [`apply-to-meta.sh`](../../voice/voicemail/apply-to-meta.sh) do both steps from a shell.

Stopping the agent does **not** trigger voicemail, because LiveKit answers the SIP invitation
anyway. To test voicemail, point the dispatch rule at a trunk that does not exist for one call.

## 6. Verify with a real call

Call the number from another phone. You should hear the AI disclosure first, then the bot. Then
check:

- a `voice_calls` row exists for the call (`docker compose exec db psql -U expressai -d expressai
  -c "select * from voice_calls order by 1 desc limit 3;"`),
- a bubble for the call appears in the contact's WhatsApp conversation in the dashboard,
- asking for a person triggers the handoff.

## When it fails

Read the **Telephony** panel of your LiveKit project first: it shows the per-call error.

| Symptom | Cause |
| --- | --- |
| Meta error `138018` / subcode `2593151` when calling | neither the calls webhook nor SIP is configured on the number (step 4) |
| "invalid credentials were provided" | the trunk has digest authentication set; remove it |
| "common audio codec not found" | `PCMA` and `PCMU` are missing from `additional_codecs` |
| the call connects but no room appears, the agent never joins | no dispatch rule, or it does not match the trunk |
| the call is answered once, then never again | the dispatch rule is *Direct* instead of *Individual* |
| calls are not accepted at all | `calling.status` or `call_hours.status` is `DISABLED` |
| the agent joins but says the fallback line and hangs up | it cannot reach the backend or the token does not match |
