"""Exercise the public generator and the files actually shipped by each consumer."""
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
GENERATOR = Path("platform/design-tokens/generate.py")
REGISTRY = Path("platform/design-systems/registry.json")
KIT = Path("platform/thymeleaf-kit")
UI = KIT / "src/main/resources/static/ui/tokens.css"
DOCS = Path("apps/agent-docs/frontend/src/adapters/inbound/ui/styles/tokens.css")
GLOBAL = DOCS.with_name("global.css")


def default_source():
    pin = json.loads((ROOT / REGISTRY).read_text(encoding="utf-8"))["default"]
    source = ROOT / REGISTRY.parent / pin["id"] / pin["version"] / "tokens.json"
    return REGISTRY.parent / source.resolve().relative_to(ROOT / REGISTRY.parent)


def declarations(path):
    css = path.read_text(encoding="utf-8")
    properties = re.findall(r"--([\w-]+):\s*([^;]+);", css)
    if not properties or len(dict(properties)) != len(properties):
        raise AssertionError(f"empty or duplicate properties in {path}")
    return dict(properties)


def colors(values, name):
    target = re.fullmatch(r"var\(--([\w-]+)\)", values[name])
    pair = values[target[1]] if target else values[name]
    light, dark = re.fullmatch(r"light-dark\(#(\w+), #(\w+)\)", pair).groups()
    return ["#" + ("".join(c * 2 for c in code) if len(code) == 3 else code) for code in (light, dark)]


def luminance(code):
    def channel(n):
        x = n / 255
        return ((x + 0.055) / 1.055) ** 2.4 if x > 0.04045 else x / 12.92

    red, green, blue = map(channel, bytes.fromhex(code[1:]))
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue


class ShippedStyles(unittest.TestCase):
    def test_ci_checks_current_files_and_import(self):
        subprocess.run([sys.executable, ROOT / GENERATOR, "--check"], check=True)

    def test_shared_roles_resolve_without_overrides_in_each_consumer(self):
        consumers = [
            (UI, ROOT / app / "src/main/resources/static/app")
            for app in ("apps/notion-blog", "apps/scraping-platform", "samples/architecture")
        ]
        consumers.append((DOCS, ROOT / DOCS.parent.parent))
        for generated, directory in consumers:
            with self.subTest(consumer=directory):
                self.check_references(generated, directory)

    def check_references(self, generated, directory):
        files = set(directory.rglob("*.css")) - {ROOT / generated}
        if generated == UI:
            files.add(ROOT / UI.with_name("components.css"))
        css = "\n".join(file.read_text(encoding="utf-8") for file in files)
        css = re.sub(r"/\*.*?\*/", "", css, flags=re.S)
        references = set(re.findall(r"var\(\s*--((?:hl|ui)-[\w-]+)", css))
        local = set(re.findall(r"--((?:hl|ui)-[\w-]+)\s*:", css))
        self.assertTrue(references)
        self.assertEqual(references - declarations(ROOT / generated).keys() - local, set())
        self.assertFalse(any(name.startswith("hl-") for name in local))
        if "scraping-platform" in directory.parts:
            self.assertNotIn("ui-accent", local)

    def test_standalone_kit_export_includes_the_same_css_and_valid_manifest(self):
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run([sys.executable, ROOT / KIT / "scripts/sync-ui-kit.py", "--target", directory], check=True)
            exported = Path(directory) / UI.relative_to(KIT)
            self.assertEqual(exported.read_bytes(), (ROOT / UI).read_bytes())
            self.assertNotRegex(exported.read_text(), r"@import|url\(|@font-face")

    def test_consumers_receive_the_complete_same_roles(self):
        ui, docs = declarations(ROOT / UI), declarations(ROOT / DOCS)
        common = {k: v for k, v in ui.items() if k.startswith("hl-")}
        self.assertEqual(common, {k: v.replace("'", '"') for k, v in docs.items() if k.startswith("hl-")})
        source = json.loads((ROOT / default_source()).read_text(encoding="utf-8"))
        for role, pair in source["color"].items():
            self.assertEqual(colors(common, "hl-" + role), pair[:2])
        for role, (size, leading, weight, _) in source["type"].items():
            self.assertEqual(float(common[f"hl-{role}-size"].removesuffix("rem")) * 16, size)
            value = common[f"hl-{role}-leading"]
            fraction = re.fullmatch(r"calc\(([\d.]+) / (\d+)\)", value)
            ratio = float(fraction[1]) / float(fraction[2]) if fraction else float(value)
            self.assertAlmostEqual(size * ratio, leading)
            self.assertEqual(int(common[f"hl-{role}-weight"]), weight)
        for n in source["space"]:
            self.assertEqual(common[f"hl-space-{n}"], f"{n}px")
        self.assertEqual(common["hl-title-break"], "keep-all")
        self.assertEqual(common["hl-prose-break"], "normal")
        self.assertEqual(common["hl-overflow-wrap"], "anywhere")
        self.assertEqual(ui["ui-line"], "var(--hl-line)")
        self.assertEqual(docs["border"], "var(--hl-line)")
        self.assertEqual(docs["reading-width"], "var(--hl-measure-document)")

    def test_contrast_of_consumer_aliases_in_both_schemes(self):
        ui, docs = declarations(ROOT / UI), declarations(ROOT / DOCS)
        text_pairs = [
            (ui, "ui-text", "ui-bg"), (ui, "ui-text-muted", "ui-surface"),
            (ui, "ui-accent", "ui-hover"), (ui, "ui-on-accent", "ui-accent"),
            (docs, "text", "bg"), (docs, "text-muted", "bg-sunken"), (docs, "text-faint", "bg"),
            (docs, "link", "bg-active"), (docs, "text", "comment-mark"), (docs, "text", "comment-mark-active"),
        ]
        text_pairs.extend((ui, f"ui-{s}-text", f"ui-{s}-bg") for s in ("success", "warning", "danger"))
        text_pairs.extend((docs, s, s + "-bg") for s in (
            "agent", "warning", "danger", "status-draft", "status-review", "status-confirmed",
            "diff-added", "diff-modified", "diff-removed",
        ))
        controls = [
            (ui, "ui-focus", "ui-bg"), (ui, "ui-edge", "ui-surface"),
            (docs, "focus", "bg-active"), (docs, "border-strong", "bg"),
        ]
        self.assert_contrast(text_pairs, 4.5)
        self.assert_contrast(controls, 3)

    def assert_contrast(self, pairs, threshold):
        for values, fg, bg in pairs:
            for a, b in zip(colors(values, fg), colors(values, bg)):
                low, high = sorted(map(luminance, (a, b)))
                self.assertGreaterEqual((high + 0.05) / (low + 0.05), threshold, (fg, bg, a, b))


class GeneratorFailures(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.source = default_source()
        for file in (GENERATOR, REGISTRY, self.source, UI, DOCS, GLOBAL):
            (self.root / file).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / file, self.root / file)

    def reject(self, message):
        result = subprocess.run([sys.executable, GENERATOR, "--check"], cwd=self.root, text=True, capture_output=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn(message, result.stderr)

    def test_registry_selects_exact_release_for_both_consumers(self):
        registry = json.loads((self.root / REGISTRY).read_text())
        pin = {"id": "test-2", "version": "1.0.3"}
        registry["systems"].extend([pin, {**pin, "version": "1.0.4"}])
        registry["default"] = pin
        (self.root / REGISTRY).write_text(json.dumps(registry))
        source = self.root / REGISTRY.parent / "test-2/1.0.3/tokens.json"
        source.parent.mkdir(parents=True)
        data = json.loads((self.root / self.source).read_text())
        data["radius"]["control"] = 15
        source.write_text(json.dumps(data))
        self.reject("stale generated file")
        subprocess.run([sys.executable, GENERATOR, "--write"], cwd=self.root, check=True)
        subprocess.run([sys.executable, GENERATOR, "--check"], cwd=self.root, check=True)
        for path in (UI, DOCS):
            self.assertEqual(declarations(self.root / path)["hl-radius-control"], "15px")
            self.assertIn("test-2@1.0.3", (self.root / path).read_text())

    def test_registry_requires_an_exact_unambiguous_default(self):
        file = self.root / REGISTRY
        registry = json.loads(file.read_text())
        pin = registry["default"]
        for update, message in [
            ({"schemaVersion": True}, "unsupported design system registry version"),
            ({"default": {"id": pin["id"]}}, "registry.default: missing or unknown roles"),
            ({"default": {**pin, "id": "../other"}}, "invalid registry.default.id"),
            ({"default": {**pin, "version": "^1.2.3"}}, "invalid registry.default.version"),
            ({"default": {**pin, "version": "1.02.3"}}, "invalid registry.default.version"),
            ({"systems": None}, "invalid registry.systems"),
            ({"systems": [{**pin, "version": "2.3.4"}]}, "expected one registered release"),
            ({"systems": [pin, pin]}, "expected one registered release"),
        ]:
            with self.subTest(update=update):
                file.write_text(json.dumps({**registry, **update}))
                self.reject(message)
        file.write_text(json.dumps(registry).replace('"default":', '"default": null, "default":'))
        self.reject("duplicate key: default")

    def test_missing_or_linked_snapshot_rejected_even_with_legacy_file(self):
        source = self.root / self.source
        legacy = self.root / GENERATOR.with_name("tokens.json")
        source.rename(legacy)
        self.reject(f"expected a regular file: {self.source}")
        source.symlink_to(legacy)
        self.reject(f"expected a regular file: {self.source}")

    def test_missing_and_stale_generated_files_are_not_repaired_by_check(self):
        for path in (UI, DOCS):
            file = self.root / path
            original = file.read_bytes()
            file.unlink()
            self.reject(f"missing generated file: {path}")
            self.assertFalse(file.exists())
            file.write_bytes(original + b"/* stale */")
            self.reject(f"stale generated file: {path}")
            self.assertEqual(file.read_bytes(), original + b"/* stale */")
            file.write_bytes(original)

    def test_valid_source_change_requires_regenerating_both_files(self):
        data = json.loads((self.root / self.source).read_text())
        data["interaction"]["stateMs"] += 1
        (self.root / self.source).write_text(json.dumps(data))
        self.reject("stale generated file")
        subprocess.run([sys.executable, GENERATOR, "--write"], cwd=self.root, check=True)
        subprocess.run([sys.executable, GENERATOR, "--check"], cwd=self.root, check=True)
        for path in (UI, DOCS):
            self.assertEqual(declarations(self.root / path)["hl-state-ms"], str(data["interaction"]["stateMs"]) + "ms")

    def test_react_cannot_lose_its_import_or_shadow_a_generated_alias(self):
        entry = self.root / GLOBAL
        content = entry.read_text()
        entry.write_text("/* @import './tokens.css'; */")
        self.reject("must import ./tokens.css once")
        entry.write_text(content + "\n:root[data-theme='dark'] { --text: black; }")
        self.reject("overrides generated --text")

    def test_duplicate_key_and_missing_role(self):
        file = self.root / self.source
        data = json.loads(file.read_text())
        file.write_text(json.dumps(data).replace('"ink":', '"ink": null, "ink":'))
        self.reject("duplicate key: ink")
        del data["color"]["focus"]
        file.write_text(json.dumps(data))
        self.reject("color: missing or unknown roles: ['focus']")

    def test_invalid_ranges_and_unsafe_css(self):
        for group, role, value, error in [
            ("type", "label", [13, 12, 400, "label"], "invalid leading"),
            ("type", "editor", [16, 24, 1001, "editor"], "invalid weight"),
            ("interaction", "touchMin", 43, "touchMin: expected at least 44"),
            ("interaction", "compactMin", 48, "at least compactMin"),
            ("interaction", "focusWidth", True, "focusWidth: expected at least 2"),
            ("interaction", "focusWidth", 1, "focusWidth: expected at least 2"),
            ("interaction", "stateMs", -1, "stateMs: expected at least 0"),
            ("measure", "blog", "40px", "expected ic"),
            ("space", 0, 8, "without duplicates"),
            ("space", 0, 3, "4px scale"),
            ("font", "sans", ["url(https://example.invalid)", "sans-serif"], "local font names"),
            ("color", "ink", ["#123456", "#ff00ff;}", "ink"], "#rrggbb"),
        ]:
            with self.subTest(group=group, role=role):
                data = json.loads((ROOT / self.source).read_text())
                data[group][role] = value
                (self.root / self.source).write_text(json.dumps(data))
                self.reject(error)

    def test_contrast_is_checked_for_specific_pairs_in_each_scheme(self):
        for mode, pair, error in [
            (0, {"muted": "#888888", "paper": "#fffefa"}, "light muted/paper"),
            (0, {"muted": "#6363b9", "wash": "#e4f1ea"}, "light muted/wash"),  # 4.49946 rounds to 4.50.
            (1, {"edge": "#171b1d", "paper": "#171b1d"}, "dark edge/paper"),
            (0, {"focus": "#ffffff", "paper": "#fffefa"}, "light focus/paper"),
            (1, {"on-action": "#76dfc7", "action": "#76dfc7"}, "dark on-action/action"),
            (0, {"warn": "#8a4e00", "warn-bg": "#d7c2ac"}, "light warn/warn-bg"),
            (1, {"ink": "#f1f3ed", "mark": "#f1f3ed"}, "dark ink/mark"),
        ]:
            with self.subTest(pair=pair, mode=mode):
                data = json.loads((ROOT / self.source).read_text())
                for role, color in pair.items():
                    data["color"][role][mode] = color
                (self.root / self.source).write_text(json.dumps(data))
                self.reject(error)
