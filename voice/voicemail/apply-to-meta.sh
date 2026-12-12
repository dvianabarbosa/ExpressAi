#!/usr/bin/env bash
#
# Ops fallback: uploads a voicemail announcement to Meta and enables `calling.voicemail` on
# a WhatsApp business phone number.
#
# The platform does this by itself when a bot's voice calls are enabled
# (ProvisionVoicemailService — see the "Voicemail" pill in Settings → Automations → Voice calls). Reach for this script
# only when that path is FAILED for a reason a human has to read, or to apply a
# hand-generated recording such as voice/voicemail/announcement-es.ogg.
#
# Why voicemail matters: the call button is never disabled (owner's direction, 2026-08-06),
# so voicemail is the only thing between a downed agent and a silent ringing phone.
#
# Usage:
#   PHONE_NUMBER_ID=<meta phone number id> WABA_TOKEN=<system-user token> \
#     voice/voicemail/apply-to-meta.sh path/to/announcement.ogg
#
# Optional: TRIGGER_TIMEOUT_SECONDS (default 20), GRAPH_VERSION (default v23.0).
# The token is the platform system-user token (WABA_ACCESS_TOKEN on the app container);
# read it from the Lightsail deployment's environment — never from this repo.
#
# Nothing is written to disk except redacted settings snapshots in /tmp. Safe to re-run — it
# re-uploads the announcement and re-POSTs the same settings.
set -euo pipefail

usage() {
  cat >&2 <<'USAGE'
usage: PHONE_NUMBER_ID=<id> WABA_TOKEN=<token> apply-to-meta.sh ANNOUNCEMENT.ogg

  PHONE_NUMBER_ID   Meta phone number id of the bot's WhatsApp number (required)
  WABA_TOKEN        platform system-user access token (required)
  ANNOUNCEMENT.ogg  audio/ogg OPUS, under 60 s — generate-announcement.sh makes one

optional: TRIGGER_TIMEOUT_SECONDS (20), GRAPH_VERSION (v23.0)
USAGE
  exit 2
}

[ $# -eq 1 ] || usage
AUDIO="$1"
[ -n "${PHONE_NUMBER_ID:-}" ] || { echo "PHONE_NUMBER_ID is not set" >&2; usage; }
[ -n "${WABA_TOKEN:-}" ] || { echo "WABA_TOKEN is not set" >&2; usage; }
[ -f "$AUDIO" ] || { echo "missing $AUDIO — run generate-announcement.sh first" >&2; exit 1; }

GRAPH="https://graph.facebook.com/${GRAPH_VERSION:-v23.0}"
TRIGGER_TIMEOUT_SECONDS="${TRIGGER_TIMEOUT_SECONDS:-20}"

# --- 1. Snapshot the current settings BEFORE touching anything ---------------
# Deliberately without include_sip_credentials: the snapshot must be safe to paste.
echo "==> current settings (before)"
curl -s "$GRAPH/$PHONE_NUMBER_ID/settings" -H "Authorization: Bearer $WABA_TOKEN" \
  | tee /tmp/meta-settings-before.json | python3 -m json.tool

# --- 2. Upload the announcement ---------------------------------------------
# use_case is required: it exempts the file from the standard 30-day media TTL,
# so the announcement does not silently expire out from under the setting.
#
# UPPERCASE, despite Meta documenting `use_case=call_voicemail_announcement`.
# The lowercase form is rejected with "Failed to parse the request body
# parameters" (code 100) — and so is a garbage value, which is what proves the
# parameter is really validated rather than ignored (probed 2026-08-06). Do not
# add a separate `type=audio/ogg` field: that reproduces the same error.
echo "==> uploading announcement"
UPLOAD=$(curl -s -X POST "$GRAPH/$PHONE_NUMBER_ID/media" \
  -H "Authorization: Bearer $WABA_TOKEN" \
  -F "file=@$AUDIO;type=audio/ogg" \
  -F "messaging_product=whatsapp" \
  -F "use_case=CALL_VOICEMAIL_ANNOUNCEMENT")
echo "$UPLOAD" | python3 -m json.tool

MEDIA_ID=$(printf '%s' "$UPLOAD" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("id",""))')
[ -n "$MEDIA_ID" ] || { echo "upload returned no media id — stopping" >&2; exit 1; }
echo "==> media id: $MEDIA_ID"

# --- 3. Enable voicemail -----------------------------------------------------
# Only the voicemail field is sent. Meta merges per top-level calling field, so
# status / sip / call_hours / audio are left as they are — step 4 proves it.
cat > /tmp/meta-voicemail.json <<EOF
{
  "calling": {
    "voicemail": {
      "status": "ENABLED",
      "triggers": ["REJECT", "TIMEOUT"],
      "audio": {
        "default": {
          "announcement_media_id": $MEDIA_ID,
          "timeout_seconds": $TRIGGER_TIMEOUT_SECONDS
        }
      }
    }
  }
}
EOF

echo "==> POST settings"
curl -s -X POST "$GRAPH/$PHONE_NUMBER_ID/settings" \
  -H "Authorization: Bearer $WABA_TOKEN" \
  -H "Content-Type: application/json" \
  -d @/tmp/meta-voicemail.json | python3 -m json.tool

# --- 4. Verify, and prove nothing else moved --------------------------------
echo "==> current settings (after)"
curl -s "$GRAPH/$PHONE_NUMBER_ID/settings" -H "Authorization: Bearer $WABA_TOKEN" \
  | tee /tmp/meta-settings-after.json | python3 -m json.tool

echo "==> diff (only calling.voicemail should have changed)"
diff <(python3 -m json.tool /tmp/meta-settings-before.json) \
     <(python3 -m json.tool /tmp/meta-settings-after.json) || true
