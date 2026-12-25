#!/usr/bin/env bash
# Create .env from .env.example with the five required secrets filled in.
# Never touches an existing .env: losing EXPRESSAI_SECRET_KEY makes stored secrets unreadable.
#
#   scripts/init-env.sh
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [ -e .env ] || [ -L .env ]; then
  echo ".env already exists; leaving it as it is." >&2
  exit 1
fi
command -v openssl >/dev/null || { echo "openssl not found; install it first." >&2; exit 2; }

umask 077
tmp="$(mktemp .env.XXXXXX)"
trap 'rm -f "$tmp"' EXIT

while IFS= read -r line || [ -n "$line" ]; do
  case "$line" in
    POSTGRES_PASSWORD= | EXPRESSAI_BACKEND_INTERNAL_TOKEN= | NEXTAUTH_SECRET= | IG_RENDER_SECRET=)
      value="$(openssl rand -hex 32)"
      printf '%s%s\n' "$line" "$value" ;;
    EXPRESSAI_SECRET_KEY=)
      value="$(openssl rand -base64 32)"
      printf '%s%s\n' "$line" "$value" ;;
    *) printf '%s\n' "$line" ;;
  esac
done < .env.example > "$tmp"

mv "$tmp" .env
trap - EXIT
echo "Wrote .env with new secrets. Back up EXPRESSAI_SECRET_KEY."
