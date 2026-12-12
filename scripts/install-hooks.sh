#!/usr/bin/env bash
# Installs the repository's git hooks (pre-push runs the publish gate on what you push).
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
chmod +x scripts/hooks/pre-push scripts/publish-gate.sh
git config core.hooksPath scripts/hooks
echo "Hooks installed (core.hooksPath = scripts/hooks). Needs gitleaks and python3 on PATH."
