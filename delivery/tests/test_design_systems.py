"""Exercise the public importer against npm-style archives and checked-in releases."""
import hashlib
import io
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
SYNC = ROOT / "platform/design-systems/sync.py"


def digest(data):
    return hashlib.sha256(data).hexdigest()


def encoded(value):
    return json.dumps(value).encode()


def package(system="home", version="1.0.0", content=b"export {}", catalog_changes=None):
    metadata = {"name": f"@example/{system}", "version": version}
    release = {**metadata, "systemId": system, "label": system.title()}
    catalog = {**release, "schemaVersion": 1, "components": {"home-button": {}}, **(catalog_changes or {})}
    files = {
        "index.js": content, "flow.js": b"export {}", f"{system}.css": b"button {}",
        "tokens.json": b"{}", "tokens.css": b":root {}", "catalog.json": encoded(catalog),
        "custom-elements.json": b"{}", "THIRD_PARTY_NOTICES.md": b"Notices",
    }
    release["sha256"] = {name: digest(data) for name, data in files.items()}
    files["release.json"] = encoded(release)
    members = {"package/package.json": encoded(metadata), "package/README.md": b"Example"}
    members.update({f"package/dist/{name}": data for name, data in files.items()})
    return members


class ShippedSystems(unittest.TestCase):
    def test_checked_in_releases(self):
        subprocess.run([sys.executable, SYNC, "--check"], check=True)

    def test_every_theme_covers_the_existing_wire_definitions_and_pinned_components(self):
        registry = json.loads((SYNC.parent / "registry.json").read_text())
        path = ROOT / "apps/agent-docs/frontend/src/domain/flow/wireComponentTemplates.json"
        templates = json.loads(path.read_text())
        catalogs = [json.loads((SYNC.parent / row["id"] / row["version"] / "catalog.json").read_text())
                    for row in registry["systems"]]
        themes = [c for c in catalogs if c.get("themeContract") == 1]
        self.assertGreaterEqual(len(themes), 2)
        for theme in themes:
            self.assertEqual(set(templates), set(theme["elements"]))
            for old in catalogs:
                if "themeContract" not in old:
                    for tag, spec in old["components"].items():
                        self.assertEqual(spec, theme["components"][tag])
            for kind, template in templates.items():
                entry = theme["elements"][kind]
                declared = {prop["id"] for prop in template["props"]}
                required = {key for key, rule in entry["props"].items() if rule.get("optional") is not True}
                self.assertTrue(required | set(entry.get("slots", {})) <= declared)
                self.assertTrue(declared <= set(entry["props"]) | set(entry.get("slots", {})))
                for prop in template["props"]:
                    if prop["type"] == "choice":
                        self.assertEqual({item["id"] for item in prop["choices"]},
                                         {item["value"] for item in entry["props"][prop["id"]]["options"]})

    def test_writable_releases_share_the_catalog_and_keep_pinned_versions(self):
        registry = json.loads((SYNC.parent / "registry.json").read_text())
        self.assertEqual(registry["default"], {"id": "homelab", "version": "0.2.0"})
        self.assertEqual(registry["documentTheme"], {"id": "homelab", "version": "0.4.0"})
        systems = {(s["id"], s["version"]) for s in registry["systems"]}
        self.assertTrue({("homelab", "0.2.0"), ("minimal", "0.1.0"), ("homelab", "0.3.0"),
                         ("minimal", "0.2.0"), ("homelab", "0.4.0"), ("minimal", "0.3.0")} <= systems)
        home = json.loads((SYNC.parent / "homelab/0.4.0/catalog.json").read_text())
        minimal = json.loads((SYNC.parent / "minimal/0.3.0/catalog.json").read_text())
        for field in ("elements", "components", "primitives", "sizing"):
            self.assertEqual(home[field], minimal[field])
        role = home["elements"]["text"]["props"]["role"]
        self.assertIs(role["optional"], True)
        self.assertEqual((role["type"], role["initial"]), ("enum", "normal"))
        self.assertEqual([choice["value"] for choice in role["options"]],
                         "normal hl-brand hl-title hl-mid hl-body hl-sub hl-label hl-mono hl-id hl-pending "
                         "hl-good hl-retry hl-fail".split())
        self.assertEqual(len(home["components"]), 11)
        self.assertEqual(len(home["elements"]), 16)
        self.assertEqual(len(home["primitives"]), 10)
        self.assertEqual(home["sizing"], ["hug", "fill", "fixed", "percent"])


class PackageImport(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "design-systems"
        self.root.mkdir()
        shutil.copyfile(SYNC, self.root / "sync.py")
        self.registry = self.root / "registry.json"
        self.archive = self.root.parent / "package.tgz"

    def run_cli(self, *args, error=None):
        result = subprocess.run([sys.executable, self.root / "sync.py", *args], text=True, capture_output=True)
        if error is None:
            self.assertEqual(result.returncode, 0, result.stderr)
        else:
            self.assertNotEqual(result.returncode, 0)
            self.assertIn(error, result.stderr)

    def install(self, members, *options, error=None, extra=(), sha256=None):
        with tarfile.open(self.archive, "w:gz") as archive:
            for name, data in [*members.items(), *extra]:
                member = tarfile.TarInfo(name)
                if data is None:
                    member.type = tarfile.SYMTYPE
                    member.linkname = "../outside"
                    archive.addfile(member)
                else:
                    member.size = len(data)
                    archive.addfile(member, io.BytesIO(data))
        checksum = sha256 or digest(self.archive.read_bytes())
        self.run_cli("--package", self.archive, "--sha256", checksum, *options, error=error)

    def test_preserves_releases_and_switches_default_only_on_request(self):
        home = package()
        other = package("paper-2")
        self.install(home)
        self.install(other)
        self.install(package(version="1.1.0", content=b"export const next = true"))
        self.run_cli("--check")
        registry = json.loads(self.registry.read_text())
        self.assertEqual(registry["default"], {"id": "home", "version": "1.0.0"})
        self.assertEqual(len(registry["systems"]), 3)
        self.assertEqual(registry["systems"][0]["sha256"], digest(home["package/dist/release.json"]))
        original = self.root / "home/1.0.0"
        self.assertEqual({f"package/dist/{p.name}": p.read_bytes() for p in original.iterdir()},
                         {k: v for k, v in home.items() if k.startswith("package/dist/")})
        before = self.registry.read_bytes()
        self.install(home)
        self.assertEqual(self.registry.read_bytes(), before)
        self.install(other, "--default")
        self.assertEqual(json.loads(self.registry.read_text())["default"], {"id": "paper-2", "version": "1.0.0"})
        self.run_cli("--check")

    def test_valid_package_cannot_replace_existing_version(self):
        self.install(package())
        before = self.registry.read_bytes()
        self.install(package(content=b"replacement"), "--default", error="immutable release")
        self.assertEqual(self.registry.read_bytes(), before)
        self.assertEqual((self.root / "home/1.0.0/index.js").read_bytes(), b"export {}")
        self.run_cli("--check")

    def test_document_theme_selection_and_rejection_are_independent_of_app_tokens(self):
        self.install(package())
        common = {"themeContract": 1, "elements": {"button": {"label": "버튼"}}}
        self.install(package("seaside", catalog_changes=common), "--document-theme")
        cloud = package("cloud", catalog_changes=common)
        self.install(cloud)
        self.install(cloud, "--document-theme")
        state = json.loads(self.registry.read_text())
        self.assertEqual(state["default"]["id"], "home")
        self.assertEqual(state["documentTheme"], {"id": "cloud", "version": "1.0.0"})
        self.install(package(), "--document-theme", error="unknown default document theme")
        incompatible = {**common, "components": {"other": {}}}
        self.install(package("bad", catalog_changes=incompatible), error="incompatible document theme")
        self.assertFalse((self.root / "bad").exists())
        self.assertEqual(json.loads(self.registry.read_text()), state)
        self.run_cli("--check")

    def test_only_matching_complete_catalogs_can_be_selected(self):
        common = {"themeContract": 1, "elements": {"button": {"label": "버튼"}}}
        legacy = package("old", catalog_changes=common)
        self.install(legacy, "--document-theme")
        primitives = {name: {"label": name} for name in
                      "box text icon image group shape vector boolean mask instance".split()}
        primitives["shape"]["shapes"] = ["rect", "ellipse", "arc", "line", "polygon", "star"]
        current = {**common, "primitives": primitives, "sizing": ["hug", "fill", "fixed", "percent"]}
        self.install(package(catalog_changes=current), "--document-theme")
        before = self.registry.read_bytes()
        for changes, message in [
            ({"primitives": {}}, "invalid design primitives"),
            ({"primitives": {**primitives, "extra": {}}}, "invalid design primitives"),
            ({"primitives": {**primitives, "image": {"label": ""}}}, "invalid primitive"),
            ({"primitives": {**primitives, "image": {"label": "other"}}}, "incompatible primitive catalog"),
            ({"primitives": {**primitives, "shape": {"label": "x", "shapes": ["rect"]}}}, "invalid design shapes"),
            ({"sizing": ["fixed"]}, "invalid design sizing"),
        ]:
            self.install(package("bad", catalog_changes={**current, **changes}), error=message)
        self.install(package("bad", catalog_changes={**common, "primitives": primitives}), error="invalid design sizing")
        self.install(legacy, "--document-theme", error="unknown default document theme")
        self.assertEqual(self.registry.read_bytes(), before)
        self.assertFalse((self.root / "bad").exists())
        self.run_cli("--check")

    def test_archived_themes_allow_only_optional_prop_additions_and_active_themes_must_match(self):
        catalog = json.loads((SYNC.parent / "homelab/0.4.0/catalog.json").read_text())
        active = {key: catalog[key] for key in ("components", "elements", "themeContract", "primitives", "sizing")}
        old = json.loads((SYNC.parent / "homelab/0.3.0/catalog.json").read_text())
        archived = {key: old[key] for key in ("components", "elements", "themeContract")}
        self.install(package("old", catalog_changes=archived), "--document-theme")
        before = self.registry.read_bytes()
        for path, value in [
            (("elements", "text", "props", "role", "optional"), False),
            (("elements", "text", "props", "role", "optional"), 1),
            (("elements", "text", "props", "value", "optional"), True),
            (("elements", "text", "props", "label", "type"), "boolean"),
            (("elements", "text", "label"), "other"),
            (("elements", "text", "example"), {}),
            (("elements", "image", "slots"), {}),
            (("elements", "button", "props", "look", "options"), []),
            (("components", "wa-button", "content"), "none"),
        ]:
            with self.subTest(path=path, value=value):
                changed = json.loads(encoded(active))
                target = changed
                for key in path[:-1]:
                    target = target[key]
                target[path[-1]] = value
                self.install(package("bad", catalog_changes=changed), "--document-theme", error="incompatible document theme")
                self.assertEqual(self.registry.read_bytes(), before)
                self.assertFalse((self.root / "bad").exists())
        self.install(package("home", catalog_changes=active), "--document-theme")
        self.install(package("cloud", catalog_changes=active))
        # A later archived release must not bypass the same check by changing registration order.
        self.install(package("archive", catalog_changes=archived))
        before = self.registry.read_bytes()
        for change in ("remove", "rename", "number", "extend"):
            changed = json.loads(encoded(active))
            props = changed["elements"]["text"]["props"]
            if change == "remove":
                del props["role"]
            elif change == "rename":
                props["role"]["label"] = "different"
            elif change == "number":
                props["role"]["optional"] = 1
            else:
                props["role"]["options"].append({"value": "new", "label": "new"})
            self.install(package("bad", catalog_changes=changed), error="incompatible document theme")
            self.assertEqual(self.registry.read_bytes(), before)
        self.run_cli("--check")

    def test_package_requires_a_pin_and_check_never_updates(self):
        self.run_cli("--package", self.archive, error="requires --sha256")
        self.run_cli("--check", "--default", error="takes no update options")
        self.run_cli("--check", "--sha256", "0" * 64, error="takes no update options")
        self.assertFalse(self.registry.exists())

    def test_hashes_and_metadata_are_checked_before_writing(self):
        self.install(package(), sha256="0" * 64, error="package SHA-256 mismatch")
        self.install({**package(), "package/dist/flow.js": b"bad"}, error="SHA-256 mismatch: flow.js")
        self.install({**package(), "package/package.json": b'{"name":"wrong"}'}, error="package mismatch")
        self.install(package(catalog_changes={"label": "other"}), error="catalog mismatch")
        self.install(package(version="1.02.0"), error="invalid version")
        self.install(package(version="../outside"), error="invalid version")
        self.install(package("bad--name"), error="invalid system id")
        self.install({**package(), "package/dist/release.json": b'{"name":1,"name":2}'}, error="duplicate JSON key")
        self.assertEqual(list(self.root.iterdir()), [self.root / "sync.py"])

    def test_rejects_unsafe_duplicate_unlisted_and_missing_files(self):
        self.install(package(), extra=[("package/dist/../../outside", b"bad")], error="invalid package member")
        self.install(package(), extra=[("package/dist/link.js", None)], error="invalid package member")
        self.install(package(), extra=[("package/dist/index.js", b"bad")], error="duplicate package member")
        self.install(package(), extra=[("package/dist/extra.js", b"bad")], error="unexpected dist file")
        missing = package()
        del missing["package/dist/index.js"]
        self.install(missing, error="missing or unexpected dist file")
        self.assertFalse((self.root.parent / "outside").exists())
        self.assertEqual(list(self.root.iterdir()), [self.root / "sync.py"])

    def test_check_and_import_do_not_repair_local_drift(self):
        self.install(package())
        path = self.root / "home/1.0.0/index.js"
        path.write_bytes(b"drift")
        self.run_cli("--check", error="SHA-256 mismatch: index.js")
        self.install(package(), error="SHA-256 mismatch: index.js")
        self.assertEqual(path.read_bytes(), b"drift")
        path.unlink()
        path.symlink_to(self.registry)
        self.run_cli("--check", error="invalid file")

    def test_rejects_dangling_default_and_registry_drift(self):
        self.install(package())
        registry = json.loads(self.registry.read_text())
        entry = registry["systems"][0]
        for changes, message in [
            ({"default": {"id": "home", "version": "1.2.0"}}, "unknown default"),
            ({"systems": []}, "unregistered releases"),
            ({"systems": [entry, entry]}, "duplicate or mismatched"),
            ({"systems": [{**entry, "sha256": "0" * 64}]}, "duplicate or mismatched"),
        ]:
            with self.subTest(changes=changes):
                before = encoded({**registry, **changes})
                self.registry.write_bytes(before)
                self.run_cli("--check", error=message)
                self.assertEqual(self.registry.read_bytes(), before)
