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
AGENT_DOCS = "agent-docs"
CLI_APP = "cli-app"
SAMPLE = "samples/architecture"


def checks(sha, mode="source", *, sample=False, build_logic=False):
    return {"sha": sha, "mode": mode, "sample": sample, "buildLogic": build_logic}


class GitFixture(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.apps = {
            BLOG: {"capabilities": ["thymeleaf-kit", "postgres-test-support"],
                   "javaImageVersion": "25.0.5.1_2", "imageRepository": "apps/notion-blog"},
            SCRAPER: {"capabilities": ["thymeleaf-kit"],
                      "javaImageVersion": "25", "imageRepository": "apps/scraping-platform"},
        }
        self.write("delivery/apps.json", json.dumps(self.apps))
        self.git("init", "-q")
        for app in self.apps:
            self.write(f"apps/{app}/build.gradle.kts", "")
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
        return [row["app"] for row in self.targets(base, head, event)]

    def targets(self, base, head, event="push"):
        result = self.cli("select", "--event", event, "--base", base, "--head", head)
        return json.loads(result.stdout)

    def verification(self, base, head, event="pull_request"):
        result = self.cli("select", "--plan", "--event", event, "--base", base, "--head", head)
        return json.loads(result.stdout)

    def register(self, app, *capabilities):
        self.apps[app] = {
            "capabilities": list(capabilities),
            "javaImageVersion": "25.0.5.1_2", "imageRepository": f"apps/{app}",
        }
        self.write(f"apps/{app}/build.gradle.kts", "")
        self.write("delivery/apps.json", json.dumps(self.apps))

    def register_agent_docs(self):
        self.register(AGENT_DOCS, "react-vite")

    def register_cli_app(self):
        self.register(CLI_APP, "react-vite", "kotlin-cli")
        self.write(f"apps/{CLI_APP}/cli/build.gradle.kts", "")

    def pr_plan(self, base, source):
        self.git("checkout", "-q", "--detach", base)
        self.git("merge", "-q", "--no-ff", "-m", "PR merge", source)
        merge = self.git("rev-parse", "HEAD")
        result = self.cli("select", "--plan", "--event", "pull_request", "--base", base,
                          "--head", source, "--merge", merge)
        return merge, json.loads(result.stdout)


class CiTests(GitFixture):
    def test_sample_and_cli_changes_stay_separate_from_server_and_frontend_builds(self):
        self.register_cli_app()
        base = self.commit()
        self.write(f"{SAMPLE}/src/docs/asciidoc/index.adoc", "API")
        head = self.commit()
        self.assertEqual(self.verification(base, head), {"revisions": [checks(head, sample=True)], "targets": []})
        self.write(f"apps/{CLI_APP}/cli/src/Main.kt", "cli")
        self.write(f"apps/{BLOG}/src/main/Main.kt", "server")
        head = self.commit()
        plan = self.verification(base, head)
        self.assertEqual(plan["revisions"], [checks(head, sample=True)])
        self.assertEqual([(row["app"], row.get("cliOnly")) for row in plan["targets"]],
                         [(CLI_APP, True), (BLOG, None)])
        self.write(f"apps/{CLI_APP}/frontend/src/app.tsx", "UI")
        head = self.commit()
        plan = self.verification(base, head)
        self.assertEqual(plan["revisions"], [checks(head, sample=True)])
        self.assertEqual([(row["app"], row.get("cliOnly")) for row in plan["targets"]],
                         [(CLI_APP, None), (BLOG, None)])

    def test_platform_changes_select_the_consuming_projects_and_unknown_inputs_verify_everything(self):
        self.register_agent_docs()
        self.apps[BLOG]["capabilities"].append("admin-login")
        self.apps[SCRAPER]["capabilities"].extend(["postgres-test-support", "h2-test-support", "admin-login"])
        self.apps[AGENT_DOCS]["capabilities"].append("h2-test-support")
        self.write("delivery/apps.json", json.dumps(self.apps))
        base = self.commit()
        all_apps = sorted(self.apps)
        for path, expected, sample, build_logic in [
            ("platform/server-versions/build.gradle.kts", all_apps, True, False),
            ("platform/architecture-tests/Rules.kt", all_apps, True, False),
            ("platform/quality-rules/Rule.kt", all_apps, True, False),
            ("platform/design-tokens/generate.py", all_apps, True, False),
            ("platform/design-systems/registry.json", all_apps, True, False),
            ("platform/thymeleaf-kit/ui.css", [BLOG, SCRAPER], True, False),
            ("platform/h2-test-support/Test.kt", [AGENT_DOCS, SCRAPER], True, False),
            ("platform/postgres-test-support/Test.kt", [BLOG, SCRAPER], False, False),
            ("platform/admin-login/Login.kt", [BLOG, SCRAPER], True, False),
            ("platform/unknown/X.kt", all_apps, True, True),
            ("samples/architecture-extra/src/Main.kt", all_apps, True, True),
            ("gradle/libs.versions.toml", all_apps, True, True),
            ("build-logic/src/test/Policy.kt", all_apps, True, True),
            ("settings.gradle.kts", all_apps, True, True),
        ]:
            with self.subTest(path=path):
                self.write(path, "change")
                head = self.commit()
                plan = self.verification(base, head)
                self.assertEqual([row["app"] for row in plan["targets"]], expected)
                self.assertEqual(plan["revisions"], [checks(head, sample=sample, build_logic=build_logic)])
                base = head

    def test_ai_client_verification_is_independent_of_registered_consumers(self):
        self.write("platform/ai-client/build.gradle.kts", "")
        base = self.commit()
        self.write("platform/ai-client/Client.kt", "client")
        head = self.commit()
        plan = self.verification(base, head)
        self.assertEqual(plan, {"revisions": [{**checks(head), "aiClient": True}], "targets": []})
        self.apps[SCRAPER]["capabilities"].append("ai-client")
        self.write("delivery/apps.json", json.dumps(self.apps))
        base = self.commit()
        self.assertTrue(self.verification(head, base)["revisions"][0]["aiClient"])
        self.write("platform/ai-client/Client.kt", "changed")
        plan = self.verification(base, self.commit())
        self.assertEqual([row["app"] for row in plan["targets"]], [SCRAPER])

    def test_optional_module_consumers_are_recomputed_at_each_revision(self):
        self.register_agent_docs()
        self.apps[BLOG]["capabilities"].append("h2-test-support")
        self.write("delivery/apps.json", json.dumps(self.apps))
        fork = self.commit()
        for module in ["admin-login", "h2-test-support"]:
            self.write(f"platform/{module}/Feature.kt", "source")
        source = self.commit()
        self.git("checkout", "-q", "--detach", fork)
        self.apps[BLOG]["capabilities"].remove("h2-test-support")
        self.apps[SCRAPER]["capabilities"].append("h2-test-support")
        self.apps[AGENT_DOCS]["capabilities"].append("admin-login")
        self.write("delivery/apps.json", json.dumps(self.apps))
        merge, plan = self.pr_plan(self.commit(), source)
        self.assertEqual(plan["revisions"], [checks(source, sample=True), checks(merge, "merge", sample=True)])
        self.assertEqual([(row["sha"], row["app"]) for row in plan["targets"]],
                         [(source, BLOG), (merge, AGENT_DOCS), (merge, SCRAPER)])

    def test_pr_recomputes_sample_and_server_ownership_after_a_move_on_main(self):
        old = f"apps/{SCRAPER}/source.kt"
        new = f"{SAMPLE}/example.kt"
        self.write(old, "PR edit")
        source = self.commit()
        self.git("checkout", "-q", "--detach", self.base)
        (self.root / SAMPLE).mkdir(parents=True)
        self.git("mv", old, new)
        merge, plan = self.pr_plan(self.commit(), source)
        self.assertEqual(self.git("show", f"{merge}:{new}"), "PR edit")
        self.assertEqual(plan["revisions"], [checks(source), checks(merge, "merge", sample=True)])
        self.assertEqual([(row["app"], row["sha"]) for row in plan["targets"]], [(SCRAPER, source)])

    def test_inherited_pre_migration_pr_manifest_is_read_only_for_its_old_source_tree(self):
        registry = "delivery/apps.json"
        for app in self.apps.values():
            app["capabilities"].append("architecture-tests")
        self.write(registry, json.dumps(self.apps))
        old = self.commit()
        self.write("platform/thymeleaf-kit/theme.css", "source")
        source = self.commit()
        self.git("checkout", "-q", "--detach", old)
        for app in self.apps.values():
            app["capabilities"].remove("architecture-tests")
        self.write(registry, json.dumps(self.apps))
        self.write(f"{SAMPLE}/build.gradle.kts", "")
        merge, plan = self.pr_plan(self.commit(), source)
        self.assertEqual(plan["revisions"], [
            {**checks(source), "legacy": True}, checks(merge, "merge", sample=True),
        ])
        self.assertEqual([(row["sha"], row["app"]) for row in plan["targets"]],
                         [(source, BLOG), (source, SCRAPER), (merge, BLOG), (merge, SCRAPER)])
        result = self.cli("select", "--event", "push", "--base", old, "--head", source, check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("capability", result.stderr)

    def test_sample_and_cli_guides_have_link_checks_without_server_images(self):
        self.register_cli_app()
        base = self.commit()
        guides = [f"{SAMPLE}/README.md", f"{SAMPLE}/docs/guide.md", f"apps/{CLI_APP}/cli/README.md"]
        for path in guides:
            self.write(path, "[guide](gone.md)")
        self.write(f"{SAMPLE}/src/main/resources/help.md", "[runtime](/served)")
        head = self.commit()
        plan = self.verification(base, head)
        self.assertEqual(plan["revisions"], [checks(head, sample=True)])
        self.assertEqual([(row["app"], row.get("cliOnly")) for row in plan["targets"]], [(CLI_APP, True)])
        result = self.cli("check-docs", check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertCountEqual(result.stderr.removeprefix("CI input error: ").splitlines(),
                              [f"{path}: missing link target gone.md" for path in guides])

    def test_native_client_only_skips_server_images_but_mixed_changes_keep_them(self):
        self.register_agent_docs()
        base = self.commit()
        self.write(f"apps/{AGENT_DOCS}/client/shared/build.gradle.kts", "client")
        self.write(".github/workflows/agent-docs-client.yml", "workflow")
        client = self.commit()
        self.write(f"apps/{AGENT_DOCS}/src/main/Main.kt", "server")
        mixed = self.commit()
        for event in ("push", "pull_request"):
            self.assertEqual(self.targets(base, client, event), [])
            self.assertEqual([row["app"] for row in self.targets(base, mixed, event)], [AGENT_DOCS])

    def test_cli_only_uses_the_cli_but_frontend_server_and_shared_paths_build_images(self):
        self.register_cli_app()
        base = self.commit()
        self.write(f"apps/{CLI_APP}/cli/README.md", "CLI usage")
        self.write(f"apps/{CLI_APP}/cli/src/Main.kt", "CLI source")
        cli = self.commit()
        for event in ("push", "pull_request"):
            with self.subTest(event=event):
                rows = self.targets(base, cli, event)
                self.assertEqual([(row["app"], row.get("cliOnly")) for row in rows], [(CLI_APP, True)])
        for path, expected in [
            # 앞선 변경이 전체 빌드를 고르기 전에 cli/ 경로의 경계를 확인한다.
            (f"apps/{CLI_APP}/client-support/Server.kt", [CLI_APP]),
            (f"apps/{CLI_APP}/frontend/pnpm-lock.yaml", [CLI_APP]),
            (f"apps/{CLI_APP}/src/main/Main.kt", [CLI_APP]),
            ("platform/architecture-tests/Rules.kt", sorted(self.apps)),
            ("settings.gradle.kts", sorted(self.apps)),
        ]:
            with self.subTest(path=path):
                self.write(path, "change")
                rows = self.targets(base, self.commit())
                self.assertEqual([row["app"] for row in rows], expected)
                self.assertTrue(all(not row.get("cliOnly") for row in rows))

    def test_move_from_another_app_to_cli_verifies_both_scopes(self):
        self.register_cli_app()
        self.write(f"apps/{CLI_APP}/cli/build.gradle.kts", "CLI build")
        base = self.commit()
        self.git("mv", f"apps/{BLOG}/source.kt", f"apps/{CLI_APP}/cli/source.kt")
        rows = self.targets(base, self.commit())
        self.assertEqual([(row["app"], row.get("cliOnly")) for row in rows], [(CLI_APP, True), (BLOG, None)])

    def test_pr_merge_recalculates_scope_when_base_moves_cli_code_to_the_server(self):
        self.register_cli_app()
        old, new = (f"apps/{CLI_APP}/{path}" for path in ("cli/src/Main.kt", "src/Main.kt"))
        self.write(old, "CLI source")
        base = self.commit()
        self.write(old, "PR edit")
        source = self.commit()
        self.git("checkout", "-q", "--detach", base)
        self.write(new, "CLI source")
        (self.root / old).unlink()
        merge, plan = self.pr_plan(self.commit(), source)
        self.assertEqual([(row["sha"], row.get("cliOnly")) for row in plan["targets"]], [(source, True), (merge, None)])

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

    def test_pr_uses_each_revisions_consumers_and_image_metadata_when_base_advances(self):
        old = "platform/postgres-test-support/Fixture.kt"
        self.write(old, "shared")
        fork = self.commit()
        (self.root / old).rename(self.root / f"apps/{BLOG}/Fixture.kt")
        source = self.commit()
        self.git("checkout", "-q", "--detach", fork)
        self.apps[SCRAPER]["capabilities"].append("postgres-test-support")
        self.apps[SCRAPER]["imageRepository"] = "services/scraper"
        self.apps[BLOG]["javaImageVersion"] = "25"
        self.write("delivery/apps.json", json.dumps(self.apps))
        base = self.commit()
        merge, plan = self.pr_plan(base, source)
        self.assertEqual(plan["revisions"], [checks(source), checks(merge, "merge")])
        self.assertEqual(plan["targets"], [
            {"app": BLOG, "mode": "source", "sha": source, "imageRepository": "apps/notion-blog", "javaImageVersion": "25.0.5.1_2"},
            {"app": BLOG, "mode": "merge", "sha": merge, "imageRepository": "apps/notion-blog", "javaImageVersion": "25"},
            {"app": SCRAPER, "mode": "merge", "sha": merge, "imageRepository": "services/scraper", "javaImageVersion": "25"},
        ])

    def test_identical_pr_trees_build_only_the_source_commit(self):
        (self.root / f"apps/{BLOG}/source.kt").unlink()
        source = self.commit()
        merge, plan = self.pr_plan(self.base, source)
        self.assertNotEqual(merge, source)
        self.assertEqual(plan["revisions"], [checks(source)])
        self.assertEqual([(row["app"], row["sha"]) for row in plan["targets"]], [(BLOG, source)])

    def test_merge_checks_the_new_owner_when_base_moves_a_file_edited_by_the_pr(self):
        old = f"apps/{BLOG}/source.kt"
        new = f"apps/{SCRAPER}/moved.kt"
        self.write(old, "PR edit")
        source = self.commit()
        self.git("checkout", "-q", "--detach", self.base)
        self.git("mv", old, new)
        base = self.commit()
        merge, plan = self.pr_plan(base, source)
        self.assertEqual(self.git("diff", "--name-only", base, merge), new)
        self.assertEqual(self.git("show", f"{merge}:{new}"), "PR edit")
        self.assertEqual([(row["app"], row["mode"], row["sha"]) for row in plan["targets"]],
                         [(BLOG, "source", source), (SCRAPER, "merge", merge)])

    def test_docs_only_pr_checks_both_distinct_trees_without_building_apps(self):
        self.write("README.md", "new guide")
        source = self.commit()
        self.git("checkout", "-q", "--detach", self.base)
        self.write(f"apps/{SCRAPER}/source.kt", "main only")
        base = self.commit()
        merge, plan = self.pr_plan(base, source)
        self.assertEqual(plan, {"revisions": [checks(source), checks(merge, "merge")], "targets": []})

    def test_consecutive_pushes_keep_each_ranges_app_and_revision(self):
        before = self.base
        for app in [BLOG, SCRAPER, BLOG]:
            self.write(f"apps/{app}/source.kt", before)
            after = self.commit()
            plan = self.verification(before, after, "push")
            self.assertEqual(plan["revisions"], [checks(after)])
            self.assertEqual([(row["app"], row["sha"]) for row in plan["targets"]], [(app, after)])
            before = after

    def test_manual_first_push_and_missing_base_select_all_apps(self):
        for base, event in [("", "push"), ("0" * 40, "push"), ("f" * 40, "push"),
                            (self.base, "workflow_dispatch")]:
            with self.subTest(base=base, event=event):
                plan = self.verification(base, self.base, event)
                self.assertEqual([row["app"] for row in plan["targets"]], [BLOG, SCRAPER])
                self.assertEqual(plan["revisions"], [checks(self.base, sample=True, build_logic=True)])
        self.assertEqual(self.select(self.base, self.base), [])

    def test_capability_consumers_and_a_third_app_are_discovered_from_the_manifest(self):
        self.apps["third"] = {"capabilities": [], "javaImageVersion": "25",
                              "imageRepository": "services/third"}
        self.write("apps/third/build.gradle.kts", "")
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
            "README.md": [],
            "CONTRIBUTING.md": all_apps,
            "delivery/Dockerfile": all_apps,
            "build-logic/build.gradle.kts": all_apps,
        }
        for path, expected in cases.items():
            with self.subTest(path=path):
                self.write(path, "change")
                head = self.commit()
                self.assertEqual(self.select(base, head), expected)
                base = head

    def test_guides_skip_images_but_packaged_docs_tests_and_resources_select_the_app(self):
        for prefix in ["", f"apps/{BLOG}/", f"apps/{SCRAPER}/"]:
            for guide in ["README.md", "AGENTS.md", "CLAUDE.md", "docs/nested/guide.md"]:
                self.write(prefix + guide, "guide")
        guides = self.commit()
        self.assertEqual(self.select(self.base, guides), [])
        for path in ["src/docs/asciidoc/index.adoc", "src/test/kotlin/ApiDocumentationTest.kt",
                     "src/main/resources/docs/help.md", "docs/example.json"]:
            with self.subTest(path=path):
                self.write(f"apps/{BLOG}/{path}", "product input")
                head = self.commit()
                self.assertEqual(self.select(guides, head), [BLOG])
                guides = head

    def test_moves_across_guide_and_source_paths_keep_only_the_source_owner(self):
        guide = self.root / f"apps/{BLOG}/docs/moved.md"
        guide.parent.mkdir()
        source = self.root / f"apps/{SCRAPER}/source.kt"
        source.rename(guide)
        moved = self.commit()
        self.assertEqual(self.select(self.base, moved), [SCRAPER])
        guide.rename(source)
        self.assertEqual(self.select(moved, self.commit()), [SCRAPER])

    def test_guide_links_resolve_relative_to_each_file_and_detect_a_deleted_target(self):
        self.write("docs/file (1).md", "guide")
        self.write("README.md", "[directory](docs/) [page](<docs/file (1).md> \"title\") "
                   "[encoded](docs/file%20(1).md#section) [remote](https://example.invalid/a) [here](#title)\n"
                   "`[example](missing.md)`\n\n```md\n[example](missing.md)\n```\n\n"
                   "    [example](missing.md)\n\n[^note]: Footnote text\n")
        self.write(f"apps/{BLOG}/docs/guide.md", "[readme](../../../README.md)\n\n[page][p]\n\n"
                   "[p]: ../../../docs/file%20%281%29.md\n")
        self.write(f"apps/{SCRAPER}/src/main/resources/help.md", "[served](/runtime/only)")
        base = self.commit()
        self.cli("check-docs")
        (self.root / "docs/file (1).md").unlink()
        self.assertEqual(self.select(base, self.commit()), [])
        result = self.cli("check-docs", check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("README.md: missing link target docs/file (1).md", result.stderr)
        self.assertIn(f"apps/{BLOG}/docs/guide.md: missing link target ../../../docs/file%20%281%29.md", result.stderr)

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

    def test_invalid_registry_is_rejected_before_a_matrix_is_emitted(self):
        manifest = json.dumps(self.apps)
        cases = [
            (manifest[:-1] + f', "{BLOG}": {json.dumps(self.apps[BLOG])}}}', "Duplicate app ID"),
            (manifest.replace('"capabilities":', '"capabilities": [], "capabilities":'), "Duplicate"),
            (manifest.replace(BLOG, "broken--id"), "Invalid registered app ID"),
            (manifest.replace('"thymeleaf-kit"', '"architecture-tests"'), "capability"),
            (manifest.replace('"thymeleaf-kit"', '"unknown"'), "capability"),
            (manifest.replace('"thymeleaf-kit"', '"thymeleaf-kit", "thymeleaf-kit"'), "capability"),
            (manifest.replace('"thymeleaf-kit"', 'false'), "list of names"),
            (manifest.replace('"imageRepository"', '"releaseMode": "auto", "imageRepository"'), "fields"),
        ]
        for invalid, reason in cases:
            self.write("delivery/apps.json", invalid)
            head = self.commit()
            for args in [[], ["--head", head]]:
                with self.subTest(reason=reason, args=args):
                    result = self.cli("select", "--event", "workflow_dispatch", *args, check=False)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn(reason, result.stderr)
                    self.assertFalse(result.stdout)

    def test_app_id_repository_and_image_version_boundaries_match_gradle(self):
        app = "a" * 50
        settings = {"capabilities": [], "javaImageVersion": "25.0.5.1_2", "imageRepository": "x" * 253}
        self.write(f"apps/{app}/build.gradle.kts", "")
        self.apps[app] = settings
        self.write("delivery/apps.json", json.dumps(self.apps))
        head = self.commit()
        self.assertEqual(self.select(self.base, head), sorted(self.apps))
        preview = self.cli("select", "--event", "workflow_dispatch")
        self.assertEqual([row["app"] for row in json.loads(preview.stdout)], sorted(self.apps))
        for invalid, reason in [
            ({app + "a": settings}, "Invalid registered app ID"),
            ({app: {"capabilities": []}}, "registration fields"),
            ({app: {**settings, "javaImageVersion": 25}}, "Temurin"),
            ({app: {**settings, "javaImageVersion": "２５"}}, "Temurin"),
            ({app: {**settings, "javaImageVersion": "25..1"}}, "Temurin"),
            ({app: {**settings, "imageRepository": "x" * 254}}, "image repository"),
            ({app: {**settings, "imageRepository": "apps//invalid"}}, "image repository"),
            ({app: {**settings, "imageRepository": "apps/invalid:tag"}}, "image repository"),
        ]:
            with self.subTest(reason=reason):
                self.write("delivery/apps.json", json.dumps(invalid))
                result = self.cli("select", "--event", "push", "--head", self.commit(), check=False)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(reason, result.stderr)
                self.assertFalse(result.stdout)

    def test_app_and_cli_build_files_must_match_the_registry_at_the_selected_revision(self):
        self.register_cli_app()
        registered = self.commit()
        for path in [f"apps/{CLI_APP}/build.gradle.kts", f"apps/{CLI_APP}/cli/build.gradle.kts",
                     "apps/unregistered/build.gradle.kts", f"apps/{BLOG}/cli/build.gradle.kts"]:
            with self.subTest(path=path):
                file = self.root / path
                if file.exists():
                    file.unlink()
                else:
                    self.write(path, "")
                head = self.commit()
                self.git("checkout", "-q", "--detach", registered)
                result = self.cli("select", "--event", "push", "--head", head, check=False)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(path, result.stderr)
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
