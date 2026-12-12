#!/usr/bin/env python3
"""Owner-host half of deploy-docs.sh. No env rendering, secret copies or global TAG.

Only docker inspect's image/state fields are saved, never container environments.
Backups intentionally survive failure. Rollback also supports the pre-docs stack.
"""
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time


def run(*args, capture=False):
    return subprocess.check_output(args, text=True).strip() if capture else subprocess.check_call(args)


def main():
    rollback_only = sys.argv[1] == "--rollback"
    release = Path(sys.argv[2] if rollback_only else sys.argv[1]).resolve()
    root = release.parent.parent
    os.chdir(root)
    os.umask(0o077)
    # Same project and project directory as the existing stack, regardless of -f.
    compose = ["docker", "compose", "--project-name", "expressai", "--project-directory", str(root)]
    current = root / "docker-compose.yml"
    snapshot_file = release / "image-refs.json"

    def containers():
        result = {}
        ids = run("docker", "ps", "-aq", "--filter", "label=com.docker.compose.project=expressai", capture=True).split()
        for cid in ids:
            # Do not dump docker inspect's credential-bearing Config.Env.
            row = json.loads(run("docker", "inspect", "--format",
                '{"service":{{json (index .Config.Labels "com.docker.compose.service")}},'
                '"id":{{json .Id}},"image":{{json .Image}},"ref":{{json .Config.Image}},'
                '"running":{{json .State.Running}},"started":{{json .State.StartedAt}}}', cid, capture=True))
            service = row.pop("service")
            if service in result:
                raise RuntimeError("Multiple containers for a service; refusing ambiguous deployment")
            result[service] = row
        return result

    def verify_untouched(before):
        after = containers()
        for service in ("app", "web", "db"):
            if after.get(service) != before[service]:
                raise RuntimeError(f"{service} changed during docs deployment; investigate concurrent operations")

    def rollback():
        saved = json.loads(snapshot_file.read_text())
        before = saved["containers"]
        # Refuse a stale manual rollback after a subsequent deploy.
        verify_untouched(before)
        shutil.copy2(release / "docker-compose.before.yml", current)
        for service, image in saved["home_refs"].items():
            ref = f"expressai-{service}:home"
            if image:
                run("docker", "tag", image, ref)
            elif subprocess.call(["docker", "image", "inspect", ref], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL) == 0:
                run("docker", "image", "rm", ref)
        if "docs" not in before:
            docs = containers().get("docs")
            if docs:
                run("docker", "rm", "-f", docs["id"])
        services = ["router"] + (["docs"] if "docs" in before else [])
        run(*compose, "-f", str(current), "-f", str(release / "rollback-images.json"),
            "up", "-d", "--no-deps", "--pull", "never", *services)
        verify_untouched(before)
        print(f"Restored compose and docs/router images from {release}")

    if rollback_only:
        rollback()
        return
    tag = sys.argv[2]
    if not re.fullmatch(r"docs-[A-Za-z0-9-]+", tag) or snapshot_file.exists():
        raise RuntimeError("Invalid tag or release already used")
    before = containers()
    for service in ("app", "web", "db", "router"):
        if service not in before or not before[service]["running"]:
            raise RuntimeError(f"Expected running {service}; this is not a full-stack bootstrap")
    homes = {}
    for service in ("router", "docs"):
        proc = subprocess.run(["docker", "image", "inspect", "--format", "{{.Id}}", f"expressai-{service}:home"],
            capture_output=True, text=True)
        homes[service] = proc.stdout.strip() if proc.returncode == 0 else None
    shutil.copy2(current, release / "docker-compose.before.yml")
    snapshot_file.write_text(json.dumps({"containers": before, "home_refs": homes}, indent=2) + "\n")
    (release / "rollback-images.json").write_text(json.dumps({"services": {
        name: {"image": row["image"]} for name, row in before.items()
    }}, indent=2) + "\n")
    candidate = (release / "candidate.yml").read_text()
    images = {name: before[name]["image"] for name in ("app", "web", "db")}
    for service in ("router", "docs"):
        images[service] = run("docker", "image", "inspect", "--format", "{{.Id}}", f"expressai-{service}:{tag}", capture=True)
    for service, image in images.items():
        candidate, count = re.subn(r"(^  " + service + r":\n(?:    [^\n]*\n)*?    image:) [^\n]+",
            lambda m: m[1] + " " + image, candidate, count=1, flags=re.MULTILINE)
        if count != 1:
            raise RuntimeError(f"Unexpected compose format for {service}")
    (release / "candidate.yml").write_text(candidate)
    # Quiet validation reads existing env files but never renders/prints their values.
    run(*compose, "-f", str(release / "candidate.yml"), "config", "--quiet")
    try:
        for service in ("router", "docs"):
            run("docker", "tag", images[service], f"expressai-{service}:home")
        shutil.copy2(release / "candidate.yml", current)
        run(*compose, "-f", str(current), "up", "-d", "--no-deps", "--pull", "never", "docs", "router")
        for attempt in range(12):
            if subprocess.call(["bash", str(release / "smoke-docs.sh")]) == 0:
                break
            if attempt == 11:
                raise RuntimeError("Docs/router smoke assertions failed")
            time.sleep(5)
        verify_untouched(before)
    except BaseException:
        print(f"Deployment failed; restoring docs/router from {release}", file=sys.stderr)
        rollback()
        raise
    print(f"Docs/router published; app/web/db unchanged. Backup: {release}")
    print(f"Rollback: python3 {release}/deploy-docs-remote.py --rollback {release}")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"docs deployment: {exc}", file=sys.stderr)
        sys.exit(1)
