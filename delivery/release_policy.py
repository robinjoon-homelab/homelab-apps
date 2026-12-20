"""Choose releases using the deployed source tree and recheck them inside the app queue."""

import re
import subprocess

import ci


RELEASE_MODES = {"push": "auto", "rebuild": "auto", "publish-initial": "bootstrap"}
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
    if operation not in ("verify", "rebuild", "publish-initial") or (operation == "verify") != (not app):
        raise ValueError("Choose verify alone, or rebuild or publish-initial with one registered app")
    if operation != "verify":
        if not trusted(environment) or event != "workflow_dispatch" or app not in apps:
            raise ValueError("A targeted release requires a registered app on trusted main")
        mode = RELEASE_MODES[operation]
        if apps[app]["releaseMode"] != mode:
            raise ValueError(f"{app} must be in {mode} mode for {operation}")
        return {app: operation}
    if trusted(environment) and event == "push":
        return {name: "push" for name in apps if apps[name]["releaseMode"] == "auto"}
    return {}


def affects(app, apps, base, head):
    for path in ci.git_paths(base, head):
        if path.startswith(ci.SAMPLE) or ci.is_agent_docs_client(path):
            continue
        parts = path.split("/", 2)
        if len(parts) != 3 or parts[0] != "apps" or parts[1] not in apps:
            return True
        if parts[1] == app and not ci.is_cli_path(apps[app], parts[2]):
            return True
    return False


def ancestor(older, newer):
    result = subprocess.run(["git", "merge-base", "--is-ancestor", older, newer])
    if result.returncode == 1:
        return False
    result.check_returncode()
    return True


def current_registration(app, candidate, latest, operation):
    if not ancestor(candidate, latest):
        raise ValueError("Candidate is outside the current main history")
    apps = ci.read_apps(latest)
    if app not in apps or apps[app]["releaseMode"] != RELEASE_MODES[operation]:
        return None
    return apps


def newer_rebuild(environment, previous_id, previous_attempt, read_run):
    current_id = environment["GITHUB_RUN_ID"]
    if current_id == previous_id:
        return False  # Rerunning a deployed workflow keeps its run number.

    def verified_attempt(run_id, attempt):
        run = read_run(run_id, attempt)
        if (str(run["id"]) != run_id or str(run["run_attempt"]) != attempt
                or str(run["repository"]["id"]) != environment["GITHUB_REPOSITORY_ID"]
                or str(run["head_repository"]["id"]) != environment["GITHUB_REPOSITORY_ID"]
                or run["path"] not in (".github/workflows/ci.yml", ".github/workflows/ci.yml@refs/heads/main")
                or run["event"] not in ("push", "workflow_dispatch") or run["head_branch"] != "main"
                or run["head_sha"] != environment["GITHUB_SHA"]
                or type(run["workflow_id"]) is not int or run["workflow_id"] <= 0
                or type(run["run_number"]) is not int or run["run_number"] <= 0):
            raise ValueError(f"Cannot verify CI identity for run {run_id}, attempt {attempt}")
        return run

    current = verified_attempt(current_id, environment["GITHUB_RUN_ATTEMPT"])
    previous = verified_attempt(previous_id, previous_attempt)
    if (current["event"] != "workflow_dispatch" or current["workflow_id"] != previous["workflow_id"]
            or str(current["run_number"]) != environment["GITHUB_RUN_NUMBER"]):
        raise ValueError("Cannot compare rebuilds across workflow identities")
    return current["run_number"] > previous["run_number"]


def should_release(app, apps, operation, candidate, latest, read_tag, environment, read_run):
    if operation == "publish-initial":
        return True
    tag = read_tag(app, apps[app])
    parsed = TAG.fullmatch(tag)
    if not parsed or len(tag) > 128 or parsed[1] == "0" * 40:
        raise ValueError(f"{app}: invalid deployed image tag")
    base = parsed[1]
    kind = subprocess.check_output(["git", "cat-file", "--batch-check=%(objecttype)"],
                                   input=base + "\n", text=True).strip()
    if kind != "commit":
        raise ValueError(f"{app}: deployed SHA is not a known commit; verify and import the deployed code first")
    if not subprocess.check_output(["git", "ls-tree", base, "--", "delivery/apps.json"]):
        # Imported standalone commits predate the manifest. The workload image was checked by read_tag.
        if not ancestor(base, candidate):
            raise ValueError(f"{app}: deployed SHA is outside the candidate history; verify and import the deployed code first")
        return True
    previous = ci.read_apps(base, historical=True).get(app)
    if (not previous or previous["imageRepository"] != apps[app]["imageRepository"]
            or previous["releaseMode"] not in ("bootstrap", "auto") or not ancestor(base, latest)):
        raise ValueError(f"{app}: deployed SHA is not an enabled app in this main history")
    if base == candidate:
        # Only a fresh explicit rebuild can replace an already deployed SHA.
        return operation == "rebuild" and newer_rebuild(environment, parsed[2], parsed[3], read_run)
    if ancestor(candidate, base):
        return False
    if not ancestor(base, candidate):
        raise ValueError(f"{app}: deployed and candidate histories diverged")
    return operation == "rebuild" or affects(app, apps, base, candidate)


def add_releases(plan, environment, read_tag, latest_main, read_run):
    candidate = ci.commit_sha(environment["GITHUB_SHA"])
    apps = ci.read_apps(candidate)
    requested = requested_apps(apps, environment)
    releases = []
    if requested:
        latest = latest_main()
        targets = {row["app"]: row for row in plan["targets"]}
        if environment["GITHUB_EVENT_NAME"] == "workflow_dispatch":
            targets = {app: targets[app] for app in requested}
            for checks in plan["revisions"]:
                checks.update(sample=False, buildLogic=False)
                checks.pop("aiClient", None)
        for app, operation in requested.items():
            if not current_registration(app, candidate, latest, operation):
                continue
            if should_release(app, apps, operation, candidate, latest, read_tag, environment, read_run):
                # The deployed tree may still lack server changes from an earlier push.
                row = ci.verification_target(apps, app, candidate)
                row["publish"] = True
                targets[app] = row
                releases.append({"app": app, "imageRepository": row["imageRepository"]})
        plan["targets"] = [targets[name] for name in sorted(targets)]
    plan["releases"] = releases
    return plan


def recheck(environment, read_tag, latest_main, read_run):
    app = environment["APP_NAME"]
    candidate = ci.commit_sha(environment["GITHUB_SHA"])
    requested = requested_apps(ci.read_apps(candidate), environment)
    if app not in requested:
        raise ValueError("Release restricted to enabled apps on trusted main")
    operation = requested[app]
    latest = latest_main()
    apps = current_registration(app, candidate, latest, operation)
    if not apps or affects(app, apps, candidate, latest):
        return False
    if apps[app]["imageRepository"] != environment["REGISTRY_IMAGE"]:
        raise ValueError("Image repository differs from the registered app")
    return should_release(app, apps, operation, candidate, latest, read_tag, environment, read_run)
