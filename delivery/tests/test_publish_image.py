import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / "publish-image.sh"


class VerifiedImageTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        sha = "a" * 40
        self.env = {"APP_NAME": "blog", "GITHUB_SHA": sha, "GITHUB_RUN_ID": "42",
                    "GITHUB_RUN_ATTEMPT": "2", "REGISTRY_IMAGE": "apps/blog", "REGISTRY_HOST": "registry.example",
                    "IMAGE": f"registry.example/apps/blog:sha-{sha}-run-42-2", "RUNNER_TEMP": temp.name,
                    "PATH": f"{temp.name}:{os.environ['PATH']}", "GITHUB_STEP_SUMMARY": str(self.root / "summary"),
                    "HARNESS_ACTIONS_TOKEN": "fixture", "DIGEST": "sha256:" + "e" * 64}
        image = self.root / "image"
        image.mkdir()
        self.labels = {"org.opencontainers.image.title": "blog", "org.opencontainers.image.revision": sha,
                       "xyz.robinjoon.ci.run": "42", "xyz.robinjoon.ci.attempt": "1"}
        self.config = {"Os": "linux", "Architecture": "amd64", "Config": {"Labels": self.labels}}
        self.save_archive()
        docker = self.root / "docker"
        docker.write_text("""#!/usr/bin/env bash
set -eu
case "$1" in
  load) test -f image.tar ;;
  tag) test "$2" = "$REGISTRY_IMAGE:$GITHUB_SHA" && test "$3" = "$IMAGE" && touch "$RUNNER_TEMP/tagged" ;;
  image)
    if [[ "$#" == 3 && "$3" == "$REGISTRY_IMAGE:$GITHUB_SHA" ]]; then cat "$RUNNER_TEMP/config.json"
    elif [[ "$3" == "$IMAGE" && "$4" == --format ]]; then jq -r '.[0].Id' "$RUNNER_TEMP/config.json"
    else exit 2; fi ;;
  push) test "$2" = --platform && test "$3" = linux/amd64 && test "$4" = "$IMAGE"
    echo "tag: digest: $DIGEST size: 1234" ;;
  buildx) test "$4" = --raw && test "$5" = "$REGISTRY_HOST/$REGISTRY_IMAGE@$DIGEST"
    cat "$RUNNER_TEMP/manifest.json" ;;
  *) exit 3 ;;
esac
""")
        docker.chmod(0o755)

    def save_archive(self, store="classic", tags=None):
        config = json.dumps({"os": "linux", "architecture": "amd64", "config": {"Labels": self.labels}}).encode()
        digest = hashlib.sha256(config).hexdigest()
        self.archive_digest = "sha256:" + digest
        self.config["Id"] = self.archive_digest if store == "classic" else self.env["DIGEST"]
        config_path = f"{digest}.json" if store == "classic" else f"blobs/sha256/{digest}"
        name = self.env["REGISTRY_IMAGE"] + ":" + self.env["GITHUB_SHA"]
        if tags is None:
            tags = [name if store == "classic" else "docker.io/" + name]
        manifest = json.dumps([{"Config": config_path, "RepoTags": tags, "Layers": []}]).encode()
        image = self.root / "image/image.tar"
        with tarfile.open(image, "w") as archive:
            for path, data in [(config_path, config), ("manifest.json", manifest)]:
                info = tarfile.TarInfo(path)
                info.size = len(data)
                archive.addfile(info, io.BytesIO(data))
        image.with_suffix(".sha256").write_text(hashlib.sha256(image.read_bytes()).hexdigest() + "  image.tar\n")

    def command(self, name):
        (self.root / "config.json").write_text(json.dumps([self.config]))
        return subprocess.run(["bash", SCRIPT, name], env=self.env, capture_output=True, text=True)

    def test_retry_loads_earlier_verified_attempt_of_this_app_sha_and_run(self):
        result = self.command("load")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue((self.root / "tagged").is_file())

    def test_mismatched_image_provenance_platform_or_bytes_cannot_be_tagged(self):
        for key, value in [("org.opencontainers.image.title", "other"), ("xyz.robinjoon.ci.run", "1"),
                           ("org.opencontainers.image.revision", "b" * 40), ("xyz.robinjoon.ci.attempt", "3")]:
            old = self.labels[key]
            self.labels[key] = value
            self.assertNotEqual(self.command("load").returncode, 0)
            self.labels[key] = old
        self.config["Architecture"] = "arm64"
        self.assertNotEqual(self.command("load").returncode, 0)
        self.config["Architecture"] = "amd64"
        (self.root / "image/image.tar").write_bytes(b"changed")
        self.assertNotEqual(self.command("load").returncode, 0)
        self.assertFalse((self.root / "tagged").exists())

    def test_archive_of_another_app_or_revision_cannot_be_published(self):
        for tag in ["apps/other:" + self.env["GITHUB_SHA"], "apps/blog:" + "b" * 40]:
            self.save_archive(tags=[tag])
            self.assertNotEqual(self.command("load").returncode, 0)
            self.assertNotEqual(self.command("push").returncode, 0)
            self.assertFalse((self.root / "release.txt").exists())

    def test_classic_and_containerd_require_the_verified_archive_config_in_the_pushed_manifest(self):
        manifest = self.root / "manifest.json"
        for store in ["classic", "containerd"]:
            with self.subTest(store=store):
                self.save_archive(store)
                result = self.command("load")
                self.assertEqual(result.returncode, 0, result.stderr)
                for invalid in [{"config": {"digest": self.env["DIGEST"]}, "layers": []}, {"manifests": []}]:
                    manifest.write_text(json.dumps({"schemaVersion": 2, **invalid}))
                    self.assertNotEqual(self.command("push").returncode, 0)
                    self.assertFalse((self.root / "release.txt").exists())
                manifest.write_text(json.dumps({"schemaVersion": 2, "config": {"digest": self.archive_digest}, "layers": []}))
                result = self.command("push")
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn("registry.example/apps/blog@" + self.env["DIGEST"], (self.root / "summary").read_text())
                (self.root / "release.txt").unlink()

    def test_only_initial_dispatch_can_push_without_harness(self):
        del self.env["HARNESS_ACTIONS_TOKEN"]
        self.assertEqual(self.command("load").returncode, 0)
        (self.root / "manifest.json").write_text(json.dumps({
            "schemaVersion": 2, "config": {"digest": self.archive_digest}, "layers": []}))
        for operation in ["", "rebuild"]:
            self.env.update(OPERATION=operation)
            self.assertNotEqual(self.command("push").returncode, 0)
        self.env.update(OPERATION="publish-initial", GITHUB_EVENT_NAME="workflow_dispatch",
                        GITHUB_REF="refs/heads/main", REQUESTED_APP="blog")
        for key, value in [("GITHUB_EVENT_NAME", "push"), ("GITHUB_REF", "refs/heads/topic"), ("REQUESTED_APP", "other")]:
            original = self.env[key]
            self.env[key] = value
            self.assertNotEqual(self.command("push").returncode, 0)
            self.env[key] = original
        self.assertFalse((self.root / "push.log").exists())
        result = self.command("push")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(self.env["DIGEST"], (self.root / "release.txt").read_text())
