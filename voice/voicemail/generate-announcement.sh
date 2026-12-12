#!/usr/bin/env bash
#
# Generates a Meta voicemail announcement for a bot, by hand.
#
# The platform generates the same announcement itself when a bot's voice calls are enabled
# (OpenAiSpeechSynthesisGateway, wording in VoicemailAnnouncement.java). This script is the ops
# fallback and MUST say the same thing: the two templates below mirror the Java ones.
#
# Meta requires audio/ogg with the OPUS codec, under 60 seconds. OpenAI's speech endpoint
# emits exactly that with response_format=opus, so no ffmpeg is needed. The voice matches the
# live agent's realtime voice (VOICE_REALTIME_VOICE, "marin") so the recording and the agent
# sound like the same person.
#
# Usage (OPENAI_API_KEY must be set; voice/.env has it):
#   set -a && . voice/.env && set +a && \
#     voice/voicemail/generate-announcement.sh "Cocina Ejemplo" "Ana" voice/voicemail/announcement-es.ogg
#   ... "Bay Physio" "Ana" /tmp/bayphysio-en.ogg en
#
# Uploading to Meta is a separate step — apply-to-meta.sh, or the platform's Re-apply button.
set -euo pipefail

usage() {
  cat >&2 <<'USAGE'
usage: generate-announcement.sh BUSINESS_NAME ASSISTANT_NAME OUT.ogg [LANG]

  BUSINESS_NAME   what the caller "has llamado a"
  ASSISTANT_NAME  the greeting name (the bot's voice greetingName, or the bot name)
  OUT.ogg         where to write the Ogg/OPUS file
  LANG            es (default) or en

env: OPENAI_API_KEY (required), TTS_VOICE (default marin)
USAGE
  exit 2
}

[ $# -ge 3 ] && [ $# -le 4 ] || usage
BUSINESS="$1"
NAME="$2"
OUT="$3"
LANG_CODE="${4:-es}"
VOICE="${TTS_VOICE:-marin}"
[ -n "${OPENAI_API_KEY:-}" ] || { echo "OPENAI_API_KEY is not set" >&2; usage; }
mkdir -p "$(dirname "$OUT")" || { echo "cannot create $(dirname "$OUT")" >&2; exit 1; }

BODY=$(BUSINESS="$BUSINESS" NAME="$NAME" LANG_CODE="$LANG_CODE" VOICE="$VOICE" python3 - <<'PY'
import json, os
business, name, lang, voice = os.environ["BUSINESS"], os.environ["NAME"], os.environ["LANG_CODE"], os.environ["VOICE"]
if lang == "en":
    text = (
        f"Hi, you've reached {business}. I'm {name}, the virtual assistant, and I can't take "
        "your call right now. Leave a message and I'll get back to you on WhatsApp as soon as "
        "possible. If you prefer, just text me here and I'll answer straight away. Thanks!"
    )
    instructions = (
        "Speak clear, natural English. Warm, friendly and professional. Calm, unhurried pace, "
        "never like a commercial voice-over."
    )
else:
    text = (
        f"Hola, has llamado a {business}. Soy {name}, tu asistente virtual, y ahora mismo no "
        "puedo atenderte. Deja tu mensaje y te respondo por WhatsApp lo antes posible. Si lo "
        "prefieres, escríbeme por aquí y te contesto al momento. ¡Gracias!"
    )
    instructions = (
        "Habla en español de España, con acento peninsular neutro. Tono cálido, cercano y "
        "profesional. Ritmo tranquilo y claro, sin prisa y sin sonar a locución comercial."
    )
print(json.dumps({
    "model": "gpt-4o-mini-tts",
    "voice": voice,
    "input": text,
    "instructions": instructions,
    "response_format": "opus",
}, ensure_ascii=False))
PY
)

code=$(curl -s -o "$OUT" -w '%{http_code}' https://api.openai.com/v1/audio/speech \
  -H "Authorization: Bearer $OPENAI_API_KEY" \
  -H "Content-Type: application/json" \
  -d "$BODY")

if [ "$code" != "200" ]; then
  echo "OpenAI returned HTTP $code:" >&2
  head -c 500 "$OUT" >&2
  exit 1
fi

# Duration from the last Ogg page's granule position (Opus granules are 48 kHz).
python3 - "$OUT" <<'PY'
import struct, sys
d = open(sys.argv[1], 'rb').read()
gp = struct.unpack('<q', d[d.rfind(b'OggS') + 6:d.rfind(b'OggS') + 14])[0]
dur = gp / 48000
print(f"{sys.argv[1]}: {len(d)} bytes, {dur:.1f}s (Meta limit: 60s)")
assert dur < 60, "announcement exceeds Meta's 60-second limit"
PY
