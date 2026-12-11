#!/usr/bin/env python3
"""Render the homelab contract, or apply it from a trusted GitHub deployment job."""

import argparse
import copy
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from urllib.request import urlopen

import ci
import release_policy

HARNESS = "robinjoon-homelab/Simple-K3S-Herness"
POLL_ATTEMPTS = 60
POLL_INTERVAL = 10
APPS = Path(__file__).resolve().parents[1] / "apps"
DNS_LABEL = r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"
DNS_NAME = rf"{DNS_LABEL}(?:\.{DNS_LABEL})*"


def require_pattern(value, pattern, label, limit=253):
    if not isinstance(value, str) or len(value) > limit or not re.fullmatch(pattern, value):
        raise ValueError(f"{label} is missing or invalid.")
    return value


def identity(environment):
    # Explicit names remain stable when the GitHub repository is renamed or moved.
    name = require_pattern(environment.get("APP_NAME"), DNS_LABEL, "APP_NAME", 50)
    registry = require_pattern(environment.get("REGISTRY_HOST"), DNS_NAME, "REGISTRY_HOST")
    if "." not in registry and registry != "localhost":
        raise ValueError("REGISTRY_HOST must be a qualified hostname or localhost, not a Docker Hub namespace.")
    component = r"[a-z0-9]+(?:[._-][a-z0-9]+)*"
    image = require_pattern(environment.get("REGISTRY_IMAGE"), rf"{component}(?:/{component})*", "REGISTRY_IMAGE")
    return {
        "app": name,
        "database": name.replace("-", "_"),
        "repository": f"{registry}/{image}",
        "url": f"https://{name}.homelab.robinjoon.xyz",
    }


def validate_environment(entries):
    if not isinstance(entries, list):
        raise ValueError("Bootstrap env must be an array.")
    names = set()
    for entry in entries:
        if not isinstance(entry, dict) or set(entry) not in ({"name", "value"}, {"name", "secretKeyRef"}):
            raise ValueError("Each bootstrap env entry needs name and either value or secretKeyRef.")
        name = require_pattern(entry["name"], r"[A-Za-z_][A-Za-z0-9_]*", "Environment name")
        if name == "DB_HOST" or name in names:
            raise ValueError("Bootstrap env must not duplicate names or override platform DB_HOST.")
        if "value" in entry:
            if not isinstance(entry["value"], str):
                raise ValueError("Bootstrap environment values must be strings; store credentials in Secrets.")
            if "$(DB_PORT)" in entry["value"] and "DB_PORT" not in names:
                raise ValueError("DB_PORT must precede environment values that reference it.")
        else:
            validate_secret_reference(entry["secretKeyRef"])
        names.add(name)


def validate_secret_reference(reference):
    if not isinstance(reference, dict) or set(reference) != {"name", "key"}:
        raise ValueError("A Secret reference needs exactly name and key.")
    require_pattern(reference["name"], DNS_NAME, "Secret name")
    require_pattern(reference["key"], r"[A-Za-z0-9._-]+", "Secret key")
    if reference["name"] == "shared-db-app" and reference["key"] not in {"port", "username", "password"}:
        raise ValueError("shared-db-app only exposes port, username and password to workloads.")


def configuration(environment, path=None):
    target = identity(environment)
    if path is None:
        path = APPS / target["app"] / "deploy" / "bootstrap.json"
    try:
        settings = json.loads(path.read_text()) if path.exists() else {}
    except (OSError, ValueError):
        raise ValueError("Could not read bootstrap configuration JSON.") from None
    if not isinstance(settings, dict) or set(settings) - {"database", "host", "env", "serviceAccountName"}:
        raise ValueError("Bootstrap configuration supports database, host, env and serviceAccountName only.")
    if "database" in settings:
        target["database"] = require_pattern(settings["database"], r"[a-z_][a-z0-9_]*", "Database name", 63)
    if "host" in settings:
        target["url"] = "https://" + require_pattern(settings["host"], DNS_NAME, "Ingress host")
    if "env" in settings:
        validate_environment(settings["env"])
        target["env"] = settings["env"]
    if "serviceAccountName" in settings:
        target["serviceAccountName"] = require_pattern(settings["serviceAccountName"], DNS_NAME, "ServiceAccount name")
    return target


def image_tag(environment):
    sha = environment.get("GITHUB_SHA", "")
    run_id = environment.get("GITHUB_RUN_ID", "")
    attempt = environment.get("GITHUB_RUN_ATTEMPT", "")
    if not re.fullmatch(r"[0-9a-f]{40}", sha) or not re.fullmatch(r"[1-9][0-9]*", run_id) or not re.fullmatch(r"[1-9][0-9]*", attempt):
        raise ValueError("GitHub commit SHA, run ID and attempt are required for an immutable image tag.")
    tag = f"sha-{sha}-run-{run_id}-{attempt}"
    if len(tag) > 128:
        raise ValueError("The GitHub image tag exceeds the registry limit.")
    return tag


def default_environment(target):
    return [
        {"name": "SPRING_PROFILES_ACTIVE", "value": "prod"},
        {"name": "DB_PORT", "secretKeyRef": {"name": "shared-db-app", "key": "port"}},
        {"name": "SPRING_DATASOURCE_URL", "value": f"jdbc:postgresql://$(DB_HOST):$(DB_PORT)/{target['database']}"},
        {"name": "SPRING_DATASOURCE_USERNAME", "secretKeyRef": {"name": "shared-db-app", "key": "username"}},
        {"name": "SPRING_DATASOURCE_PASSWORD", "secretKeyRef": {"name": "shared-db-app", "key": "password"}},
    ]


def creation_payload(target, tag):
    if not re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}", tag) or tag.lower() == "latest":
        raise ValueError("A specific, valid image tag is required.")
    payload = {
        "image": f"{target['repository']}:{tag}",
        "dbName": target["database"],
        "values": {
            "workload": {
                "replicas": 1,
                "imagePullSecrets": [{"name": "registry-credentials"}],
                "containers": [{
                    "name": "app",
                    "image": {"repository": target["repository"], "tag": tag},
                    "ports": [{"name": "http", "containerPort": 8080}],
                    "env": copy.deepcopy(target.get("env", default_environment(target))),
                }],
            },
            "services": [{"name": "web", "ports": [{"name": "http", "port": 80, "targetPort": "http"}]}],
            "ingresses": [{
                "name": "public",
                "service": "web",
                "rules": [{"host": target["url"].removeprefix("https://"), "paths": [{"path": "/", "servicePort": "http"}]}],
                "tls": {"mode": "cert-manager"},
            }],
        },
    }
    if "serviceAccountName" in target:
        payload["values"]["workload"]["serviceAccountName"] = target["serviceAccountName"]
    return payload


def current_image(values, target):
    workload = values.get("workload") if isinstance(values, dict) else None
    if not isinstance(workload, dict) or not isinstance(workload.get("containers"), list):
        raise RuntimeError("Existing workload has no valid container list; refusing to release it.")
    for container in workload["containers"]:
        if not isinstance(container, dict) or not isinstance(container.get("name"), str) or not container["name"]:
            raise RuntimeError("Existing workload contains an invalid container; refusing to release it.")
        image = container.get("image")
        if not isinstance(image, dict) or any(not isinstance(image.get(key), str) or not image[key] for key in ("repository", "tag")):
            raise RuntimeError("Existing workload contains an invalid image; refusing to release it.")
    matching = [container for container in workload["containers"] if container.get("name") == "app"]
    image = matching[0].get("image") if len(matching) == 1 else None
    if not isinstance(image, dict) or image.get("repository") != target["repository"] or not isinstance(image.get("tag"), str):
        raise RuntimeError("Existing workload has a different app image repository; refusing to release it.")
    return image["tag"]


def gh(arguments, token):
    result = subprocess.run(
        ["gh", *arguments],
        env={**os.environ, "GH_TOKEN": token},
        capture_output=True,
        text=True,
        timeout=60,
    )
    if result.returncode:
        raise RuntimeError("GitHub CLI request failed; check repository and Actions token permissions.")
    return result.stdout.strip()


def harness_values(app):
    # The Contents API resolves main for each GET. A missing workload fails closed.
    data = gh(["api", f"repos/{HARNESS}/contents/workloads/{app}/values.json?ref=main",
               "-H", "Accept: application/vnd.github.raw+json"], os.environ["GH_TOKEN"])
    return json.loads(data)


def harness_tag(app, settings):
    target = identity({**os.environ, "APP_NAME": app, "REGISTRY_IMAGE": settings["imageRepository"]})
    return current_image(harness_values(app), target)


def source_run(run_id, attempt):
    # Public run metadata also works in the selection job with contents:read only.
    url = f"https://api.github.com/repos/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{run_id}/attempts/{attempt}"
    with urlopen(url, timeout=30) as response:
        return json.load(response)


def latest_main():
    subprocess.run(["git", "fetch", "--quiet", "--no-tags", "origin", "refs/heads/main"], check=True)
    return ci.commit_sha(subprocess.check_output(["git", "rev-parse", "FETCH_HEAD"], text=True).strip())


def check_requests(app, require_current=False):
    # An immutable intent precedes each POST. Even a cancelled runner leaves it behind.
    token = os.environ["GH_TOKEN"]
    repo = os.environ["GITHUB_REPOSITORY"]

    def runs_with_artifact(name):
        pages = json.loads(gh(["api", "--paginate", "--slurp",
                               f"repos/{repo}/actions/artifacts?name={name}-{app}&per_page=100"], token))
        return {artifact["workflow_run"]["id"] for page in pages for artifact in page["artifacts"]
                if not artifact["expired"] and artifact["workflow_run"]["head_branch"] == "main"
                and str(artifact["workflow_run"]["head_repository_id"]) == os.environ["GITHUB_REPOSITORY_ID"]}
    pending = runs_with_artifact("release-intent") - runs_with_artifact("release-settled")
    if require_current:
        current = int(os.environ["GITHUB_RUN_ID"])
        if current not in pending:
            raise RuntimeError("The request receipt is not visible; inspect the run before retrying")
        pending.remove(current)
    for run_id in pending:
        run = json.loads(gh(["api", f"repos/{repo}/actions/runs/{run_id}"], token))
        if run["event"] in ("push", "workflow_dispatch") and run["path"].split("@")[0] == ".github/workflows/ci.yml":
            raise RuntimeError(f"{app}: unresolved release intent in source run {run_id}; follow the recovery runbook")


def summary(message):
    print(message, flush=True)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as output:
            print(message, file=output)


def apply(target, tag):
    if not release_policy.trusted(os.environ):
        raise RuntimeError("Deployment is restricted to trusted main")
    if tag != image_tag(os.environ):
        raise ValueError("IMAGE_TAG must match this GitHub commit, run ID and attempt.")
    if not release_policy.recheck(os.environ, harness_tag, latest_main, source_run):
        summary("Skipping release after rechecking main and the workload.")
        return
    token = os.environ.get("HARNESS_ACTIONS_TOKEN")
    if not token:
        raise ValueError("SMS did not provide HARNESS_ACTIONS_TOKEN")
    check_requests(target["app"], require_current=True)
    workflow = f"repos/{HARNESS}/actions/workflows/release-workload-image.yml"
    # Request the exact remote run ID. Never retry the POST on an ambiguous response.
    result = json.loads(gh(["api", "--method", "POST", f"{workflow}/dispatches",
                            "-H", "X-GitHub-Api-Version: 2022-11-28", "-f", "ref=main",
                            "-F", "return_run_details=true", "-f", f"inputs[app]={target['app']}",
                            "-f", "inputs[container]=app", "-f", f"inputs[tag]={tag}"], token))
    run_id = result["workflow_run_id"]
    if type(run_id) is not int or run_id <= 0:
        raise RuntimeError("Dispatch response has no valid run ID; inspect the harness before retrying")
    summary(f"Harness run: https://github.com/{HARNESS}/actions/runs/{run_id}")
    values = wait_for_release(run_id, token, target, tag)
    summary(f"Harness main records `{target['repository']}:{tag}`. Verify Argo CD and Pod readiness in the cluster.")
    for url in application_urls(values):
        summary(url)


def wait_for_release(run_id, token, target, tag):
    completed = False
    for _ in range(POLL_ATTEMPTS):
        if not completed:
            run = json.loads(gh(["api", f"repos/{HARNESS}/actions/runs/{run_id}"], token))
            completed = run["status"] == "completed"
            if completed and run["conclusion"] != "success":
                raise RuntimeError(f"Harness run {run_id} ended with {run['conclusion']}")
        if completed:
            values = harness_values(target["app"])
            if current_image(values, target) == tag:
                return values
        time.sleep(POLL_INTERVAL)
    raise RuntimeError(f"Timed out confirming harness run {run_id} and the workload tag; inspect before retrying")


def application_urls(values):
    ingresses = values.get("ingresses", [])
    if not isinstance(ingresses, list):
        raise RuntimeError("The image tag was confirmed, but the ingress response is invalid; URLs are unconfirmed.")
    hosts = set()
    for ingress in ingresses:
        if not isinstance(ingress, dict) or not isinstance(ingress.get("rules"), list):
            raise RuntimeError("The image tag was confirmed, but ingress rules are invalid; URLs are unconfirmed.")
        for rule in ingress["rules"]:
            host = rule.get("host") if isinstance(rule, dict) else None
            if not isinstance(host, str) or len(host) > 253 or not re.fullmatch(DNS_NAME, host):
                raise RuntimeError("The image tag was confirmed, but an ingress host is invalid; URLs are unconfirmed.")
            hosts.add("https://" + host)
    return sorted(hosts)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["metadata", "plan", "select", "guard", "apply"])
    arguments = parser.parse_args()
    if arguments.command == "select":
        plan = release_policy.add_releases(
            json.load(sys.stdin), os.environ, harness_tag,
            lambda: subprocess.check_output(["git", "rev-parse", "origin/main"], text=True).strip(), source_run)
        print(json.dumps(plan, separators=(",", ":")))
        return
    if arguments.command == "guard":
        eligible = release_policy.recheck(os.environ, harness_tag, latest_main, source_run)
        if eligible:
            check_requests(os.environ["APP_NAME"])
        else:
            summary("Skipping release after rechecking main and the workload.")
        with Path(os.environ["GITHUB_OUTPUT"]).open("a") as output:
            print(f"eligible={str(eligible).lower()}", file=output)
        return
    target = configuration(os.environ) if arguments.command == "plan" else identity(os.environ)
    if arguments.command == "plan":
        print(json.dumps(creation_payload(target, os.environ.get("IMAGE_TAG", "preview")), indent=2))
    elif arguments.command == "metadata":
        tag = image_tag(os.environ)
        outputs = {"app": target["app"], "tag": tag, "image": f"{target['repository']}:{tag}"}
        with Path(os.environ["GITHUB_OUTPUT"]).open("a") as output:
            for key, value in outputs.items():
                output.write(f"{key}={value}\n")
    else:
        tag = os.environ.get("IMAGE_TAG", "")
        apply(target, tag)


if __name__ == "__main__":
    try:
        main()
    except (KeyError, OSError, RuntimeError, ValueError, subprocess.SubprocessError) as error:
        print(f"Deployment failed: {error}", file=sys.stderr)
        sys.exit(1)
