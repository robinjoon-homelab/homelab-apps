"""Import a pinned design system package or verify all installed releases offline."""
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import tarfile
import tempfile


ROOT = Path(__file__).resolve().parent
REGISTRY = ROOT / "registry.json"
DIST = "package/dist/"
ID = r"[a-z][a-z0-9]*(?:-[a-z0-9]+)*"
NUMBER = r"(?:0|[1-9][0-9]*)"
VERSION = rf"{NUMBER}\.{NUMBER}\.{NUMBER}"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"duplicate JSON key: {key}")
        result[key] = value
    return result


def document(data, name):
    value = json.loads(data.decode("utf-8"), object_pairs_hook=unique_object)
    require(isinstance(value, dict), f"expected object: {name}")
    return value


def key(system_id, version):
    require(isinstance(system_id, str) and re.fullmatch(ID, system_id), "invalid system id")
    require(isinstance(version, str) and re.fullmatch(VERSION, version), "invalid version")
    return system_id, version


PRIMITIVES = {"box", "text", "icon", "image", "group", "shape", "vector", "boolean", "mask", "instance"}
SHAPES = ["rect", "ellipse", "arc", "line", "polygon", "star"]
SIZING = ["hug", "fill", "fixed", "percent"]


def editing_contract(catalog):
    # Archived themes predate both fields. A partial contract must never be selectable.
    if "primitives" not in catalog and "sizing" not in catalog:
        return None
    require("themeContract" in catalog, "missing document theme contract")
    entries = catalog.get("primitives")
    require(isinstance(entries, dict) and entries.keys() == PRIMITIVES, "invalid design primitives")
    for name, entry in entries.items():
        fields = {"label", "shapes"} if name == "shape" else {"label"}
        require(isinstance(entry, dict) and entry.keys() == fields and
                isinstance(entry["label"], str) and entry["label"].strip(), f"invalid primitive: {name}")
    require(entries["shape"]["shapes"] == SHAPES, "invalid design shapes")
    require(catalog.get("sizing") == SIZING, "invalid design sizing")
    return entries, catalog["sizing"]


def theme_contract(catalog):
    if "themeContract" not in catalog:
        return None
    require(type(catalog["themeContract"]) is int and catalog["themeContract"] == 1,
            "unknown document theme contract")
    elements = catalog.get("elements")
    require(isinstance(elements, dict) and elements, "missing document elements")
    return catalog["components"], elements


def same_contract(left, right):
    # Python treats True as 1, but JSON flags and numeric values have distinct meanings.
    return json.dumps(left, sort_keys=True) == json.dumps(right, sort_keys=True)


def compatible_with_archive(archive, active):
    old_components, old_elements = archive
    components, elements = active
    if not same_contract(old_components, components) or old_elements.keys() != elements.keys():
        return False
    for name, old in old_elements.items():
        current = elements[name]
        if same_contract(old, current):
            continue
        if not isinstance(old, dict) or not isinstance(current, dict):
            return False
        previous, props = old.get("props"), current.get("props")
        if not isinstance(previous, dict) or not isinstance(props, dict):
            return False
        additions = {key: rule for key, rule in props.items() if key not in previous}
        if any(not isinstance(rule, dict) or rule.get("optional") is not True for rule in additions.values()):
            return False
        if not same_contract(current, {**old, "props": {**previous, **additions}}):
            return False
    return True


def verify_themes(registry, candidate=None):
    # A pinned legacy release remains readable, but is not a selectable document theme.
    archived_api = None
    active_api = None
    editing = None
    choices = []
    archived = []
    for system in registry["systems"]:
        identity = key(system["id"], system["version"])
        if candidate and identity == candidate[0]:
            catalog = document(candidate[1], "catalog.json")
        else:
            path = ROOT.joinpath(*identity, "catalog.json")
            catalog = document(path.read_bytes(), path)
        contract = editing_contract(catalog)
        api = theme_contract(catalog)
        if api is None:
            continue
        selection = {"id": identity[0], "version": identity[1]}
        if contract is None:
            require(archived_api is None or same_contract(api, archived_api), f"incompatible document theme: {identity}")
            archived_api = api
            archived.append(selection)
            continue
        require(active_api is None or same_contract(api, active_api), f"incompatible document theme: {identity}")
        active_api = api
        if editing is not None:
            require(same_contract(editing, contract), f"incompatible primitive catalog: {identity}")
        editing = contract
        choices.append(selection)
    if archived_api is not None and active_api is not None:
        require(compatible_with_archive(archived_api, active_api), "incompatible document theme with archived releases")
    if choices or archived or "documentTheme" in registry:
        require(registry.get("documentTheme") in (choices or archived), "unknown default document theme")


def verify_release(files):
    require("release.json" in files, "missing release.json")
    release = document(files["release.json"], "release.json")
    system_id, version = key(release["systemId"], release["version"])
    for field in ("name", "label"):
        require(isinstance(release[field], str) and release[field].strip(), f"invalid {field}")
    expected = {"index.js", "flow.js", "tokens.json", "tokens.css", "catalog.json",
                "custom-elements.json", "THIRD_PARTY_NOTICES.md"}
    require(f"{system_id}.css" not in expected, "system stylesheet conflicts with tokens.css")
    expected.add(f"{system_id}.css")
    require(files.keys() == expected | {"release.json"}, "missing or unexpected dist file")
    hashes = release["sha256"]
    require(isinstance(hashes, dict) and hashes.keys() == expected, "invalid release file list")
    for name in expected:
        require(digest(files[name]) == hashes[name], f"SHA-256 mismatch: {name}")

    for name in ("tokens.json", "custom-elements.json"):
        document(files[name], name)
    catalog = document(files["catalog.json"], "catalog.json")
    require(type(catalog["schemaVersion"]) is int and catalog["schemaVersion"] == 1, "invalid catalog schema")
    require(isinstance(catalog["components"], dict) and catalog["components"], "invalid catalog components")
    for field in ("systemId", "label", "name", "version"):
        require(catalog[field] == release[field], f"catalog mismatch: {field}")
    return {"id": system_id, "label": release["label"], "name": release["name"],
            "version": version, "sha256": digest(files["release.json"])}


def read_package(path, expected_hash):
    data = path.read_bytes()
    require(digest(data) == expected_hash.lower(), "package SHA-256 mismatch")
    # Read only named regular files. Never extract archive paths into the checkout.
    members = {}
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as archive:
        for member in archive:
            name = member.name
            allowed = name in ("package/package.json", "package/README.md") or re.fullmatch(
                r"package/dist/[A-Za-z0-9_-]+\.[A-Za-z]+", name)
            require(member.isfile() and allowed, f"invalid package member: {name}")
            require(name not in members, f"duplicate package member: {name}")
            members[name] = archive.extractfile(member).read()
    package = document(members["package/package.json"], "package.json")
    files = {name.removeprefix(DIST): data for name, data in members.items() if name.startswith(DIST)}
    entry = verify_release(files)
    for field in ("name", "version"):
        require(package[field] == entry[field], f"package mismatch: {field}")
    return entry, files


def installed():
    releases = {}
    for system in ROOT.iterdir():
        require(not system.is_symlink(), f"unexpected symlink: {system}")
        if not system.is_dir() or system.name == "__pycache__":
            continue
        for directory in system.iterdir():
            identity = key(system.name, directory.name)
            require(not directory.is_symlink() and directory.is_dir(), f"invalid directory: {directory}")
            files = {}
            for path in directory.iterdir():
                require(not path.is_symlink() and path.is_file(), f"invalid file: {path}")
                files[path.name] = path.read_bytes()
            entry = verify_release(files)
            require(identity == (entry["id"], entry["version"]), f"release path mismatch: {directory}")
            releases[identity] = entry
    return releases


def verified_registry(bootstrap=False):
    releases = installed()
    if bootstrap and not REGISTRY.exists() and not releases:
        return {"schemaVersion": 1, "default": None, "systems": []}
    registry = document(REGISTRY.read_bytes(), "registry.json")
    require(type(registry["schemaVersion"]) is int and registry["schemaVersion"] == 1, "invalid registry schema")
    require(isinstance(registry["systems"], list), "invalid systems")
    for entry in registry["systems"]:
        identity = key(entry["id"], entry["version"])
        require(releases.pop(identity, None) == entry, f"duplicate or mismatched release: {identity}")
    require(not releases, f"unregistered releases: {list(releases)}")
    default = registry["default"]
    require(any(default == {"id": s["id"], "version": s["version"]} for s in registry["systems"]),
            "unknown default release")
    verify_themes(registry)
    return registry


def update(path, expected_hash, make_default, document_theme):
    entry, files = read_package(path, expected_hash)
    registry = verified_registry(bootstrap=True)
    selection = {"id": entry["id"], "version": entry["version"]}
    directory = ROOT / entry["id"] / entry["version"]
    new_release = not directory.exists()
    if new_release:
        registry["systems"].append(entry)
    else:
        require(entry in registry["systems"], f"immutable release: {directory}")
        if ((not make_default or selection == registry["default"])
                and (not document_theme or selection == registry.get("documentTheme"))):
            return
    if make_default or registry["default"] is None:
        registry["default"] = selection
    if document_theme:
        registry["documentTheme"] = selection
    verify_themes(registry, ((entry["id"], entry["version"]), files["catalog.json"]))

    with tempfile.TemporaryDirectory(dir=ROOT) as temp:
        staged = Path(temp) / REGISTRY.name
        staged.write_text(json.dumps(registry, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        if new_release:
            dist = Path(temp) / "dist"
            dist.mkdir()
            for name, content in files.items():
                (dist / name).write_bytes(content)
            directory.parent.mkdir(exist_ok=True)
            dist.rename(directory)
        staged.replace(REGISTRY)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--check", action="store_true")
    action.add_argument("--package", type=Path)
    parser.add_argument("--sha256", help="expected SHA-256 of the .tgz")
    parser.add_argument("--default", action="store_true", help="select this release as the default")
    parser.add_argument("--document-theme", action="store_true", help="use this release for new design documents")
    args = parser.parse_args()
    if args.check and (args.sha256 is not None or args.default or args.document_theme):
        parser.error("--check takes no update options")
    if args.package and not args.sha256:
        parser.error("--package requires --sha256")
    try:
        if args.check:
            verified_registry()
        else:
            update(args.package, args.sha256, args.default, args.document_theme)
    except (OSError, EOFError, tarfile.TarError, ValueError, TypeError, KeyError) as error:
        parser.exit(1, f"design systems: {error}\n")


if __name__ == "__main__":
    main()
