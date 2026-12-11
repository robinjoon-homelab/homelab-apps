import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / "publish-image.sh"


class VerifiedImageTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        sha = "a" * 40
        self.env = {**os.environ, "APP_NAME": "blog", "GITHUB_SHA": sha, "GITHUB_RUN_ID": "42",
                    "GITHUB_RUN_ATTEMPT": "2", "REGISTRY_IMAGE": "apps/blog", "REGISTRY_HOST": "registry.example",
                    "IMAGE": f"registry.example/apps/blog:sha-{sha}-run-42-2", "RUNNER_TEMP": temp.name,
                    "PATH": f"{temp.name}:{os.environ['PATH']}", "GITHUB_STEP_SUMMARY": str(self.root / "summary"),
                    "HARNESS_ACTIONS_TOKEN": "fixture", "DIGEST": "sha256:" + "e" * 64, "CONFIG": "sha256:" + "f" * 64}
        image = self.root / "image"
        image.mkdir()
        (image / "image.tar").write_bytes(b"verified")
        (image / "image.sha256").write_text(hashlib.sha256(b"verified").hexdigest() + "  image.tar\n")
        self.labels = {"org.opencontainers.image.title": "blog", "org.opencontainers.image.revision": sha,
                       "xyz.robinjoon.ci.run": "42", "xyz.robinjoon.ci.attempt": "1"}
        self.config = {"Os": "linux", "Architecture": "amd64", "Config": {"Labels": self.labels}}
        docker = self.root / "docker"
        docker.write_text("""#!/usr/bin/env bash
set -eu
case "$1" in
  load) test -f image.tar ;;
  tag) test "$2" = "$REGISTRY_IMAGE:$GITHUB_SHA" && test "$3" = "$IMAGE" && touch "$RUNNER_TEMP/tagged" ;;
  image)
    if [[ "$#" == 3 && "$3" == "$REGISTRY_IMAGE:$GITHUB_SHA" ]]; then cat "$RUNNER_TEMP/config.json"
    elif [[ "$3" == "$IMAGE" && "$4" == --format ]]; then echo "$CONFIG"
    else exit 2; fi ;;
  push) test "$2" = --platform && test "$3" = linux/amd64 && test "$4" = "$IMAGE"
    echo "tag: digest: $DIGEST size: 1234" ;;
  buildx) test "$4" = --raw && test "$5" = "$REGISTRY_HOST/$REGISTRY_IMAGE@$DIGEST"
    cat "$RUNNER_TEMP/manifest.json" ;;
  *) exit 3 ;;
esac
""")
        docker.chmod(0o755)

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

    def test_only_registry_manifest_with_verified_config_is_recorded(self):
        manifest = self.root / "manifest.json"
        manifest.write_text(json.dumps({"schemaVersion": 2, "config": {"digest": "unexpected"}}))
        self.assertNotEqual(self.command("push").returncode, 0)
        self.assertFalse((self.root / "release.txt").exists())
        manifest.write_text(json.dumps({"schemaVersion": 2, "config": {"digest": self.env["CONFIG"]}}))
        result = self.command("push")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("registry.example/apps/blog@" + self.env["DIGEST"], (self.root / "summary").read_text())
