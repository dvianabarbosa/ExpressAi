#!/usr/bin/env bash
# Publish gate: credential scan (gitleaks) plus the hashed denylist.
#
#   scripts/publish-gate.sh --all-files        every tracked and untracked, non-ignored file
#   scripts/publish-gate.sh --diff RANGE       only what a git range adds, e.g. origin/main...HEAD
#
# Exits non-zero on any hit. Matched values are never printed, only file:line.
# Requires: git, python3, gitleaks (https://github.com/gitleaks/gitleaks), rsync (--all-files).
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

usage() {
  echo "usage: $0 --all-files | --diff RANGE" >&2
  exit 2
}

MODE="${1:-}"
case "$MODE" in
  --all-files) ;;
  --diff) [ $# -eq 2 ] || usage ;;
  *) usage ;;
esac

command -v gitleaks >/dev/null || { echo "gitleaks not found; install it first." >&2; exit 2; }
command -v python3 >/dev/null || { echo "python3 not found." >&2; exit 2; }

status=0

echo "== gitleaks"
if [ "$MODE" = "--all-files" ]; then
  # Scan the files a commit would contain, not ignored local files such as .env or .next.
  TMP="$(mktemp -d)"
  trap 'rm -rf "$TMP"' EXIT
  git ls-files -z --cached --others --exclude-standard | rsync -a --from0 --files-from=- ./ "$TMP/"
  rc=$?
  # 23 = some listed files vanished (tracked but deleted in the working tree); the rest was copied.
  [ $rc -eq 0 ] || [ $rc -eq 23 ] || { echo "could not stage files for scanning (rsync $rc)" >&2; exit 2; }
  gitleaks detect --no-git --no-banner --redact -c "$ROOT/.gitleaks.toml" --source "$TMP" || status=1
else
  gitleaks git --no-banner --redact -c "$ROOT/.gitleaks.toml" --log-opts "$2" "$ROOT" || status=1
fi

echo "== denylist"
if [ "$MODE" = "--all-files" ]; then
  python3 scripts/publish-gate/scan.py --all-files || status=1
else
  python3 scripts/publish-gate/scan.py --diff "$2" || status=1
fi

if [ $status -ne 0 ]; then
  echo "publish gate: FAILED" >&2
else
  echo "publish gate: clean"
fi
exit $status
