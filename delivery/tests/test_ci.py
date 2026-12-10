import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest


DELIVERY = Path(__file__).resolve().parents[1]
BLOG = "notion-blog"
SCRAPER = "scraping-platform"


class CiTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.apps = {
            BLOG: {"capabilities": ["architecture-tests", "thymeleaf-kit", "postgres-test-support"],
                   "javaImageVersion": "25.0.5.1_2", "imageRepository": "apps/notion-blog"},
            SCRAPER: {"capabilities": ["architecture-tests", "thymeleaf-kit"],
                      "javaImageVersion": "25", "imageRepository": "apps/scraping-platform"},
        }
        self.write("delivery/apps.json", json.dumps(self.apps))
        self.git("init", "-q")
        for app in self.apps:
            self.write(f"apps/{app}/source.kt", app)
        self.base = self.commit()

    def write(self, path, content):
        file = self.root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(content)

    def git(self, *args):
        return subprocess.check_output([
            "git", "-c", "user.name=CI", "-c", "user.email=ci@example.invalid",
            "-c", "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null", *args,
        ], cwd=self.root, text=True).strip()

    def commit(self):
        self.git("add", "-A")
        self.git("commit", "-qm", "fixture")
        return self.git("rev-parse", "HEAD")

    def cli(self, *args, check=True):
        return subprocess.run([sys.executable, DELIVERY / "ci.py", *args], cwd=self.root,
                              capture_output=True, text=True, check=check)

    def select(self, base, head, event="push"):
        result = self.cli("select", "--event", event, "--base", base, "--head", head)
        return [row["app"] for row in json.loads(result.stdout)]

    def test_app_changes_and_deletions_use_both_push_endpoints(self):
        base = self.base
        for app in self.apps:
            (self.root / f"apps/{app}/source.kt").unlink()
            head = self.commit()
            self.assertEqual(self.select(base, head), [app])
            base = head

    def test_move_between_apps_selects_the_old_and_new_owners(self):
        src = self.root / f"apps/{BLOG}/source.kt"
        src.rename(self.root / f"apps/{SCRAPER}/renamed with\na newline.kt")
        self.assertEqual(self.select(self.base, self.commit()), [BLOG, SCRAPER])

    def test_pull_request_uses_merge_base_even_if_the_target_advanced(self):
        self.write(f"apps/{SCRAPER}/target.kt", "only on main")
        main = self.commit()
        self.git("checkout", "-qb", "feature", self.base)
        self.write(f"apps/{BLOG}/feature.kt", "only on PR")
        head = self.commit()
        self.assertEqual(self.select(main, head, "pull_request"), [BLOG])
        self.assertEqual(self.select(main, head, "push"), [BLOG, SCRAPER])

    def test_manual_first_push_and_missing_base_select_all_apps(self):
        for base, event in [("", "push"), ("0" * 40, "push"), ("f" * 40, "push"),
                            (self.base, "workflow_dispatch")]:
            with self.subTest(base=base, event=event):
                self.assertEqual(self.select(base, self.base, event), [BLOG, SCRAPER])
        self.assertEqual(self.select(self.base, self.base), [])

    def test_capability_consumers_and_a_third_app_are_discovered_from_the_manifest(self):
        self.apps["third"] = {"capabilities": ["architecture-tests"], "javaImageVersion": "25",
                              "imageRepository": "services/third"}
        self.write("delivery/apps.json", json.dumps(self.apps))
        base = self.commit()
        all_apps = [BLOG, SCRAPER, "third"]
        cases = {
            "apps/third/src/Main.kt": ["third"],
            "platform/thymeleaf-kit/templates/shared.html": [BLOG, SCRAPER],
            "platform/postgres-test-support/build.gradle.kts": [BLOG],
            "platform/architecture-tests/check.kt": all_apps,
            "platform/quality-rules/check.kt": all_apps,
            "platform/unknown/check.kt": all_apps,
            "README.md": all_apps,
            "delivery/Dockerfile": all_apps,
            "build-logic/build.gradle.kts": all_apps,
        }
        for path, expected in cases.items():
            with self.subTest(path=path):
                self.write(path, "change")
                head = self.commit()
                self.assertEqual(self.select(base, head), expected)
                base = head

    def test_untrusted_app_names_and_image_versions_cannot_be_passed_to_actions(self):
        self.assertNotEqual(self.cli("image-context", "../outside", "image", check=False).returncode, 0)
        for row in [
            {"../elsewhere": self.apps[BLOG]},
            {"x\noutput=surprise": self.apps[BLOG]},
            {BLOG: {**self.apps[BLOG], "javaImageVersion": "25\nBAD=value"}},
            {BLOG: {**self.apps[BLOG], "imageRepository": "image:tag\nother"}},
        ]:
            self.write("delivery/apps.json", json.dumps(row))
            result = self.cli("select", "--event", "workflow_dispatch", check=False)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(result.stdout)

    def test_each_new_context_contains_only_its_jar_and_the_trust_build_inputs(self):
        for path in ["Dockerfile", ".dockerignore", "security/RuntimeTrust.java"]:
            target = self.root / "delivery" / path
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(DELIVERY / path, target)
        for app in self.apps:
            self.write(f"apps/{app}/build/libs/application.jar", app)
            self.write(f"apps/{app}/build/libs/plain.jar", "other jar")
            self.write(f"apps/{app}/node_modules/tool.js", "dev tooling")
        for app, settings in self.apps.items():
            context = self.root / app
            result = self.cli("image-context", app, context)
            self.assertEqual(result.stdout.strip(), settings["javaImageVersion"])
            self.assertCountEqual([path.name for path in context.iterdir()],
                                  ["application.jar", "RuntimeTrust.java", "Dockerfile", ".dockerignore"])
            self.assertEqual((context / "application.jar").read_text(), app)
            self.assertEqual((context / "RuntimeTrust.java").read_bytes(), (DELIVERY / "security/RuntimeTrust.java").read_bytes())
            self.assertNotEqual(self.cli("image-context", app, context, check=False).returncode, 0)
        jar = self.root / f"apps/{BLOG}/build/libs/application.jar"
        jar.unlink()
        jar.symlink_to(self.root / f"apps/{SCRAPER}/build/libs/application.jar")
        self.assertNotEqual(self.cli("image-context", BLOG, "mixed", check=False).returncode, 0)
        self.assertFalse((self.root / "mixed").exists())
