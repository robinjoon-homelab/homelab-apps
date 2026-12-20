import json
import os
from pathlib import Path
import subprocess
import sys
from unittest.mock import patch

from test_ci import AGENT_DOCS, BLOG, SCRAPER, DELIVERY, SAMPLE, GitFixture, checks

sys.path.insert(0, str(DELIVERY))
import ci
import release_policy as policy


def tag(sha, run=1):
    return f"sha-{sha}-run-{run}-1"


class ReleaseTests(GitFixture):
    def setUp(self):
        super().setUp()
        cwd = os.getcwd()
        os.chdir(self.root)
        self.addCleanup(os.chdir, cwd)
        self.environment = {
            "GITHUB_EVENT_NAME": "push", "GITHUB_REF": "refs/heads/main",
            "GITHUB_REPOSITORY_ID": "1490772404", "GITHUB_REPOSITORY_OWNER_ID": "328391212",
            "GITHUB_RUN_ID": "9", "GITHUB_RUN_NUMBER": "20", "GITHUB_RUN_ATTEMPT": "1",
        }
        for app in self.apps:
            self.set_mode(app, "auto")
        self.enabled = self.commit()
        self.tags = {app: tag(self.enabled) for app in self.apps}
        self.runs = {}

    def set_mode(self, app, mode):
        self.write(f"apps/{app}/deploy/release-mode", mode + "\n")

    def change(self, path):
        self.write(path, self.git("rev-parse", "HEAD"))
        return self.commit()

    def plan(self, base, sha, latest=None, **environment):
        env = {**self.environment, "GITHUB_SHA": sha, **environment}
        plan = ci.verification_plan(env["GITHUB_EVENT_NAME"], base, sha, "")
        return policy.add_releases(plan, env, lambda app, _: self.tags[app], lambda: latest or sha, self.read_run)

    def eligible(self, candidate, latest, app=BLOG, **environment):
        env = {**self.environment, "GITHUB_SHA": candidate, "APP_NAME": app,
               "REGISTRY_IMAGE": self.apps[app]["imageRepository"], **environment}
        return policy.recheck(env, lambda app, _: self.tags[app], lambda: latest, self.read_run)

    def read_run(self, run_id, attempt):
        return self.runs[int(run_id), int(attempt)]

    def run_metadata(self, run_id, number, attempt=1, event="workflow_dispatch"):
        return {"id": run_id, "run_attempt": attempt, "run_number": number, "workflow_id": 700,
                "path": ".github/workflows/ci.yml", "event": event, "head_branch": "main", "head_sha": self.enabled,
                "repository": {"id": 1490772404}, "head_repository": {"id": 1490772404}}

    def assert_selection(self, plan, releases, verify):
        self.assertCountEqual([row["app"] for row in plan["releases"]], releases)
        self.assertCountEqual([row["app"] for row in plan["targets"] if row.get("publish")], releases)
        self.assertCountEqual([row["app"] for row in plan["targets"]], verify)

    def test_native_client_and_workflow_do_not_release_servers_or_cancel_pending_work(self):
        self.register_agent_docs()
        self.set_mode(AGENT_DOCS, "auto")
        base = self.commit()
        self.tags = dict.fromkeys(self.apps, tag(base))
        client = self.change(f"apps/{AGENT_DOCS}/client/composeApp/src/App.kt")
        workflow = self.change(".github/workflows/agent-docs-client.yml")
        self.assert_selection(self.plan(base, client), [], [])
        self.assert_selection(self.plan(client, workflow), [], [])

        self.write(f"apps/{AGENT_DOCS}/client/README.md", "설치")
        self.write(f"apps/{AGENT_DOCS}/src/main/Server.kt", "server")
        mixed = self.commit()
        self.assert_selection(self.plan(workflow, mixed), [AGENT_DOCS], [AGENT_DOCS])
        later = self.change(f"apps/{AGENT_DOCS}/client/androidApp/build.gradle.kts")
        self.assert_selection(self.plan(mixed, later), [AGENT_DOCS], [AGENT_DOCS])
        self.assertTrue(self.eligible(mixed, later, AGENT_DOCS))
        self.tags[AGENT_DOCS] = tag(mixed)
        self.assert_selection(self.plan(mixed, later), [], [])

    def test_native_paths_never_mask_delivery_tool_or_similarly_named_server_changes(self):
        self.register_agent_docs()
        self.set_mode(AGENT_DOCS, "auto")
        base = self.commit()
        self.tags = dict.fromkeys(self.apps, tag(base))
        server = self.change(f"apps/{AGENT_DOCS}/client-support/Server.kt")
        self.assert_selection(self.plan(base, server), [AGENT_DOCS], [AGENT_DOCS])
        self.tags[AGENT_DOCS] = tag(server)
        self.write(".github/workflows/agent-docs-client.yml", "workflow")
        self.write("delivery/release_policy.py", "policy")
        self.assert_selection(self.plan(server, self.commit()), self.apps, self.apps)

    def test_sample_changes_and_deletions_preserve_pending_releases_without_new_workloads(self):
        self.register_agent_docs()
        self.set_mode(AGENT_DOCS, "auto")
        base = self.commit()
        self.tags = dict.fromkeys(self.apps, tag(base))
        path = f"{SAMPLE}/src/Main.kt"
        sample = self.change(path)
        plan = self.plan(base, sample)
        self.assert_selection(plan, [], [])
        self.assertEqual(plan["revisions"], [checks(sample, sample=True)])
        server = self.change(f"apps/{BLOG}/source.kt")
        frontend = self.change(f"apps/{AGENT_DOCS}/frontend/index.html")
        (self.root / path).unlink()
        removed = self.commit()
        pending = [BLOG, AGENT_DOCS]
        plan = self.plan(frontend, removed)
        self.assert_selection(plan, pending, pending)
        self.assertEqual(plan["revisions"], [checks(removed, sample=True)])
        self.assertTrue(self.eligible(server, removed))
        self.assertTrue(self.eligible(frontend, removed, AGENT_DOCS))
        self.tags[BLOG] = tag(server)
        self.assert_selection(self.plan(frontend, removed), [AGENT_DOCS], [AGENT_DOCS])
        self.tags[AGENT_DOCS] = tag(frontend)
        self.assert_selection(self.plan(frontend, removed), [], [])
        self.assertFalse(self.eligible(removed, removed))

    def test_moving_between_sample_and_server_verifies_both_and_releases_only_the_server(self):
        original = f"apps/{SCRAPER}/source.kt"
        example = f"{SAMPLE}/renamed with\na newline.kt"
        (self.root / SAMPLE).mkdir(parents=True)
        previous = self.enabled
        for old, new in [(original, example), (example, original)]:
            with self.subTest(source=old):
                self.git("mv", old, new)
                head = self.commit()
                plan = self.plan(previous, head)
                self.assert_selection(plan, [SCRAPER], [SCRAPER])
                self.assertEqual(plan["revisions"], [checks(head, sample=True)])
                self.tags[SCRAPER] = tag(head)
                previous = head

    def test_shared_changes_release_all_three_independently_of_optional_consumers(self):
        self.register_agent_docs()
        self.set_mode(AGENT_DOCS, "auto")
        previous = self.commit()
        for path, sample in [("platform/admin-login/x", True), ("platform/h2-test-support/x", True),
                             ("platform/postgres-test-support/x", False),
                             ("platform/thymeleaf-kit/x", True), ("platform/design-tokens/x", True),
                             ("samples/architecture-other/x", True)]:
            with self.subTest(path=path):
                self.tags = dict.fromkeys(self.apps, tag(previous))
                head = self.change(path)
                plan = self.plan(previous, head)
                self.assert_selection(plan, self.apps, self.apps)
                self.assertEqual(plan["revisions"][0]["sample"], sample)
                previous = head

    def test_release_paths_include_guides_shared_unknown_paths_and_both_sides_of_a_move(self):
        previous = self.enabled
        for path, owners in [
            (f"apps/{BLOG}/README.md", [BLOG]), (f"apps/{SCRAPER}/docs/howto.md", [SCRAPER]),
            ("docs/guide.md", [BLOG, SCRAPER]), ("README.md", [BLOG, SCRAPER]),
            ("platform/postgres-test-support/x", [BLOG, SCRAPER]), ("apps/unregistered/a", [BLOG, SCRAPER]),
            ("new-directory/nested", [BLOG, SCRAPER]),
        ]:
            with self.subTest(path=path):
                sha = self.change(path)
                self.assert_selection(self.plan(previous, sha), owners, owners)
                self.tags.update({owner: tag(sha) for owner in owners})
                previous = sha
        self.git("mv", f"apps/{BLOG}/source.kt", f"apps/{SCRAPER}/moved\nsource.kt")
        self.assert_selection(self.plan(previous, self.commit()), [BLOG, SCRAPER], [BLOG, SCRAPER])

    def test_backlog_is_verified_and_other_app_push_does_not_cancel_the_first_release(self):
        a = self.change(f"apps/{BLOG}/source.kt")
        b = self.change(f"apps/{SCRAPER}/source.kt")
        self.assert_selection(self.plan(a, b), [BLOG, SCRAPER], [BLOG, SCRAPER])
        self.assertTrue(self.eligible(a, b))
        self.tags[BLOG] = tag(a)
        self.assert_selection(self.plan(a, b), [SCRAPER], [SCRAPER])
        self.tags[BLOG] = tag(b)
        self.assertFalse(self.eligible(a, b))
        self.tags[SCRAPER] = tag(b)
        self.assert_selection(self.plan(a, b), [], [SCRAPER])

    def test_cli_changes_skip_images_except_for_pending_server_changes_and_explicit_rebuild(self):
        self.register_agent_docs()
        self.set_mode(AGENT_DOCS, "auto")
        base = self.commit()
        self.tags = dict.fromkeys(self.apps, tag(base))
        cli = self.change(f"apps/{AGENT_DOCS}/cli/src/Main.kt")
        plan = self.plan(base, cli)
        self.assert_selection(plan, [], [AGENT_DOCS])
        self.assertTrue(plan["targets"][0]["cliOnly"])
        self.assertFalse(self.eligible(cli, cli, AGENT_DOCS))

        frontend = self.change(f"apps/{AGENT_DOCS}/frontend/index.html")
        next_cli = self.change(f"apps/{AGENT_DOCS}/cli/src/Main.kt")
        self.assertTrue(self.eligible(frontend, next_cli, AGENT_DOCS))
        plan = self.plan(frontend, next_cli)
        self.assert_selection(plan, [AGENT_DOCS], [AGENT_DOCS])
        self.assertFalse(plan["targets"][0].get("cliOnly"))

        self.tags[AGENT_DOCS] = tag(frontend)
        self.assert_selection(self.plan(frontend, next_cli), [], [AGENT_DOCS])
        rebuild = self.plan("", next_cli, GITHUB_EVENT_NAME="workflow_dispatch",
                            OPERATION="rebuild", REQUESTED_APP=AGENT_DOCS)
        self.assert_selection(rebuild, [AGENT_DOCS], [AGENT_DOCS])
        self.assertFalse(rebuild["targets"][0].get("cliOnly"))
        self.assertEqual(rebuild["revisions"], [checks(next_cli)])

    def test_newer_relevant_commit_shutdown_and_removed_registration_skip_before_harness_read(self):
        a = self.change(f"apps/{BLOG}/source.kt")
        self.tags.clear()
        for path in [f"apps/{BLOG}/new", "root-file"]:
            self.assertFalse(self.eligible(a, self.change(path)))
        self.set_mode(BLOG, "off")
        self.assertFalse(self.eligible(a, self.commit()))
        self.write("delivery/apps.json", json.dumps({SCRAPER: self.apps[SCRAPER]}))
        self.assertFalse(self.eligible(a, self.commit()))

    def test_mode_switch_of_one_app_leaves_other_active_app_alone(self):
        for state in ["off", "bootstrap", "auto"]:
            before = self.git("rev-parse", "HEAD")
            self.set_mode(SCRAPER, state)
            after = self.commit()
            releases = [SCRAPER] if state == "auto" else []
            self.assert_selection(self.plan(before, after), releases, [SCRAPER])
            if state == "bootstrap":
                self.tags[SCRAPER] = tag(after)

    def test_old_workloads_can_cross_the_architecture_tests_transition_only_as_a_baseline(self):
        self.set_mode(BLOG, "bootstrap")
        for settings in self.apps.values():
            settings["capabilities"].append("architecture-tests")
        self.write("delivery/apps.json", json.dumps(self.apps))
        old = self.commit()
        self.tags = dict.fromkeys(self.apps, tag(old))
        self.set_mode(BLOG, "auto")
        for settings in self.apps.values():
            settings["capabilities"].remove("architecture-tests")
        self.write("delivery/apps.json", json.dumps(self.apps))
        current = self.commit()
        self.assert_selection(self.plan(old, current), self.apps, self.apps)
        for app in self.apps:
            self.assertTrue(self.eligible(current, current, app))
            with self.assertRaisesRegex(ValueError, "capability"):
                self.eligible(old, current, app)
        self.tags = dict.fromkeys(self.apps, tag(current))
        self.assert_selection(self.plan(current, current), [], [])

    def test_unknown_and_duplicate_capabilities_in_the_deployed_registry_fail_closed(self):
        for capability in ("unknown", "thymeleaf-kit"):
            self.apps[BLOG]["capabilities"].append(capability)
            self.write("delivery/apps.json", json.dumps(self.apps))
            old = self.commit()
            self.tags = dict.fromkeys(self.apps, tag(old))
            self.apps[BLOG]["capabilities"].pop()
            self.write("delivery/apps.json", json.dumps(self.apps))
            current = self.commit()
            with self.subTest(capability=capability), self.assertRaisesRegex(ValueError, "capability"):
                self.plan(old, current)

    def test_pr_forks_other_branches_verify_only_and_all_off_never_lookup_workloads(self):
        self.tags.clear()
        sha = self.change(f"apps/{BLOG}/source.kt")
        for environment in [{"GITHUB_EVENT_NAME": "pull_request"}, {"GITHUB_REF": "refs/heads/master"},
                            {"GITHUB_REPOSITORY_ID": "42"}, {"GITHUB_REPOSITORY_OWNER_ID": "42"}]:
            self.assert_selection(self.plan(self.enabled, sha, **environment), [], [BLOG])
        self.assert_selection(self.plan(self.enabled, sha, GITHUB_EVENT_NAME="workflow_dispatch"), [], [BLOG, SCRAPER])
        # The fixture's first tree contains no release-mode files.
        self.assert_selection(self.plan("", self.base), [], [BLOG, SCRAPER])
        for app in self.apps:
            self.set_mode(app, "off")
        self.assert_selection(self.plan(sha, self.commit()), [], [BLOG, SCRAPER])

    def test_invalid_modes_inputs_and_untrusted_manual_requests_fail_closed(self):
        self.tags.clear()
        dispatch = {"GITHUB_EVENT_NAME": "workflow_dispatch", "OPERATION": "rebuild", "REQUESTED_APP": BLOG}
        for override in [{"REQUESTED_APP": "undeclared"}, {"OPERATION": "other"}, {"OPERATION": "verify"},
                         {"OPERATION": "bootstrap"}, {"GITHUB_REF": "refs/heads/topic"},
                         {"GITHUB_EVENT_NAME": "push"}, {"GITHUB_REPOSITORY_ID": "1"}]:
            with self.subTest(override=override), self.assertRaises(ValueError):
                self.plan("", self.enabled, **{**dispatch, **override})
        self.set_mode(BLOG, "automatic")
        with self.assertRaises(ValueError):
            self.plan("", self.commit())

    def test_initial_image_is_scoped_to_trusted_bootstrap_dispatch_without_workload_reads(self):
        self.tags.clear()
        manual = {"GITHUB_EVENT_NAME": "workflow_dispatch", "OPERATION": "publish-initial", "REQUESTED_APP": BLOG}
        for sha in [self.base, self.enabled]:
            with self.assertRaises(ValueError):
                self.plan("", sha, **manual)
        self.set_mode(BLOG, "bootstrap")
        candidate = self.commit()
        plan = self.plan("", candidate, **manual)
        self.assert_selection(plan, [BLOG], [BLOG])
        self.assertEqual(plan["revisions"], [checks(candidate)])
        self.assertFalse(plan["targets"][0].get("cliOnly"))
        self.assertTrue(self.eligible(candidate, candidate, **manual))
        for override in [{"REQUESTED_APP": ""}, {"REQUESTED_APP": "unknown"}, {"OPERATION": "rebuild"},
                         {"GITHUB_REF": "refs/heads/topic"}, {"GITHUB_EVENT_NAME": "push"},
                         {"GITHUB_REPOSITORY_ID": "1"}, {"GITHUB_REPOSITORY_OWNER_ID": "1"}]:
            with self.subTest(override=override), self.assertRaises(ValueError):
                self.plan("", candidate, **{**manual, **override})
        with self.assertRaises(ValueError):
            self.eligible(candidate, candidate, REGISTRY_IMAGE="other", **manual)
        changed = self.change(f"apps/{BLOG}/source.kt")
        self.assertFalse(self.eligible(candidate, changed, **manual))
        self.set_mode(BLOG, "auto")
        latest = self.commit()
        self.assert_selection(self.plan("", changed, latest, **manual), [], [BLOG])
        self.assertFalse(self.eligible(changed, latest, **manual))

    def test_rebuild_same_sha_is_scoped_and_an_older_or_retried_run_cannot_overwrite(self):
        manual = {"GITHUB_EVENT_NAME": "workflow_dispatch", "OPERATION": "rebuild", "REQUESTED_APP": BLOG}
        self.runs[9, 1] = self.run_metadata(9, 20)
        self.runs[80, 1] = self.run_metadata(80, 19, event="push")
        self.tags[BLOG] = tag(self.enabled, 80)
        self.assert_selection(self.plan("", self.enabled, **manual), [BLOG], [BLOG])
        self.assertTrue(self.eligible(self.enabled, self.enabled, **manual))
        self.runs[2, 2] = self.run_metadata(2, 21, attempt=2)
        self.tags[BLOG] = f"sha-{self.enabled}-run-2-2"
        self.assertFalse(self.eligible(self.enabled, self.enabled, **manual))
        self.runs[9, 2] = self.run_metadata(9, 20, attempt=2)
        self.assertFalse(self.eligible(self.enabled, self.enabled, GITHUB_RUN_ATTEMPT="2", **manual))
        self.tags[BLOG] = tag(self.enabled, 9)
        self.assertFalse(self.eligible(self.enabled, self.enabled, GITHUB_RUN_ATTEMPT="2", **manual))

    def test_same_sha_rebuild_refuses_mismatched_run_identity_or_unavailable_metadata(self):
        manual = {"GITHUB_EVENT_NAME": "workflow_dispatch", "OPERATION": "rebuild", "REQUESTED_APP": BLOG}
        self.runs[9, 1] = self.run_metadata(9, 20)
        self.tags[BLOG] = tag(self.enabled)
        for field, value in [("id", 19), ("run_attempt", 2), ("workflow_id", 701), ("head_sha", self.base),
                             ("head_branch", "topic"), ("path", ".github/workflows/other.yml"),
                             ("event", "pull_request"), ("run_number", 0), ("repository", {"id": 8}),
                             ("head_repository", {"id": 8})]:
            with self.subTest(field=field), self.assertRaises(ValueError):
                self.runs[1, 1] = {**self.run_metadata(1, 19), field: value}
                self.eligible(self.enabled, self.enabled, **manual)
        self.runs.clear()
        with self.assertRaises(KeyError):
            self.plan("", self.enabled, **manual)

    @patch.dict(os.environ, OPERATION="rebuild", REQUESTED_APP=BLOG, GITHUB_TOKEN="parent-workflow-fixture")
    def test_select_guard_and_apply_release_despite_a_failed_run_with_an_unsettled_artifact(self):
        sha = self.change(f"apps/{BLOG}/source.kt")
        self.git("branch", "-M", "main")
        self.git("remote", "add", "origin", str(self.root))
        self.git("fetch", "-q", "origin", "main")
        env = {**self.environment, "GITHUB_SHA": sha,
               "GITHUB_REPOSITORY": "fixture/apps", "REGISTRY_HOST": "registry.example",
               "APP_NAME": BLOG, "REGISTRY_IMAGE": self.apps[BLOG]["imageRepository"],
               "GH_TOKEN": "fixture-read", "HARNESS_ACTIONS_TOKEN": "fixture-harness",
               "GITHUB_OUTPUT": str(self.root / "outputs"), "PATH": f"{self.root}:{os.environ['PATH']}"}
        gh = self.root / "gh"
        gh.write_text("""#!/usr/bin/env python3
import json, os, sys
from pathlib import Path
assert "GITHUB_TOKEN" not in os.environ
args = sys.argv[1:]
if "POST" in args:
    assert os.environ["GH_TOKEN"] == "fixture-harness"
    assert "inputs[app]=notion-blog" in args and "inputs[container]=app" in args
    tag = next(arg.split("=", 1)[1] for arg in args if arg.startswith("inputs[tag]="))
    assert tag == os.environ["IMAGE_TAG"]
    with Path("accepted").open("a") as requests:
        print(tag, file=requests)
    Path("deployed").write_text(tag)
    print('{"workflow_run_id": 42}')
elif args[-1].endswith("/actions/runs/42"):
    assert os.environ["GH_TOKEN"] == "fixture-harness"
    print('{"status":"completed","conclusion":"success"}')
elif "artifacts?" in args[-1]:
    active = "release-intent" in args[-1]
    run = {"id": 8, "head_branch": "main", "head_repository_id": 1490772404}
    print(json.dumps([{"artifacts": [{"expired": False, "workflow_run": run}] if active else []}]))
elif args[-1].endswith("/actions/runs/8"):
    print('{"event":"push","path":".github/workflows/ci.yml","status":"completed","conclusion":"failure"}')
else:
    assert os.environ["GH_TOKEN"] == "fixture-read" and args[0] == "api"
    app = args[1].split("/workloads/")[1].split("/")[0]
    image = {"repository": "registry.example/apps/" + app, "tag": Path("deployed").read_text()}
    print(json.dumps({"workload": {"containers": [{"name": "app", "image": image}]}}))
""")
        gh.chmod(0o755)
        deployed = Path("deployed")
        deployed.write_text(tag(self.enabled))
        def run(command, source=None):
            return subprocess.run([sys.executable, "-B", DELIVERY / "deploy.py", command], env=env,
                                  capture_output=True, text=True, input=source, check=True).stdout
        plan = ci.verification_plan("push", self.enabled, sha, "")
        selected = json.loads(run("select", json.dumps(plan)))
        self.assert_selection(selected, [BLOG], [BLOG])
        self.assertEqual(selected["revisions"], [checks(sha)])
        env["IMAGE_TAG"] = tag(sha, 9)
        run("guard")
        self.assertEqual(Path("outputs").read_text(), "eligible=true\n")
        self.assertIn("actions/runs/42", run("apply"))
        self.assertEqual(deployed.read_text(), tag(sha, 9))
        self.assertIn("Skipping", run("apply"))
        self.assertEqual(Path("accepted").read_text().splitlines(), [tag(sha, 9)])

    def test_first_auto_push_releases_an_imported_ancestor_and_rejects_unknown_or_divergent_history(self):
        self.git("switch", "-q", "--orphan", "legacy")
        self.write("legacy.kt", "old standalone app")
        legacy = self.commit()
        unmerged = self.change("legacy.kt")
        self.git("checkout", "-q", "--detach", self.base)
        self.git("merge", "--allow-unrelated-histories", "-qm", "Import legacy history", legacy)
        before = self.git("rev-parse", "HEAD")
        self.set_mode(BLOG, "auto")
        candidate = self.commit()
        for base in ["f" * 40, unmerged]:
            self.tags[BLOG] = tag(base)
            with self.subTest(base=base), self.assertRaises(ValueError):
                self.plan(before, candidate)
            with self.assertRaises(ValueError):
                self.eligible(candidate, candidate)
        self.tags[BLOG] = tag(legacy)
        self.assert_selection(self.plan(before, candidate), [BLOG], [BLOG])
        self.assertTrue(self.eligible(candidate, candidate))
        self.tags[BLOG] = tag(candidate, 9)
        self.assertFalse(self.eligible(candidate, candidate))

    def test_invalid_tag_wrong_repository_off_tree_and_divergent_history_fail_closed(self):
        sha = self.change(f"apps/{BLOG}/source.kt")
        for invalid in ["latest", "sha-xxx", tag("0" * 40), tag(self.git("rev-parse", "HEAD^{tree}")), tag(self.base)]:
            self.tags[BLOG] = invalid
            with self.assertRaises(ValueError):
                self.eligible(sha, sha)
        self.tags[BLOG] = tag(self.enabled)
        with self.assertRaisesRegex(ValueError, "repository"):
            self.eligible(sha, sha, REGISTRY_IMAGE="another/image")
        self.git("checkout", "-q", "--detach", self.enabled)
        other = self.change(f"apps/{BLOG}/fork")
        self.tags[BLOG] = tag(other)
        with self.assertRaisesRegex(ValueError, "history"):
            self.eligible(sha, sha)
        with self.assertRaisesRegex(ValueError, "outside"):
            self.eligible(sha, other)
