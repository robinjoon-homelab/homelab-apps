import copy
import io
import json
import os
from pathlib import Path
from subprocess import CompletedProcess, TimeoutExpired
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import deploy


class LocalHarness:
    def __init__(self, values, *, dispatch=None, run=None, run_errors=(), workload_errors=()):
        self.values = values
        self.dispatch = {"workflow_run_id": 12} if dispatch is None else dispatch
        self.run = run or {"status": "completed", "conclusion": "success"}
        self.run_errors = iter(run_errors)
        self.workload_errors = iter(workload_errors)
        self.accepted = []

    def request(self, args, *, env, **kwargs):
        if args[:2] != ["gh", "api"]:
            raise AssertionError("Expected a GitHub API request")
        endpoint = next(arg for arg in args if arg.startswith("repos/"))
        token = env["GH_TOKEN"]
        if "POST" in args:
            if endpoint != f"repos/{deploy.HARNESS}/actions/workflows/release-workload-image.yml/dispatches":
                raise AssertionError("Unexpected workflow")
            if token != "harness-fixture":
                raise AssertionError("Missing release credentials")
            # The request can be accepted even when the caller never gets a valid response.
            self.accepted.append(dict(arg.split("=", 1) for arg in args if "=" in arg))
            response = self.dispatch
        elif endpoint == f"repos/{deploy.HARNESS}/actions/runs/12" and token == "harness-fixture":
            response = next(self.run_errors, self.run)
        elif endpoint == f"repos/{deploy.HARNESS}/contents/workloads/my-app/values.json?ref=main" and token == "read-fixture":
            response = next(self.workload_errors, self.values)
        else:
            raise AssertionError("Unknown endpoint or invalid read credentials")
        if isinstance(response, Exception):
            raise response
        if isinstance(response, int):
            return CompletedProcess(args, 1, stderr=f"sensitive-body (HTTP {response})")
        return CompletedProcess(args, 0, stdout=json.dumps(response))


class DeploymentTests(unittest.TestCase):
    def setUp(self):
        self.environment = {"APP_NAME": "my-app", "REGISTRY_HOST": "registry.homelab.robinjoon.xyz", "REGISTRY_IMAGE": "apps/my-app"}
        self.target = deploy.identity(self.environment)
        self.tag = "sha-0123456789abcdef"
        self.values = deploy.creation_payload(self.target, self.tag)["values"]

    def test_explicit_identity_preserves_existing_name_and_registry_path(self):
        target = deploy.identity({**self.environment, "APP_NAME": "notion-blog", "REGISTRY_IMAGE": "apps/notion-blog"})
        self.assertEqual(target["app"], "notion-blog")
        self.assertEqual(target["database"], "notion_blog")
        self.assertEqual(target["repository"], "registry.homelab.robinjoon.xyz/apps/notion-blog")
        moved = deploy.identity({**self.environment, "GITHUB_REPOSITORY": "another/renamed", "GITHUB_REPOSITORY_ID": "42"})
        self.assertEqual(moved, self.target)

    def test_metadata_writes_distinct_app_coordinates_for_the_same_commit(self):
        sha = "ab" * 20
        tag = f"sha-{sha}-run-42-1"
        run = {"GITHUB_REPOSITORY": "example/apps", "GITHUB_SHA": sha, "GITHUB_RUN_ID": "42", "GITHUB_RUN_ATTEMPT": "1"}
        with tempfile.TemporaryDirectory() as directory:
            for app, image in [("notion-blog", "sites/blog"), ("scraping-platform", "services/scraper")]:
                with self.subTest(app=app):
                    output = Path(directory) / app
                    environment = {
                        **run, "APP_NAME": app, "REGISTRY_HOST": "registry.example",
                        "REGISTRY_IMAGE": image, "GITHUB_OUTPUT": str(output),
                    }
                    with patch.dict(os.environ, environment, clear=True), patch.object(sys, "argv", ["deploy.py", "metadata"]):
                        deploy.main()
                    self.assertCountEqual(output.read_text().splitlines(), [
                        f"app={app}", f"image=registry.example/{image}:{tag}", f"tag={tag}",
                    ])

    def test_invalid_names_and_image_coordinates_cannot_inject_outputs(self):
        invalid = {
            "APP_NAME": ["", "My_App", "a/b", "-app", "a" * 51, "app\nimage=evil"],
            "REGISTRY_HOST": ["", "registry", "https://registry.example", "registry.example/path", "user@registry.example", "a\nimage=evil"],
            "REGISTRY_IMAGE": ["", "/apps/app", "apps/App", "apps/app:latest", "apps/app@sha256:123", "apps/app\nimage=evil"],
        }
        for key, values in invalid.items():
            for value in values:
                with self.subTest(key=key, value=value), self.assertRaises(ValueError):
                    deploy.identity({**self.environment, key: value})
            missing = self.environment.copy()
            del missing[key]
            with self.subTest(missing=key), self.assertRaises(ValueError):
                deploy.identity(missing)

    def configuration(self, settings):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "deployment.json"
            path.write_text(deploy.json.dumps(settings))
            return deploy.configuration(self.environment, path)

    def test_absent_bootstrap_file_uses_standard_spring_defaults(self):
        with tempfile.TemporaryDirectory() as directory:
            target = deploy.configuration(self.environment, Path(directory) / "missing.json")
        self.assertEqual(target, self.target)

    def test_registered_app_bootstrap_produces_its_deployment_contract(self):
        cases = json.loads((Path(__file__).parent / "fixtures/deployment-contracts.json").read_text())
        self.assertTrue(cases)
        for app, case in cases.items():
            with self.subTest(app=app):
                environment = {"APP_NAME": app, "REGISTRY_HOST": case["registry"], "REGISTRY_IMAGE": case["image"]}
                target = deploy.configuration(environment)
                payload = deploy.creation_payload(target, self.tag)
                workload = payload["values"]["workload"]
                container, = workload["containers"]
                repository = f"{case['registry']}/{case['image']}"

                self.assertEqual(payload["dbName"], case["database"])
                self.assertEqual(deploy.application_urls(payload["values"]), [case["url"]])
                self.assertEqual(payload["image"], f"{repository}:{self.tag}")
                self.assertEqual(container["image"], {"repository": repository, "tag": self.tag})
                self.assertEqual(workload["replicas"], 1)
                self.assertEqual(workload.get("serviceAccountName"), case.get("serviceAccountName"))
                self.assertEqual(container["name"], "app")
                self.assertEqual(container["ports"], [{"name": "http", "containerPort": 8080}])
                self.assertCountEqual(container["env"], case["env"])
                self.assertEqual(container["env"], target["env"])

    def test_custom_bootstrap_preserves_database_domain_secret_refs_and_service_account(self):
        entries = [{"name": "DB_PASSWORD", "secretKeyRef": {"name": "shared-db-app", "key": "password"}}]
        target = self.configuration({"database": "secret_manage_system", "host": "secrets.homelab.robinjoon.xyz", "env": entries, "serviceAccountName": "sms-secret-manager"})
        payload = deploy.creation_payload(target, self.tag)
        self.assertEqual(payload["dbName"], "secret_manage_system")
        self.assertEqual(payload["values"]["ingresses"][0]["rules"][0]["host"], "secrets.homelab.robinjoon.xyz")
        self.assertEqual(payload["values"]["workload"]["serviceAccountName"], "sms-secret-manager")
        self.assertEqual(payload["values"]["workload"]["containers"][0]["env"], entries)
        payload["values"]["workload"]["containers"][0]["env"].clear()
        self.assertEqual(target["env"], entries)

    def test_bootstrap_rejects_unsupported_or_invalid_fields(self):
        for settings in [[], {"app": "other"}, {"database": "bad/name"}, {"host": "https://example.com"}, {"serviceAccountName": "bad/name"}, {"env": {}}]:
            with self.subTest(settings=settings), self.assertRaises(ValueError):
                self.configuration(settings)

    def test_bootstrap_rejects_ambiguous_env_or_platform_host_override(self):
        invalid = [
            [{"name": "DB_HOST", "value": "other"}],
            [{"name": "X", "value": "a"}, {"name": "X", "value": "b"}],
            [{"name": "BAD-NAME", "value": "a"}],
            [{"name": "X", "value": False}],
            [{"name": "X", "value": "a", "secretKeyRef": {"name": "app", "key": "x"}}],
            [{"name": "X", "secretKeyRef": {"name": "app"}}],
            [{"name": "X", "secretKeyRef": {"name": "shared-db-app", "key": "superuser-password"}}],
        ]
        for entries in invalid:
            with self.subTest(entries=entries), self.assertRaises(ValueError):
                self.configuration({"env": entries})

    def test_database_port_must_precede_values_that_expand_it(self):
        port = {"name": "DB_PORT", "secretKeyRef": {"name": "shared-db-app", "key": "port"}}
        url = {"name": "SPRING_DATASOURCE_URL", "value": "jdbc:postgresql://$(DB_HOST):$(DB_PORT)/my_app"}
        for entries in [[url], [url, port]]:
            with self.subTest(entries=entries), self.assertRaisesRegex(ValueError, "DB_PORT must precede"):
                self.configuration({"env": entries})
        self.assertEqual(self.configuration({"env": [port, url]})["env"], [port, url])

    def test_database_credentials_are_references_and_host_belongs_to_platform(self):
        container = self.values["workload"]["containers"][0]
        environment = {entry["name"]: entry for entry in container["env"]}
        self.assertNotIn("DB_HOST", environment)
        self.assertEqual(environment["DB_PORT"]["secretKeyRef"], {"name": "shared-db-app", "key": "port"})
        self.assertEqual(environment["SPRING_DATASOURCE_PASSWORD"]["secretKeyRef"], {"name": "shared-db-app", "key": "password"})
        self.assertEqual(environment["SPRING_DATASOURCE_URL"]["value"], "jdbc:postgresql://$(DB_HOST):$(DB_PORT)/my_app")
        self.assertEqual(container["ports"][0]["containerPort"], 8080)
        self.assertEqual(self.values["ingresses"][0]["tls"]["mode"], "cert-manager")

    def test_latest_and_malformed_tags_are_rejected(self):
        for tag in ["latest", "LATEST", "", "tag\nnext", "a" * 129]:
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                deploy.creation_payload(self.target, tag)


    def test_summary_does_not_invent_an_address_for_an_internal_workload(self):
        self.assertEqual(deploy.application_urls({}), [])

    def test_invalid_ingress_response_raises_a_controlled_error_after_tag_confirmation(self):
        for ingresses in [None, {}, [None], [{"rules": None}], [{"rules": [None]}], [{"rules": [{"host": "bad\nurl"}]}]]:
            with self.subTest(ingresses=ingresses), self.assertRaisesRegex(RuntimeError, "URLs are unconfirmed"):
                deploy.application_urls({"ingresses": ingresses})

    def test_missing_or_ambiguous_existing_image_is_rejected(self):
        invalid = [None, [], {}, {"workload": {"containers": []}}, {"workload": {"containers": [None]}},
                   {"workload": {"containers": [*self.values["workload"]["containers"], None]}},
                   {"workload": {"containers": [*self.values["workload"]["containers"], {}]}},
                   {"workload": {"containers": [*self.values["workload"]["containers"], {"name": "sidecar", "image": {"repository": "other", "tag": None}}]}},
                   {"workload": {"containers": self.values["workload"]["containers"] * 2}}]
        for values in invalid:
            with self.subTest(values=values), self.assertRaisesRegex(RuntimeError, "refusing"):
                deploy.current_image(values, self.target)

    def test_missing_workload_or_wrong_image_cannot_be_created_or_released(self):
        self.values["workload"]["containers"][0]["image"]["repository"] = "another/image"
        settings = {"imageRepository": self.environment["REGISTRY_IMAGE"]}
        environment = {**self.environment, "GH_TOKEN": "read-only-fixture"}
        def read_only(args, token):
            self.assertEqual(args[1], f"repos/{deploy.HARNESS}/contents/workloads/my-app/values.json?ref=main")
            return self.response
        with patch.dict(os.environ, environment), patch.object(deploy, "gh", side_effect=read_only):
            for self.response in ["null", json.dumps(self.values), "{}"]:
                with self.assertRaisesRegex(RuntimeError, "refusing"):
                    deploy.harness_tag("my-app", settings)
            with patch.object(deploy, "gh", side_effect=RuntimeError("HTTP 404")), self.assertRaisesRegex(RuntimeError, "404"):
                deploy.harness_tag("my-app", settings)

    def release_environment(self):
        return {**self.environment, "GITHUB_EVENT_NAME": "workflow_dispatch", "GITHUB_REF": "refs/heads/main",
                "GITHUB_REPOSITORY_ID": "1490772404", "GITHUB_REPOSITORY_OWNER_ID": "328391212",
                "GITHUB_REPOSITORY": "example/repo", "GITHUB_SHA": "a" * 40, "GITHUB_RUN_ID": "42",
                "GITHUB_RUN_ATTEMPT": "1", "HARNESS_ACTIONS_TOKEN": "harness-fixture", "GH_TOKEN": "read-fixture"}

    def assert_one_release(self, harness, tag):
        self.assertEqual(harness.accepted, [{
            "ref": "main", "return_run_details": "true", "inputs[app]": "my-app",
            "inputs[container]": "app", "inputs[tag]": tag,
        }])

    def test_confirmation_retries_only_the_exact_run_and_workload_reads_and_reports_safe_status(self):
        env = self.release_environment()
        tag = deploy.image_tag(env)
        self.values["workload"]["containers"][0]["image"]["tag"] = tag
        cases = [
            ({"run_errors": [404], "workload_errors": [503]}, None),
            ({"run_errors": [404, 404, 404]}, "run status.*HTTP 404"),
            ({"workload_errors": [404]}, "workload tag.*HTTP 404"),
            ({"run_errors": [503, 503, 503]}, "run status.*HTTP 503"),
            ({"run_errors": [403]}, "run status.*HTTP 403"),
            ({"run_errors": [408, 429], "workload_errors": [503]}, "workload tag.*HTTP 503"),
            ({"dispatch": 503}, "HTTP 503"),
        ]
        with patch.dict(os.environ, env, clear=True), patch.object(deploy.release_policy, "recheck", return_value=True):
            for faults, failure in cases:
                harness = LocalHarness(self.values, **faults)
                with (self.subTest(faults=faults), patch.object(deploy.subprocess, "run", harness.request),
                      patch.object(deploy.time, "sleep"), patch("sys.stderr", new_callable=io.StringIO) as log,
                      patch("sys.stdout", new_callable=io.StringIO) as output):
                    if failure:
                        with self.assertRaisesRegex(RuntimeError, failure) as raised:
                            deploy.apply(self.target, tag)
                        self.assertNotIn("sensitive-body", str(raised.exception))
                        self.assertNotIn("Harness main records", output.getvalue())
                    else:
                        deploy.apply(self.target, tag)
                        self.assertIn("HTTP 404", log.getvalue())
                        self.assertIn("HTTP 503", log.getvalue())
                        self.assertIn(f"Harness main records `{self.target['repository']}:{tag}`", output.getvalue())
                    self.assertNotIn("sensitive-body", log.getvalue() + output.getvalue())
                    self.assert_one_release(harness, tag)

    def test_initial_publication_cannot_apply_even_with_credentials(self):
        env = {**self.release_environment(), "OPERATION": "publish-initial", "GITHUB_EVENT_NAME": "workflow_dispatch"}
        with patch.dict(os.environ, env, clear=True), patch.object(deploy, "gh") as gh:
            with self.assertRaisesRegex(RuntimeError, "Initial publication"):
                deploy.apply(self.target, deploy.image_tag(env))
            gh.assert_not_called()

    def test_pr_cannot_trigger_deployment(self):
        with patch.dict(os.environ, {"GITHUB_EVENT_NAME": "pull_request", "GITHUB_REF": "refs/heads/main"}, clear=True):
            with patch.object(deploy, "gh"), self.assertRaisesRegex(RuntimeError, "restricted"):
                deploy.apply(self.target, self.tag)

    def test_manual_execution_on_another_branch_cannot_trigger_deployment(self):
        with patch.dict(os.environ, {"GITHUB_EVENT_NAME": "workflow_dispatch", "GITHUB_REF": "refs/heads/feature"}, clear=True):
            with patch.object(deploy, "gh"), self.assertRaisesRegex(RuntimeError, "restricted"):
                deploy.apply(self.target, self.tag)

    def test_dispatch_confirms_exact_remote_run_and_workload_without_changing_bootstrap_settings(self):
        env = self.release_environment()
        tag = deploy.image_tag(env)
        self.values["workload"]["containers"][0]["image"]["tag"] = tag
        self.values["ingresses"][0]["rules"][0]["host"] = "observed.example"
        harness = LocalHarness(self.values)
        with patch.dict(os.environ, env, clear=True), patch.object(deploy.subprocess, "run", harness.request):
            with patch.object(deploy.release_policy, "recheck", return_value=True), patch("sys.stdout", new_callable=io.StringIO) as output:
                deploy.apply(self.target, tag)
            self.assert_one_release(harness, tag)
            self.assertIn(f"Harness main records `{self.target['repository']}:{tag}`", output.getvalue())
            self.assertIn("https://observed.example", output.getvalue())
            self.assertIn("/actions/runs/12", output.getvalue())

    def test_ambiguous_dispatch_failed_run_timeouts_and_unobserved_tags_are_not_retried(self):
        env = self.release_environment()
        tag = deploy.image_tag(env)
        failures = [
            ({"dispatch": TimeoutError("uncertain")}, TimeoutError, "uncertain"),
            ({"dispatch": TimeoutExpired("gh", 60)}, deploy.GitHubRequestError, "timed out"),
            ({"dispatch": {}}, KeyError, "workflow_run_id"),
            ({"dispatch": {"workflow_run_id": True}}, RuntimeError, "no valid run ID"),
            ({"run": {"status": "completed", "conclusion": "failure"}}, RuntimeError, "ended with failure"),
            ({"run": {"status": "in_progress"}}, RuntimeError, "Timed out"),
            ({}, RuntimeError, "Timed out"),
        ]
        with patch.dict(os.environ, env, clear=True), patch.object(deploy.time, "sleep"):
            with patch.object(deploy.release_policy, "recheck", return_value=True), patch.object(deploy, "POLL_ATTEMPTS", 1):
                for faults, error, reason in failures:
                    harness = LocalHarness(self.values, **faults)
                    with (self.subTest(faults=faults), patch.object(deploy.subprocess, "run", harness.request),
                          patch("sys.stdout", new_callable=io.StringIO) as output):
                        with self.assertRaisesRegex(error, reason):
                            deploy.apply(self.target, tag)
                        self.assert_one_release(harness, tag)
                        self.assertNotIn("Harness main records", output.getvalue())

    def test_mismatched_commit_run_or_attempt_is_rejected(self):
        environment = self.release_environment()
        tags = ["sha-previous", "sha-" + "b" * 40 + "-run-42-1", "sha-" + "a" * 40 + "-run-43-1", "sha-" + "a" * 40 + "-run-42-2"]
        for tag in tags:
            with self.subTest(tag=tag), patch.dict(os.environ, environment, clear=True):
                with self.assertRaisesRegex(ValueError, "IMAGE_TAG must match"):
                    deploy.apply(self.target, tag)

    def test_image_tags_reject_invalid_run_counters_and_excessive_length(self):
        environment = {"GITHUB_SHA": "a" * 40, "GITHUB_RUN_ID": "42", "GITHUB_RUN_ATTEMPT": "1"}
        for invalid in [{"GITHUB_RUN_ID": "0"}, {"GITHUB_RUN_ATTEMPT": "0"}, {"GITHUB_RUN_ID": "４２"}, {"GITHUB_RUN_ID": "1" * 100}]:
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                deploy.image_tag({**environment, **invalid})


if __name__ == "__main__":
    unittest.main()
