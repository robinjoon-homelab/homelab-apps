"""Select CI targets and stage the inputs for a single verified image from the repo root."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys


def read_apps():
    apps = json.loads(Path("delivery/apps.json").read_text())
    if not isinstance(apps, dict) or not apps:
        raise ValueError("delivery/apps.json must register at least one app")
    for app, settings in apps.items():
        if not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]{0,48}[a-z0-9])?", app):
            raise ValueError("Invalid registered app ID")
        capabilities = settings["capabilities"]
        if not isinstance(capabilities, list) or not all(isinstance(cap, str) for cap in capabilities):
            raise ValueError(f"{app}: capabilities must be a list of names")
        if not re.fullmatch(r"[0-9]+(?:[._][0-9]+)*", settings["javaImageVersion"]):
            raise ValueError(f"{app}: invalid Temurin version")
        if not re.fullmatch(r"[a-z0-9]+(?:[._/-][a-z0-9]+)*", settings["imageRepository"]):
            raise ValueError(f"{app}: invalid image repository")
    return apps


def commit_sha(value):
    if not re.fullmatch(r"[0-9a-f]{40}", value):
        raise ValueError("Expected a full Git commit SHA")
    return value


def selected_apps(apps, event, base, head):
    if event == "workflow_dispatch" or not base or base == "0" * 40:
        return sorted(apps)
    base, head = commit_sha(base), commit_sha(head)
    # A force-push can make the old commit unavailable to a fresh checkout.
    if subprocess.run(["git", "cat-file", "-e", f"{base}^{{commit}}"], stderr=subprocess.DEVNULL).returncode:
        print("Comparison base is unavailable. Verifying all apps.", file=sys.stderr)
        return sorted(apps)
    if event == "pull_request":
        ancestor = subprocess.run(["git", "merge-base", base, head], capture_output=True, check=False)
        if ancestor.returncode == 1:
            return sorted(apps)
        ancestor.check_returncode()
        base = ancestor.stdout.decode().strip()
    # Disabling rename detection reports a move as two paths, even across apps.
    diff = subprocess.check_output(["git", "diff", "--no-renames", "--name-only", "-z", base, head, "--"])
    selected = set()
    for path in os.fsdecode(diff).split("\0"):
        if not path:
            continue
        parts = path.split("/", 2)
        if len(parts) == 3 and parts[0] == "apps" and parts[1] in apps:
            selected.add(parts[1])
        elif len(parts) == 3 and parts[0] == "platform" and parts[1] != "quality-rules":
            consumers = {app for app, settings in apps.items() if parts[1] in settings["capabilities"]}
            if not consumers:
                return sorted(apps)
            selected.update(consumers)
        else:
            return sorted(apps)
    return sorted(selected)


def prepare_context(apps, app, destination):
    if app not in apps:
        raise ValueError("Choose a registered app from delivery/apps.json")
    sources = [
        Path("delivery/Dockerfile"),
        Path("delivery/.dockerignore"),
        Path("delivery/security/RuntimeTrust.java"),
        Path("apps") / app / "build/libs/application.jar",
    ]
    for source in sources:
        if not source.is_file() or source.resolve() != Path.cwd() / source:
            raise ValueError(f"Expected a regular file without symlinks: {source}")
    # A new directory prevents files from an older build entering this context.
    destination.mkdir()
    try:
        for source in sources:
            shutil.copyfile(source, destination / source.name)
    except OSError:
        shutil.rmtree(destination)
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    select = commands.add_parser("select", help="Print the GitHub Actions matrix include list")
    select.add_argument("--event", choices=["pull_request", "push", "workflow_dispatch"], required=True)
    select.add_argument("--base", default="")
    select.add_argument("--head", default="")
    context = commands.add_parser("image-context", help="Stage the app JAR and print its JAVA_IMAGE_VERSION")
    context.add_argument("app")
    context.add_argument("destination", type=Path, help="New directory under an existing parent")
    args = parser.parse_args()
    apps = read_apps()
    if args.command == "select":
        targets = selected_apps(apps, args.event, args.base, args.head)
        print(json.dumps([
            {"app": app, "imageRepository": apps[app]["imageRepository"], "javaImageVersion": apps[app]["javaImageVersion"]}
            for app in targets
        ], separators=(",", ":")))
    else:
        prepare_context(apps, args.app, args.destination)
        print(apps[args.app]["javaImageVersion"])


if __name__ == "__main__":
    try:
        main()
    except (KeyError, OSError, TypeError, ValueError, subprocess.CalledProcessError) as error:
        sys.exit(f"CI input error: {error}")
