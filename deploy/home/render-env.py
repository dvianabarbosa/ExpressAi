#!/usr/bin/env python3
"""Renders the compose env files for the HOME server from the laptop secret store.

Inputs: ~/.expressai-lightsail/{backend.env,web.env,db-app-password,ig-render-secret}. The
sibling URLs are compose service names, and the database is the `db` service without SSL.
Writes backend.env, web.env and db.env into the directory given as argv[1].

Values are never printed. Every value is double-quoted with \\, " and $ escaped so
compose's env_file parser (which interpolates ${...} and strips quotes) reproduces
the exact original string.
"""
import os
import sys

OUT = sys.argv[1]
SEC = os.path.expanduser("~/.expressai-lightsail")

APP_ORIGIN = "https://app.expressai.bot"
COOKIE_DOMAIN = ".expressai.bot"
DB_USER = "expressai_app"


def load_env(path):
    out = {}
    with open(path) as fh:
        for line in fh:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            out[key.strip()] = value.strip().strip('"').strip("'")
    return out


def quote(value):
    return '"' + value.replace("\\", "\\\\").replace('"', '\\"').replace("$", "$$") + '"'


def write(path, env):
    with open(path, "w") as fh:
        for key, value in env.items():
            fh.write(f"{key}={quote(value)}\n")
    os.chmod(path, 0o600)


def read_secret(name, hint):
    try:
        value = open(f"{SEC}/{name}").read().strip()
    except FileNotFoundError:
        raise SystemExit(f"missing {SEC}/{name}: {hint}") from None
    if not value:
        raise SystemExit(f"{SEC}/{name} is empty: {hint}")
    return value


app_password = read_secret("db-app-password", "the expressai_app database password")
render_secret = read_secret("ig-render-secret", "openssl rand -hex 32 > that file")

backend = load_env(f"{SEC}/backend.env")
backend.update({
    "DATABASE_URL": "jdbc:postgresql://db:5432/expressai",
    "DATABASE_USER": DB_USER,
    "DATABASE_PASSWORD": app_password,
    "JAVA_TOOL_OPTIONS": "-Xms512m -Xmx1024m",
    "INSTAGRAM_LAB_RENDER_SECRET": render_secret,
    # The renderer is the web service, a separate host on the compose network.
    "INSTAGRAM_LAB_RENDER_URL": "http://web:3001/api/internal/ig/render",
})

web = load_env(f"{SEC}/web.env")
for dead in ("EVOLUTION_DATABASE_URL", "EVOLUTION_API_URL", "EVOLUTION_API_KEY"):
    web.pop(dead, None)
web.update({
    "DATABASE_URL": f"postgresql://{DB_USER}:{app_password}@db:5432/expressai_web",
    "NEXTAUTH_URL": APP_ORIGIN,
    "NEXT_PUBLIC_APP_HOST": "app.expressai.bot",
    "WEBHOOK_BASE_URL": APP_ORIGIN,
    "COOKIE_DOMAIN": COOKIE_DOMAIN,
    "AUTH_TRUST_HOST": "true",
    "EXPRESSAI_BACKEND_URL": "http://app:8080",
    # Docker sets HOSTNAME to the container id; Next standalone would bind to it.
    "HOSTNAME": "0.0.0.0",
    "IG_RENDER_SECRET": render_secret,
})

db = {
    "POSTGRES_DB": "expressai",
    "POSTGRES_USER": DB_USER,
    "POSTGRES_PASSWORD": app_password,
}

os.makedirs(OUT, exist_ok=True)
write(f"{OUT}/backend.env", backend)
write(f"{OUT}/web.env", web)
write(f"{OUT}/db.env", db)
print(f"    rendered backend={len(backend)} web={len(web)} db={len(db)} vars into {OUT}")
