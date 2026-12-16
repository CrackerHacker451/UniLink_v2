"""Exercise retry decisions with a fake wrapper and no network."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / '.github/scripts/gradle-check.sh'


class GradleRetry(unittest.TestCase):
    def check(self, error, recover, expected, attempts):
        with tempfile.TemporaryDirectory() as cwd:
            root = Path(cwd)
            for name, body in [('sleep', 'exit 0'), ('gradlew', """
if [ -e called ] && [ "$RECOVER" = yes ]; then exit 0; fi
touch called
echo "$ERROR"
exit 7""")]:
                path = root / name
                path.write_text('#!/bin/sh\n' + body)
                path.chmod(0o755)
            env = dict(os.environ, PATH=cwd + os.pathsep + os.environ['PATH'], ERROR=error, RECOVER=recover)
            result = subprocess.run(['bash', SCRIPT, ':app:assembleDebug'], cwd=cwd, env=env, capture_output=True)
            self.assertEqual(result.returncode, expected, result.stderr)
            self.assertEqual(len(list((root / 'build/ci-logs').glob('*.log'))), attempts)

    def test_temporary_failure_recovers(self):
        self.check('Could not GET dependency. Read timed out', 'yes', 0, 2)

    def test_persistent_failure_stops(self):
        self.check('Could not resolve plugin. Received status code 503', 'no', 7, 2)

    def test_code_and_configuration_failures_are_final(self):
        for error in ['Compilation error', 'Could not GET file status code 404', 'Test timed out',
                      'Could not resolve dependency: PKIX', 'Could not GET url: timeout. Compilation failed']:
            self.check(error, 'yes', 7, 1)


if __name__ == '__main__':
    unittest.main()
