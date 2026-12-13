"""Render the local stylesheets consumed by the kit and Vite. Requires only Python 3."""
import argparse
from itertools import product
import json
import math
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[2]
SYSTEMS = ROOT / "platform/design-systems"
KIT = Path("platform/thymeleaf-kit/src/main/resources/static/ui/tokens.css")
REACT = Path("apps/agent-docs/frontend/src/adapters/inbound/ui/styles/tokens.css")

# Existing names are a consumer contract. Keep component styling out of this mapping.
UI = {
    "ui-bg": "surface", "ui-surface": "paper", "ui-hover": "wash",
    "ui-text": "ink", "ui-text-muted": "muted", "ui-line": "line", "ui-edge": "edge",
    "ui-accent": "action", "ui-on-accent": "on-action", "ui-focus": "focus",
    "ui-success-bg": "ok-bg", "ui-success-text": "ok",
    "ui-warning-bg": "warn-bg", "ui-warning-text": "warn",
    "ui-danger-bg": "danger-bg", "ui-danger-text": "danger",
    "ui-font-sans": "font-sans", "ui-font-mono": "font-mono", "ui-font-serif": "font-serif",
    "ui-radius": "radius-control",
}
DOCS = {
    "bg": "paper", "bg-sunken": "surface", "bg-elevated": "paper",
    "bg-hover": "wash", "bg-active": "wash",
    "text": "ink", "text-muted": "muted", "text-faint": "muted",
    "border": "line", "border-strong": "edge", "focus": "focus", "link": "action",
    "danger": "danger", "danger-bg": "danger-bg", "warning": "warn", "warning-bg": "warn-bg",
    "agent": "agent", "agent-bg": "agent-bg", "comment-mark": "mark", "comment-mark-active": "mark-active",
    "status-draft": "muted", "status-draft-bg": "surface",
    "status-review": "warn", "status-review-bg": "warn-bg",
    "status-confirmed": "ok", "status-confirmed-bg": "ok-bg",
    "diff-added": "ok", "diff-added-bg": "ok-bg", "diff-modified": "warn", "diff-modified-bg": "warn-bg",
    "diff-removed": "danger", "diff-removed-bg": "danger-bg",
    "radius": "radius-group", "radius-small": "radius-control", "reading-width": "measure-document",
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique_object(pairs):
    result = {}
    for name, value in pairs:
        require(name not in result, f"duplicate key: {name}")
        result[name] = value
    return result


def fields(group, values, names):
    require(isinstance(values, dict), f"expected object: {group}")
    changes = set(names.split()) ^ values.keys()
    require(not changes, f"{group}: missing or unknown roles: {sorted(changes)}")


def luminance(color):
    channels = (int(color[i:i + 2], 16) / 255 for i in (1, 3, 5))
    linear = (c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in channels)
    return sum(c * w for c, w in zip(linear, (0.2126, 0.7152, 0.0722)))


def check_contrast(colors, foregrounds, backgrounds, minimum):
    for foreground, background in product(foregrounds.split(), backgrounds.split()):
        for i, mode in enumerate(("light", "dark")):
            low, high = sorted(luminance(colors[name][i]) for name in (foreground, background))
            ratio = (high + 0.05) / (low + 0.05)
            require(ratio >= minimum, f"{mode} {foreground}/{background}: {ratio:.4f} < {minimum}")


def css_hex(color):
    return "#" + color[1::2] if color[1::2] == color[2::2] else color


def color_values(colors):
    fields("color", colors, "paper surface ink muted line edge action on-action wash focus "
           "ok ok-bg warn warn-bg danger danger-bg agent agent-bg mark mark-active")
    result = {}
    for role, pair in colors.items():
        require(isinstance(pair, list) and len(pair) == 3, f"{role}: expected light, dark and usage")
        light, dark, usage = pair
        require(isinstance(usage, str) and usage.strip(), f"{role}: missing usage")
        require(all(isinstance(c, str) and re.fullmatch("#[0-9a-f]{6}", c) for c in (light, dark)),
                f"{role}: expected two lowercase #rrggbb colors")
        result[role] = f"light-dark({css_hex(light)}, {css_hex(dark)})"
    check_contrast(colors, "ink muted action ok warn danger agent", "paper surface wash", 4.5)
    check_contrast(colors, "on-action", "action", 4.5)
    check_contrast(colors, "ink", "mark mark-active", 4.5)
    for role in ("ok", "warn", "danger", "agent"):
        check_contrast(colors, f"ink {role} muted action", f"{role}-bg", 4.5)
    check_contrast(colors, "edge focus", "paper surface wash ok-bg warn-bg danger-bg agent-bg", 3)
    return result


def type_values(styles):
    fields("type", styles, "feature heading section reading editor ui label mono")
    result = {}
    for role, style in styles.items():
        require(isinstance(style, list) and len(style) == 4, f"type.{role}: expected size, leading, weight and usage")
        size, leading, weight, usage = style
        require(type(size) is int and size > 0, f"type.{role}: invalid size")
        require(type(leading) in (int, float) and math.isfinite(leading) and leading >= size,
                f"type.{role}: invalid leading")
        require(type(weight) is int and 1 <= weight <= 1000, f"type.{role}: invalid weight")
        require(isinstance(usage, str) and usage.strip(), f"type.{role}: missing usage")
        result[f"{role}-size"] = f"{size / 16:g}rem"
        # Keep non-terminating ratios precise within the kit's four-decimal limit.
        ratio = leading / size
        result[f"{role}-leading"] = f"{ratio:g}" if round(ratio, 4) == ratio else f"calc({leading} / {size})"
        result[f"{role}-weight"] = weight
    return result


def text_values(fonts, wrap):
    fields("font", fonts, "sans mono serif")
    fields("wrap", wrap, "title-break prose-break prose-line-break overflow-wrap")
    result = {}
    for role, fallback in (("sans", "sans-serif"), ("mono", "monospace"), ("serif", "serif")):
        stack = fonts[role]
        require(isinstance(stack, list) and stack and stack[-1] == fallback, f"font.{role}: expected {fallback}")
        require(all(isinstance(f, str) and re.fullmatch(r"[-a-zA-Z][a-zA-Z0-9 -]*", f) for f in stack),
                f"font.{role}: expected local font names")
        result[f"font-{role}"] = ", ".join(f'"{f}"' if " " in f or not f.islower() else f for f in stack)
    for role in ("title-break", "prose-break"):
        require(wrap[role] in ("normal", "keep-all"), f"wrap.{role}: invalid word break")
    require(wrap["prose-line-break"] in ("strict", "normal"), "invalid prose-line-break")
    require(wrap["overflow-wrap"] in ("normal", "anywhere"), "invalid overflow-wrap")
    return {**result, **wrap}


def kebab(name):
    return re.sub(r"[A-Z]", lambda m: "-" + m[0].lower(), name)


def dimensions(data):
    spaces = data["space"]
    require(isinstance(spaces, list) and all(type(n) is int and n > 0 and n % 4 == 0 for n in spaces)
            and spaces == sorted(set(spaces)) and set(spaces) >= {4, 8, 12, 16, 20, 24, 32, 40, 48, 64},
            "space: expected the complete ascending 4px scale without duplicates")
    result = {f"space-{n}": f"{n}px" for n in spaces}
    fields("radius", data["radius"], "control group")
    for role, n in data["radius"].items():
        require(type(n) is int and n >= 0, f"radius.{role}: invalid radius")
        result[f"radius-{role}"] = f"{n}px"
    interaction = data["interaction"]
    minimum = {"focusWidth": 2, "focusOffset": 1, "compactMin": 32, "touchMin": 44, "stateMs": 0}
    fields("interaction", interaction, " ".join(minimum))
    for key, n in interaction.items():
        require(type(n) is int and n >= minimum[key], f"interaction.{key}: expected at least {minimum[key]}")
        result[kebab(key)] = f"{n}ms" if key == "stateMs" else f"{n}px"
    require(interaction["touchMin"] >= interaction["compactMin"], "touchMin must be at least compactMin")
    fields("measure", data["measure"], "blogFallback blog document wideTableFrom navigationFrom sideNoteFrom")
    for key, value in data["measure"].items():
        unit = "ic" if key == "blog" else "px"
        require(isinstance(value, str) and re.fullmatch("[1-9][0-9]*" + unit, value), f"measure.{key}: expected {unit}")
        result[f"measure-{kebab(key)}"] = value
    return result


def render(values, release, *, kit):
    aliases, indent = (UI, "    ") if kit else (DOCS, "  ")
    lines = [f"/* Generated by platform/design-tokens/generate.py from {release}. */", ":root {"]
    if kit:
        lines += ["    color-scheme: light dark;", ""]
    for role, value in values.items():
        lines.append(f"{indent}--hl-{role}: {value};")
    for name, role in aliases.items():
        require(role in values, f"unknown alias target: {name} / {role}")
        lines.append(f"{indent}--{name}: var(--hl-{role});")
    css = "\n".join([*lines, "}", ""])
    return css if kit else css.replace('"', "'")


def read_json(path):
    require(path.resolve() == path and path.is_file(), f"expected a regular file: {path.relative_to(ROOT)}")
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_object)


def default_release():
    registry = read_json(SYSTEMS / "registry.json")
    require(isinstance(registry, dict) and type(registry.get("schemaVersion")) is int
            and registry["schemaVersion"] == 1, "unsupported design system registry version")
    default = registry.get("default")
    fields("registry.default", default, "id version")
    system, version = default["id"], default["version"]
    require(isinstance(system, str) and re.fullmatch(r"[a-z][a-z0-9]*(?:-[a-z0-9]+)*", system),
            "invalid registry.default.id")
    require(isinstance(version, str) and re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", version),
            "invalid registry.default.version")
    systems = registry.get("systems")
    require(isinstance(systems, list) and all(isinstance(s, dict) for s in systems), "invalid registry.systems")
    matches = sum(s.get("id") == system and s.get("version") == version for s in systems)
    require(matches == 1, f"expected one registered release: {system}@{version}")
    return system, version


def outputs():
    system, version = default_release()
    data = read_json(SYSTEMS / system / version / "tokens.json")
    fields("tokens", data, "version color type font wrap space radius interaction measure")
    require(type(data["version"]) is int and data["version"] == 1, "unsupported design token version")
    values = {**color_values(data["color"]), **type_values(data["type"]),
              **text_values(data["font"], data["wrap"]), **dimensions(data)}
    release = f"{system}@{version}"
    return {KIT: render(values, release, kit=True), REACT: render(values, release, kit=False)}


def check_react_import():
    css = (ROOT / REACT.with_name("global.css")).read_text(encoding="utf-8")
    css = re.sub(r"/\*.*?\*/", "", css, flags=re.S).lstrip()
    imports = re.findall(r"""@import\s+['"]\./tokens\.css['"]\s*;""", css)
    require(len(imports) == 1 and css.startswith(imports[0]), "global.css must import ./tokens.css once at the top")
    for name in re.findall(r"--([\w-]+)\s*:", css):
        require(name not in DOCS and not name.startswith("hl-"), f"global.css overrides generated --{name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--check", action="store_true", help="verify both checked-in stylesheets without writing")
    action.add_argument("--write", action="store_true", help="regenerate both stylesheets")
    args = parser.parse_args()
    for path, css in outputs().items():
        target = ROOT / path
        require(target.resolve() == target, f"expected a regular file: {path}")
        current = target.read_bytes() if target.is_file() else None
        generated = css.encode()
        if args.check:
            require(current is not None, f"missing generated file: {path}")
            require(current == generated, f"stale generated file: {path}. Run python3 platform/design-tokens/generate.py --write")
        elif current != generated:
            target.write_bytes(generated)
    if args.check:
        check_react_import()


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, OverflowError) as error:
        raise SystemExit(str(error)) from error
