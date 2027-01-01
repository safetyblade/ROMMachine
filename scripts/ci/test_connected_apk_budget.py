"""Exercise the actual standalone size check on small sparse fixtures."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile


class ConnectedBudgetTest(unittest.TestCase):
    def test_budget_scope(self):
        verifier = Path(__file__).with_name("verify_standalone_apk.sh").read_text()
        check = verifier.split('python3 - "$source" <<\'PY\'\n', 1)[1].split("\nPY\n", 1)[0]
        with tempfile.TemporaryDirectory() as tmp:
            expected = Path(tmp, "work/connected/vita/jniLibs/arm64-v8a/libVita3K.so")
            expected.parent.mkdir(parents=True)
            expected.write_bytes(b"verified")

            def verify(mib=283, limit=288, scoped=True, vita=b"verified", extra=None):
                apk = Path(tmp, "test.apk")
                with apk.open("wb") as fp:
                    fp.seek(mib << 20)
                    with zipfile.ZipFile(fp, "w") as bundle:
                        bundle.writestr("lib/arm64-v8a/libVita3K.so", vita)
                        if extra:
                            bundle.writestr(extra, b"unexpected")
                env = dict(os.environ, CARTDECK_APK_MAX_MIB=str(limit),
                           CARTDECK_COMPLETE_ARM64_VITA=str(int(scoped)))
                return subprocess.run([sys.executable, "-c", check, str(apk)], cwd=tmp,
                                      env=env, capture_output=True, text=True)

            self.assertEqual(verify().returncode, 0)
            self.assertIn("exceeds 288", verify(mib=288).stderr)
            self.assertIn("exceeds 256", verify(limit=256, scoped=False).stderr)
            self.assertIn("differs", verify(vita=b"wrong").stderr)
            self.assertIn("Unexpected", verify(limit=512).stderr)
            self.assertNotEqual(verify(extra="lib/x86/libtest.so").returncode, 0)
            for name in ("lib/arm64-v8a/libarmsx3-core.so", "assets/cartdeck/ps3/test",
                         "lib/arm64-v8a/librpcs3_libretro.so", "lib/arm64-v8a/libcartdeckps3vulkanhost.so"):
                self.assertIn("Retired PS3", verify(extra=name).stderr)
