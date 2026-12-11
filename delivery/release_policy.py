"""Choose releases using the deployed source tree and recheck them inside the app queue."""

import re
import subprocess

import ci


TAG = re.compile(r"sha-([0-9a-f]{40})-run-([1-9][0-9]*)-([1-9][0-9]*)")


def trusted(environment):
    return (environment.get("GITHUB_REPOSITORY_ID") == "1490772404"
            and environment.get("GITHUB_REPOSITORY_OWNER_ID") == "328391212"
            and environment.get("GITHUB_REF") == "refs/heads/main"
            and environment.get("GITHUB_EVENT_NAME") in ("workflow_dispatch", "push"))


def requested_apps(apps, environment):
    event = environment["GITHUB_EVENT_NAME"]
    operation = environment.get("OPERATION") or "verify"
    app = environment.get("REQUESTED_APP", "")
    if operation not in ("verify", "bootstrap", "rebuild") or (operation == "verify") != (not app):
        raise ValueError("Choose verify alone, or bootstrap/rebuild with one registered app")
    if operation != "verify":
        if not trusted(environment) or event != "workflow_dispatch" or app not in apps:
            raise ValueError("A targeted release requires a registered app on trusted main")
        required = "bootstrap" if operation == "bootstrap" else "auto"
        if apps[app]["releaseMode"] != required:
            raise ValueError(f"{app} must be in {required} mode for {operation}")
        return {app: operation}
    if trusted(environment) and event == "push":
        return {name: "push" for name in apps if apps[name]["releaseMode"] == "auto"}
    return {}


def affects(app, apps, base, head):
    for path in ci.git_paths(base, head):
        parts = path.split("/", 2)
        if len(parts) != 3 or parts[0] != "apps" or parts[1] not in apps or parts[1] == app:
            return True
    return False


def ancestor(older, newer):
    result = subprocess.run(["git", "merge-base", "--is-ancestor", older, newer])
    if result.returncode == 1:
        return False
    result.check_returncode()
    return True


def current_registration(app, operation, candidate, latest):
    if not ancestor(candidate, latest):
        raise ValueError("Candidate is outside the current main history")
    apps = ci.read_apps(latest)
    expected = "bootstrap" if operation == "bootstrap" else "auto"
    if app not in apps or apps[app]["releaseMode"] != expected:
        return None
    return apps


def should_release(app, apps, operation, candidate, latest, tag, run_id):
    parsed = TAG.fullmatch(tag)
    if not parsed or len(tag) > 128 or parsed[1] == "0" * 40:
        raise ValueError(f"{app}: invalid deployed image tag")
    base = parsed[1]
    # The import preserved single-repo commits, so ancestry alone is insufficient.
    kind = subprocess.check_output(["git", "cat-file", "--batch-check=%(objecttype)"],
                                   input=base + "\n", text=True).strip()
    if kind not in ("commit", f"{base} missing"):
        raise ValueError(f"{app}: deployed SHA must identify a commit")
    if kind != "commit" or not subprocess.check_output(["git", "ls-tree", base, "--", "delivery/apps.json"]):
        if operation == "bootstrap":
            return True
        raise ValueError(f"{app}: deployed SHA has no monorepo registration")
    previous = ci.read_apps(base).get(app)
    if (not previous or previous["imageRepository"] != apps[app]["imageRepository"]
            or previous["releaseMode"] not in ("bootstrap", "auto") or not ancestor(base, latest)):
        raise ValueError(f"{app}: deployed SHA is not an enabled app in this main history")
    if base == candidate:
        # Only a fresh explicit rebuild can replace an already deployed SHA.
        return operation == "rebuild" and int(run_id) > int(parsed[2])
    if ancestor(candidate, base):
        return False
    if not ancestor(base, candidate):
        raise ValueError(f"{app}: deployed and candidate histories diverged")
    if operation == "bootstrap":
        return False  # First monorepo release already recorded.
    return operation == "rebuild" or affects(app, apps, base, candidate)


def add_releases(plan, environment, read_tag, latest_main):
    candidate = ci.commit_sha(environment["GITHUB_SHA"])
    apps = ci.read_apps(candidate)
    requested = requested_apps(apps, environment)
    releases = []
    if requested:
        latest = latest_main()
        targets = {row["app"]: row for row in plan["targets"]}
        if environment["GITHUB_EVENT_NAME"] == "workflow_dispatch":
            targets = {app: targets[app] for app in requested}
        for app, operation in requested.items():
            if not current_registration(app, operation, candidate, latest):
                continue
            tag = read_tag(app, apps[app])
            if should_release(app, apps, operation, candidate, latest, tag, environment["GITHUB_RUN_ID"]):
                row = targets.setdefault(app, ci.verification_target(apps, app, candidate))
                row["publish"] = True
                releases.append({"app": app, "imageRepository": row["imageRepository"], "previous": tag})
        plan["targets"] = [targets[name] for name in sorted(targets)]
    plan["releases"] = releases
    return plan


def recheck(environment, read_tag, latest_main):
    app = environment["APP_NAME"]
    candidate = ci.commit_sha(environment["GITHUB_SHA"])
    requested = requested_apps(ci.read_apps(candidate), environment)
    if app not in requested:
        raise ValueError("Release restricted to enabled apps on trusted main")
    operation = requested[app]
    latest = latest_main()
    apps = current_registration(app, operation, candidate, latest)
    if not apps or affects(app, apps, candidate, latest):
        return False
    if apps[app]["imageRepository"] != environment["REGISTRY_IMAGE"]:
        raise ValueError("Image repository differs from the registered app")
    tag = read_tag(app, apps[app])
    eligible = should_release(app, apps, operation, candidate, latest, tag, environment["GITHUB_RUN_ID"])
    if eligible and operation == "bootstrap" and tag != environment["PREVIOUS_TAG"]:
        raise ValueError("Bootstrap workload changed since selection")
    return eligible
