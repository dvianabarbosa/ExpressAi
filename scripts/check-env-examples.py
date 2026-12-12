#!/usr/bin/env python3
"""Checks that backend/.env.example and frontend/.env.example list exactly the variables the code reads.

  scripts/check-env-examples.py

Backend: every `${NAME...}` placeholder in app-bootstrap's application.yml.
Web app: every `process.env.NAME` in the tracked frontend sources, every `env("NAME")` in the Prisma
schema, and the variables Auth.js reads on its own (IMPLICIT_WEB below).

An example file lists a variable as `NAME=...` or, for an optional one, `# NAME=...`.
Exits 1 and names each missing or extra variable. Run it after adding or removing a setting.
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# Provided by the platform or by Docker, not something an operator configures.
PLATFORM = {"NODE_ENV", "NEXT_PHASE", "NEXT_PUBLIC_"}
# Read by Auth.js itself rather than by our code.
IMPLICIT_WEB = {"AUTH_TRUST_HOST", "NEXTAUTH_SECRET"}


def tracked(*patterns):
    out = subprocess.run(
        ["git", "ls-files", "--", *patterns], cwd=ROOT, capture_output=True, text=True, check=True
    ).stdout.split("\n")
    return [ROOT / p for p in out if p]


def listed(example):
    names = set()
    for line in (ROOT / example).read_text().splitlines():
        m = re.match(r"^#?\s?([A-Z][A-Z0-9_]*)=", line)
        if m:
            names.add(m.group(1))
    return names


def backend_reads():
    yml = (ROOT / "backend/app-bootstrap/src/main/resources/application.yml").read_text()
    return set(re.findall(r"\$\{([A-Z][A-Z0-9_]+)", yml))


def web_reads():
    names = set()
    for path in tracked("frontend/*.ts", "frontend/*.tsx", "frontend/*.mjs", "frontend/*.js"):
        names |= set(re.findall(r"process\.env\.([A-Z][A-Z0-9_]*)", path.read_text(errors="ignore")))
    schema = (ROOT / "frontend/prisma/schema.prisma").read_text()
    names |= set(re.findall(r'env\("([A-Z][A-Z0-9_]*)"\)', schema))
    return (names - PLATFORM) | IMPLICIT_WEB


def compare(label, example, reads):
    have = listed(example)
    missing, extra = sorted(reads - have), sorted(have - reads)
    for name in missing:
        print(f"{label}: {name} is read by the code but missing from {example}")
    for name in extra:
        print(f"{label}: {name} is in {example} but the code does not read it")
    return not missing and not extra


ok = compare("backend", "backend/.env.example", backend_reads())
ok = compare("web app", "frontend/.env.example", web_reads()) and ok
if ok:
    print("env examples match the code")
sys.exit(0 if ok else 1)
