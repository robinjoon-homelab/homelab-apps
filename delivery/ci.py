"""Select CI targets and stage the inputs for a single verified image from the repo root."""

import argparse
import json
import os
from pathlib import Path
import posixpath
import re
import shutil
import subprocess
import sys
from urllib.parse import unquote, urlsplit


OPTIONAL_MODULES = {"thymeleaf-kit", "postgres-test-support", "h2-test-support", "admin-login", "ai-client"}
CAPABILITIES = OPTIONAL_MODULES | {"react-vite", "kotlin-cli"}
SAMPLE = "samples/architecture/"
SHARED_BY_ALL = {"architecture-tests", "quality-rules", "server-versions", "design-tokens", "design-systems"}
SAMPLE_CHECKS = SHARED_BY_ALL | {"thymeleaf-kit", "h2-test-support", "admin-login"}


def release_mode(revision, app):
    path = f"apps/{app}/deploy/release-mode"
    if revision:
        entry = subprocess.check_output(["git", "ls-tree", revision, "--", path], text=True)
        if not entry:
            return "off"
        if not entry.startswith("100644 blob "):
            raise ValueError(f"{path} must be a regular file")
        content = subprocess.check_output(["git", "show", f"{revision}:{path}"], text=True)
    else:
        file = Path(path)
        if file.is_symlink():
            raise ValueError(f"{path} must be a regular file")
        if not file.exists():
            return "off"
        content = file.read_text()
    value = content.removesuffix("\n")
    if value not in ("auto", "bootstrap", "off"):
        raise ValueError(f"{path} must contain off, bootstrap or auto")
    return value


def unique_fields(pairs):
    fields = dict(pairs)
    if len(fields) != len(pairs):
        raise ValueError("Duplicate app ID or field in delivery/apps.json")
    return fields


def read_apps(revision=None, *, historical=False):
    manifest = "delivery/apps.json"
    if revision:
        content = subprocess.check_output(["git", "show", f"{revision}:{manifest}"])
    else:
        content = Path(manifest).read_bytes()
    apps = json.loads(content, object_pairs_hook=unique_fields)
    if not isinstance(apps, dict) or not apps:
        raise ValueError("delivery/apps.json must register at least one app")
    allowed = CAPABILITIES | {"architecture-tests"} if historical and revision else CAPABILITIES
    for app, settings in apps.items():
        if len(app) > 50 or not re.fullmatch(r"[a-z0-9]+(?:-[a-z0-9]+)*", app):
            raise ValueError("Invalid registered app ID")
        if not isinstance(settings, dict) or set(settings) != {"capabilities", "imageRepository", "javaImageVersion"}:
            raise ValueError(f"{app}: invalid app registration fields")
        capabilities = settings["capabilities"]
        if not isinstance(capabilities, list) or not all(isinstance(cap, str) for cap in capabilities):
            raise ValueError(f"{app}: capabilities must be a list of names")
        if len(set(capabilities)) != len(capabilities) or not set(capabilities) <= allowed:
            raise ValueError(f"{app}: unknown or duplicate capability")
        version = settings["javaImageVersion"]
        if not isinstance(version, str) or not re.fullmatch(r"[0-9]+(?:[._][0-9]+)*", version):
            raise ValueError(f"{app}: invalid Temurin version")
        image = settings["imageRepository"]
        if not isinstance(image, str) or len(image) > 253 or not re.fullmatch(r"[a-z0-9]+(?:[._/-][a-z0-9]+)*", image):
            raise ValueError(f"{app}: invalid image repository")
        settings["releaseMode"] = release_mode(revision, app)
    return apps


def check_projects(apps, revision):
    expected = {f"apps/{app}/build.gradle.kts" for app in apps}
    expected.update(f"apps/{app}/cli/build.gradle.kts" for app, settings in apps.items()
                    if "kotlin-cli" in settings["capabilities"])
    if revision:
        files = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", "-z", revision, "--", "apps"])
        builds = {path for path in os.fsdecode(files).split("\0")
                  if re.fullmatch(r"apps/[^/]+/(?:cli/)?build\.gradle\.kts", path)}
    else:
        builds = {str(path) for suffix in ("*/build.gradle.kts", "*/cli/build.gradle.kts")
                  for path in Path("apps").glob(suffix) if path.is_file()}
    if builds != expected:
        raise ValueError(f"Project mismatch with delivery/apps.json: {sorted(builds ^ expected)}")


def commit_sha(value):
    if not re.fullmatch(r"[0-9a-f]{40}", value):
        raise ValueError("Expected a full Git commit SHA")
    return value


def is_guide(path, apps):
    parts = path.split("/", 2)
    if len(parts) == 3 and parts[0] == "apps" and parts[1] in apps:
        path = parts[2]
        if parts[1] == "agent-docs" and path in {"client/README.md", "client/AGENTS.md"}:
            return True
        if path == "cli/README.md" and is_cli_path(apps[parts[1]], path):
            return True
    elif path.startswith(SAMPLE):
        path = path.removeprefix(SAMPLE)
    return path in {"README.md", "AGENTS.md", "CLAUDE.md"} or (path.startswith("docs/") and path.endswith(".md"))


def is_cli_path(settings, path):
    return "kotlin-cli" in settings["capabilities"] and path.startswith("cli/")


def guide_links(markdown):
    # Scan inline destinations and reference definitions, excluding Markdown code examples.
    prose = []
    fence = ""
    starts_block = True
    for line in markdown.splitlines(keepends=True):
        marker = re.match(r"^ {0,3}(`{3,}|~{3,})(.*)$", line)
        if fence:
            if marker and marker[1].startswith(fence) and not marker[2].strip():
                fence = ""
                starts_block = True
        elif marker:
            fence = marker[1]
        elif starts_block and line.startswith(("    ", "\t")):
            continue
        else:
            prose.append(line)
            starts_block = not line.strip()
    content = re.sub(r"<!--.*?(?:-->|$)|(?<!`)(`+)(?!`).*?(?<!`)\1(?!`)", "", "".join(prose), flags=re.S)
    for start in re.finditer(r"\]\(\s*|^ {0,3}\[(?!\^)[^\]\n]+\]:[ \t]*(?:\n[ \t]*)?", content, re.M):
        dest = content[start.end():]
        if dest.startswith("<"):
            angle = re.match(r"<([^>\n]+)>", dest)
            if angle:
                yield angle[1]
            continue
        chars = []
        depth = 0
        for token in re.finditer(r"\\[!-/:-@\[-`{-~]|\S|\s", dest):
            char = token[0]
            if char.isspace() or (char == ")" and depth == 0):
                break
            if char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
            chars.append(char.removeprefix("\\") if len(char) == 2 else char)
        if chars:
            yield "".join(chars)


def check_docs(apps):
    files = os.fsdecode(subprocess.check_output(["git", "ls-files", "-z"])).split("\0")[:-1]
    # Use Git paths so local build output and case-insensitive filesystems cannot hide a broken link.
    targets = set(files) | {str(parent) for file in files for parent in Path(file).parents}
    errors = []
    for guide in sorted(file for file in files if is_guide(file, apps)):
        source = Path(guide)
        if source.is_symlink():
            continue
        for link in guide_links(source.read_text(encoding="utf-8")):
            url = urlsplit(link)
            if url.scheme or url.netloc or not url.path:
                continue
            path = unquote(url.path)
            target = path.lstrip("/") if path.startswith("/") else posixpath.join(str(source.parent), path)
            if posixpath.normpath(target) not in targets:
                errors.append(f"{guide}: missing link target {link}")
    if errors:
        raise ValueError("\n".join(errors))


def changed_paths(event, mode, base, revision):
    if event == "workflow_dispatch" or not base or base == "0" * 40:
        return None
    base = commit_sha(base)
    # A force-push can make the old commit unavailable to a fresh checkout.
    if subprocess.run(["git", "cat-file", "-e", f"{base}^{{commit}}"], stderr=subprocess.DEVNULL).returncode:
        print("Comparison base is unavailable. Verifying all apps.", file=sys.stderr)
        return None
    if event == "pull_request" and mode == "source":
        ancestor = subprocess.run(["git", "merge-base", base, revision], capture_output=True, check=False)
        if ancestor.returncode == 1:
            return None
        ancestor.check_returncode()
        base = ancestor.stdout.decode().strip()
    return git_paths(base, revision)


def git_paths(base, revision):
    # Disabling rename detection reports a move as two paths, even across apps.
    diff = subprocess.check_output(["git", "diff", "--no-renames", "--name-only", "-z", base, revision, "--"])
    return os.fsdecode(diff).split("\0")[:-1]


def platform_consumers(apps, module):
    if module in SHARED_BY_ALL:
        return apps.keys()
    if module in OPTIONAL_MODULES:
        return {app for app, settings in apps.items() if module in settings["capabilities"]}
    return None


def selected_scopes(apps, paths):
    full_build = dict.fromkeys(apps, False), True, True
    if paths is None:
        return full_build
    selected = {}
    sample = False
    for path in paths:
        parts = path.split("/", 2)
        # Native packages have a separate workflow and never ship in a server image.
        if path.startswith("apps/agent-docs/client/") or path == ".github/workflows/agent-docs-client.yml":
            continue
        if path.startswith(SAMPLE):
            sample = True
        elif len(parts) == 3 and parts[0] == "apps" and parts[1] in apps:
            app, relative = parts[1:]
            if is_cli_path(apps[app], relative):
                selected.setdefault(app, True)
            elif not is_guide(path, apps):
                selected[app] = False
        elif is_guide(path, apps):
            continue
        elif len(parts) == 3 and parts[0] == "platform":
            consumers = platform_consumers(apps, parts[1])
            if consumers is None:
                return full_build
            selected.update(dict.fromkeys(consumers, False))
            sample |= parts[1] in SAMPLE_CHECKS
        else:
            return full_build
    return selected, sample, False


def verification_plan(event, base, head, merge):
    source = commit_sha(head or subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip())
    revisions = {"source": source}
    if merge:
        if event != "pull_request" or not head:
            raise ValueError("--merge requires a pull_request and its source --head")
        merge = commit_sha(merge)
        trees = subprocess.check_output(["git", "rev-parse", f"{source}^{{tree}}", f"{merge}^{{tree}}"]).splitlines()
        if trees[0] != trees[1]:
            revisions["merge"] = merge
    targets = []
    checks = []
    for mode, revision in revisions.items():
        paths = changed_paths(event, mode, base, revision)
        # Without --head, local previews use the working copy of the manifest.
        tree = revision if head else None
        # A PR forked before migration may inherit the old manifest. Always validate its merge strictly.
        inherited = mode == "source" and "merge" in revisions and paths is not None and "delivery/apps.json" not in paths
        apps = read_apps(tree, historical=inherited)
        check_projects(apps, tree)
        scopes, sample, build_logic = selected_scopes(apps, paths)
        row = {"mode": mode, "sha": revision, "sample": sample, "buildLogic": build_logic}
        # 아직 소비 앱이 없어도 라이브러리 자체와 빌드 입력을 검증한다.
        ai_inputs = ("platform/ai-client/", "platform/server-versions/", "platform/quality-rules/")
        if build_logic or any(path.startswith(ai_inputs) for path in paths or ()):
            build = "platform/ai-client/build.gradle.kts"
            if (subprocess.check_output(["git", "ls-tree", revision, "--", build]) if tree else Path(build).is_file()):
                row["aiClient"] = True
        if inherited and any("architecture-tests" in app["capabilities"] for app in apps.values()):
            # The historical tree predates the independent sample and the workflow tests.
            row.update(legacy=True, sample=False)
        checks.append(row)
        for app, cli_only in sorted(scopes.items()):
            targets.append(verification_target(apps, app, revision, mode, cli_only))
    return {"revisions": checks, "targets": targets}


def verification_target(apps, app, revision, mode="source", cli_only=False):
    target = {
        "app": app, "mode": mode, "sha": revision,
        "imageRepository": apps[app]["imageRepository"],
        "javaImageVersion": apps[app]["javaImageVersion"],
    }
    if cli_only:
        target["cliOnly"] = True
    return target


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
    commands.add_parser("check-docs", help="Check repository file and directory links in tracked guides")
    select = commands.add_parser("select", help="Print the GitHub Actions matrix include list")
    select.add_argument("--event", choices=["pull_request", "push", "workflow_dispatch"], required=True)
    select.add_argument("--base", default="")
    select.add_argument("--head", default="")
    select.add_argument("--merge", default="", help="GitHub's PR merge commit")
    select.add_argument("--plan", action="store_true", help="Include per-revision guides, tooling and sample checks")
    context = commands.add_parser("image-context", help="Stage the app JAR and print its JAVA_IMAGE_VERSION")
    context.add_argument("app")
    context.add_argument("destination", type=Path, help="New directory under an existing parent")
    args = parser.parse_args()
    if args.command == "check-docs":
        check_docs(read_apps())
    elif args.command == "select":
        plan = verification_plan(args.event, args.base, args.head, args.merge)
        print(json.dumps(plan if args.plan else plan["targets"], separators=(",", ":")))
    else:
        apps = read_apps()
        prepare_context(apps, args.app, args.destination)
        print(apps[args.app]["javaImageVersion"])


if __name__ == "__main__":
    try:
        main()
    except (KeyError, OSError, TypeError, ValueError, subprocess.CalledProcessError) as error:
        sys.exit(f"CI input error: {error}")
