"""Exercise actual retry script with a fake Gradle executable; no network or sleeps."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().with_name("retry_gradle_transport.sh")


class TransportTest(unittest.TestCase):
    def run_case(self, scenario, route="central"):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp)
            (p / "sleep").write_text("#!/bin/sh\nexit 0\n")
            (p / "gradle").write_text(
                """#!/bin/bash
printf '%s|%s\\n' "$CARTDECK_MAVEN_CENTRAL_ROUTE" "$*" >> "$TRACE"
if [[ "$SCENARIO" == fail-test ]]; then
  echo '1 tests completed, 1 failed'
  echo "Could not GET 'https://repo.maven.apache.org/maven2/example'. Received status code 429"
  exit 7
fi
if [[ "$SCENARIO" == lint ]]; then
  echo 'Test.kt:63:1 Needless blank line(s)'
  exit 8
fi
if [[ "$SCENARIO" == transport && "$CARTDECK_MAVEN_CENTRAL_ROUTE" == google ]]; then exit 0; fi
if [[ "$SCENARIO" == mirror-fail && "$CARTDECK_MAVEN_CENTRAL_ROUTE" == central ]]; then exit 0; fi
if [[ "$SCENARIO" == mirror-fail ]]; then
  echo "Could not GET 'https://maven-central.storage-download.googleapis.com/maven2/example'. Received status code 503"
else
  if [[ "$CARTDECK_MAVEN_CENTRAL_ROUTE" == google ]]; then
    echo "Could not GET 'https://maven-central.storage-download.googleapis.com/maven2/example'. Received status code 429"
  else
    echo "Could not GET 'https://repo.maven.apache.org/maven2/example'. Received status code 429"
  fi
fi
exit 9
"""
            )
            for name in ("sleep", "gradle"):
                (p / name).chmod(0o755)
            env = dict(os.environ, PATH=f"{p}:{os.environ['PATH']}", TRACE=str(p / "trace"),
                       SCENARIO=scenario, CARTDECK_MAVEN_CENTRAL_ROUTE=route, RUNNER_TEMP=tmp)
            result = subprocess.run(
                ["bash", str(SCRIPT), str(p / "gradle"), "ktlintCheck", "test", "assemble"],
                env=env, capture_output=True, text=True, check=False,
            )
            return result.returncode, (p / "trace").read_text().splitlines()

    def test_central_to_google_preserves_tasks(self):
        self.assertEqual(self.run_case("transport"),
                         (0, ["central|ktlintCheck test assemble", "google|ktlintCheck test assemble"]))

    def test_mirror_to_central(self):
        self.assertEqual(self.run_case("mirror-fail", "google"),
                         (0, ["google|ktlintCheck test assemble", "central|ktlintCheck test assemble"]))

    def test_assertion_is_not_retried(self):
        self.assertEqual(self.run_case("fail-test"), (7, ["central|ktlintCheck test assemble"]))

    def test_lint_is_not_retried(self):
        self.assertEqual(self.run_case("lint"), (8, ["central|ktlintCheck test assemble"]))

    def test_failure_is_bounded(self):
        self.assertEqual(self.run_case("persistent"),
                         (9, ["central|ktlintCheck test assemble", "google|ktlintCheck test assemble",
                              "central|ktlintCheck test assemble"]))


if __name__ == "__main__":
    unittest.main()
