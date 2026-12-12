#!/usr/bin/env python3
"""
Generates the landing page's playable "real AI call" demo, one MP3 per locale.

Same discipline as voice/voicemail/generate-announcement.sh: the audio is a build
product of this script, not a hand-made file nobody can reproduce in a year. The
agent's turns use `marin` — the same VOICE_REALTIME_VOICE the live agent uses
(voice/agent.py) — so what a visitor hears on the landing page is what will answer
their number.

Each turn is synthesised separately so the two speakers are distinct voices and so
we know exactly where every line starts; those offsets become the transcript cue
times in frontend/app/page.tsx and are written to cues.json.

Usage (OPENAI_API_KEY lives in voice/.env), requires ffmpeg on PATH:
    set -a && . voice/.env && set +a && voice/landing-demo/generate-call-demo.py
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
PUBLIC_AUDIO = HERE.parent.parent / "frontend" / "public" / "audio"

# The agent voice must stay in sync with VOICE_REALTIME_VOICE in voice/agent.py.
AGENT_VOICE = os.environ.get("VOICE_REALTIME_VOICE", "marin")
# A clearly different speaker for the customer, so nobody mistakes this for one voice
# talking to itself.
CALLER_VOICE = "ash"

MODEL = "gpt-4o-mini-tts"
GAP_SECONDS = 0.35

# `spoken` is what TTS is fed; `text` is what the transcript shows. They differ only
# where speech and typography disagree (money, digits).
SCRIPT = {
    "es": {
        "accent": (
            "Español de España, acento peninsular neutro. Es una llamada de teléfono "
            "real a un restaurante, no una locución publicitaria."
        ),
        "caller_style": (
            "Cliente de la calle, tono informal y algo apresurado, como quien llama "
            "de camino a casa."
        ),
        "agent_style": (
            "Asistente del restaurante: cálida, cercana y eficiente, ritmo tranquilo "
            "y claro."
        ),
        "lines": [
            ("caller", "Hola, buenas. ¿Todavía estáis abiertos?", None),
            ("agent", "Sí, hasta las once y media. ¿Lo quieres para recoger o a domicilio?", None),
            ("caller", "Para recoger. Dos rolls de salmón y una sopa de miso.", None),
            (
                "agent",
                "Perfecto: dos rolls de salmón y una sopa de miso, dieciocho con cincuenta. "
                "Te mando el enlace de pago por WhatsApp y lo tienes listo en veinte minutos.",
                "Perfecto: dos rolls de salmón y una sopa de miso, 18,50 €. "
                "Te mando el enlace de pago por WhatsApp y lo tienes listo en veinte minutos.",
            ),
        ],
    },
    "en": {
        "accent": (
            "Neutral European English. This is a real phone call to a restaurant, not "
            "an advertisement voice-over."
        ),
        "caller_style": (
            "An ordinary customer, informal and slightly rushed, calling on the way home."
        ),
        "agent_style": (
            "The restaurant's assistant: warm, close and efficient, calm and clear."
        ),
        "lines": [
            ("caller", "Hi there — are you still open?", None),
            ("agent", "Yes, until half past eleven. Would you like that for pickup or delivery?", None),
            ("caller", "Pickup. Two salmon rolls and a miso soup.", None),
            (
                "agent",
                "Perfect — two salmon rolls and a miso soup, eighteen fifty. I'm sending the "
                "payment link to your WhatsApp, and it'll be ready in twenty minutes.",
                "Perfect — two salmon rolls and a miso soup, €18.50. I'm sending the "
                "payment link to your WhatsApp, and it'll be ready in twenty minutes.",
            ),
        ],
    },
    "va": {
        "accent": (
            "Valencià, pronunciació valenciana general. És una trucada de telèfon real "
            "a un restaurant, no una locució publicitària."
        ),
        "caller_style": (
            "Client del carrer, to informal i una mica apressat, com qui truca de camí a casa."
        ),
        "agent_style": (
            "Assistent del restaurant: càlida, pròxima i eficient, ritme tranquil i clar."
        ),
        "lines": [
            ("caller", "Hola, bones. Encara esteu oberts?", None),
            ("agent", "Sí, fins a les onze i mitja. El vols per a recollir o a domicili?", None),
            ("caller", "Per a recollir. Dos rolls de salmó i una sopa de miso.", None),
            (
                "agent",
                "Perfecte: dos rolls de salmó i una sopa de miso, díhuit amb cinquanta. "
                "T'envie l'enllaç de pagament per WhatsApp i el tens llest en vint minuts.",
                "Perfecte: dos rolls de salmó i una sopa de miso, 18,50 €. "
                "T'envie l'enllaç de pagament per WhatsApp i el tens llest en vint minuts.",
            ),
        ],
    },
}


def synthesize(text, voice, instructions, out_path):
    """One turn -> one 24 kHz mono WAV. WAV (not MP3) so durations are exact."""
    body = json.dumps(
        {
            "model": MODEL,
            "voice": voice,
            "input": text,
            "instructions": instructions,
            "response_format": "wav",
        },
        ensure_ascii=False,
    ).encode("utf-8")
    req = urllib.request.Request(
        "https://api.openai.com/v1/audio/speech",
        data=body,
        headers={
            "Authorization": f"Bearer {os.environ['OPENAI_API_KEY']}",
            "Content-Type": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req) as resp:
            out_path.write_bytes(resp.read())
    except urllib.error.HTTPError as e:
        sys.exit(f"OpenAI returned HTTP {e.code}: {e.read()[:500].decode('utf-8', 'replace')}")


def wav_duration(path):
    # OpenAI's TTS endpoint streams the WAV response, so it writes a placeholder
    # (0xFFFFFFFF) in the RIFF/data chunk-size fields instead of the real byte
    # count — the wave module's getnframes() then reports a nonsense frame
    # count. We can't trust a fixed header offset either: a future response
    # could legally insert a `fact` or `LIST` chunk before `data`. So walk the
    # actual RIFF chunk list to find where `data` really starts, and compute
    # duration from the bytes remaining in the file from there (verified
    # against ffprobe on a sample turn), not from the chunk's declared size.
    raw = path.read_bytes()
    if raw[0:4] != b"RIFF" or raw[8:12] != b"WAVE":
        raise ValueError(f"{path}: not a RIFF/WAVE file")

    fmt = None
    data_offset = None
    pos = 12
    while pos + 8 <= len(raw):
        chunk_id = raw[pos : pos + 4]
        declared_size = int.from_bytes(raw[pos + 4 : pos + 8], "little")
        body_start = pos + 8
        if chunk_id == b"fmt ":
            fmt = raw[body_start : body_start + 16]
        elif chunk_id == b"data":
            # This is the chunk whose declared size may be the streaming
            # placeholder — stop walking and use the real remaining bytes.
            data_offset = body_start
            break
        pos = body_start + declared_size + (declared_size & 1)  # chunks are word-aligned

    if fmt is None:
        raise ValueError(f"{path}: no 'fmt ' chunk found in WAV")
    if data_offset is None:
        raise ValueError(f"{path}: no 'data' chunk found in WAV")

    audio_format = int.from_bytes(fmt[0:2], "little")
    channels = int.from_bytes(fmt[2:4], "little")
    framerate = int.from_bytes(fmt[4:8], "little")
    bits_per_sample = int.from_bytes(fmt[14:16], "little")
    if (audio_format, channels, framerate, bits_per_sample) != (1, 1, 24000, 16):
        raise ValueError(
            f"{path}: expected 24 kHz mono 16-bit PCM (format=1,channels=1,"
            f"rate=24000,bits=16), got format={audio_format} channels={channels} "
            f"rate={framerate} bits={bits_per_sample}"
        )

    sample_width = bits_per_sample // 8
    data_bytes = len(raw) - data_offset
    return data_bytes / (channels * sample_width * framerate)


def build_locale(locale, spec, workdir):
    parts, cues, offset = [], [], 0.0
    silence = workdir / "gap.wav"
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi",
         "-i", "anullsrc=r=24000:cl=mono", "-t", str(GAP_SECONDS),
         "-c:a", "pcm_s16le", str(silence)],
        check=True,
    )

    for i, (who, spoken, display) in enumerate(spec["lines"]):
        turn = workdir / f"{locale}-{i}.wav"
        synthesize(
            spoken,
            AGENT_VOICE if who == "agent" else CALLER_VOICE,
            f"{spec['accent']} {spec['agent_style'] if who == 'agent' else spec['caller_style']}",
            turn,
        )
        cues.append({"from": who, "at": round(offset, 2), "text": display or spoken})
        offset += wav_duration(turn)
        parts.append(turn)
        if i < len(spec["lines"]) - 1:
            parts.append(silence)
            offset += GAP_SECONDS

    listing = workdir / f"{locale}.txt"
    listing.write_text("".join(f"file '{p}'\n" for p in parts))

    PUBLIC_AUDIO.mkdir(parents=True, exist_ok=True)
    out = PUBLIC_AUDIO / f"voice-demo-{locale}.mp3"
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0",
         "-i", str(listing),
         # A mild band-pass reads as a phone line without the tinny 300–3400 Hz
         # sound that would undersell how good the agent actually is.
         "-af", "highpass=f=250,lowpass=f=4500,loudnorm=I=-16:TP=-1.5:LRA=11",
         "-ac", "1", "-c:a", "libmp3lame", "-b:a", "48k", str(out)],
        check=True,
    )

    duration = round(offset, 2)
    assert out.stat().st_size > 10_000, f"{out} is suspiciously small"
    assert duration < 30, f"{locale} clip is {duration}s — too long for a landing page"
    print(f"{out.name}: {out.stat().st_size // 1024} KB, {duration}s")
    for c in cues:
        print(f"    {c['at']:6.2f}s  {c['from']:<6} {c['text'][:60]}")
    return {"durationSeconds": duration, "lines": cues}


def main():
    if not os.environ.get("OPENAI_API_KEY"):
        sys.exit("OPENAI_API_KEY is not set — run: set -a && . voice/.env && set +a")
    cues = {}
    with tempfile.TemporaryDirectory() as tmp:
        for locale, spec in SCRIPT.items():
            cues[locale] = build_locale(locale, spec, pathlib.Path(tmp))
    (HERE / "cues.json").write_text(json.dumps(cues, ensure_ascii=False, indent=2) + "\n")
    print(f"\nWrote {HERE / 'cues.json'} — paste these into frontend/app/page.tsx")


if __name__ == "__main__":
    main()
