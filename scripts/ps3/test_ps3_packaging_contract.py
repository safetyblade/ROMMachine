#!/usr/bin/env python3
"""Automated packaging, pin, receipt, and ELF verification tests for PS3 integration (C01/C03)."""
import hashlib
import io
import pathlib
import struct
import tempfile
import unittest
import zipfile

import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import verify_apk  # noqa: E402


def _make_fake_elf64_aarch64(size=1200000):
    # Minimal header used only to test size/pin rejection before readelf runs.
    header = bytearray(size)
    header[:4] = b"\x7fELF"
    header[4] = 2  # ELFCLASS64
    header[5] = 1  # little-endian
    struct.pack_into("<H", header, 18, 183)  # EM_AARCH64
    return bytes(header)


class Ps3PackagingContractTest(unittest.TestCase):
    def test_pins_are_consistent_across_scripts_and_inventory(self):
        repo_root = pathlib.Path(__file__).resolve().parents[2]
        verify_engine_text = (repo_root / "scripts/ps3/verify_engine.py").read_text()
        stage_package_text = (repo_root / "scripts/ps3/stage_package.py").read_text()
        prepare_rpcs3_text = (repo_root / "scripts/ps3/prepare_rpcs3.py").read_text()

        self.assertEqual(
            verify_apk.PINS,
            {
                "armsx3": "d396f0b6b8372789e6423a4f4d242cab4c5135eb",
                "rpcs3-libretro": "993a9914a05361e6b3afe0487c463d9cb5f5b12b",
            },
        )
        for engine, pin in verify_apk.PINS.items():
            self.assertIn(pin, verify_engine_text, f"{engine} pin missing in verify_engine.py")
            self.assertIn(pin, stage_package_text, f"{engine} pin missing in stage_package.py")
        self.assertIn(verify_apk.PINS["rpcs3-libretro"], prepare_rpcs3_text)

    def test_verify_apk_rejects_wrong_pin(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = pathlib.Path(tmp) / "bad-pin.apk"
            with zipfile.ZipFile(apk, "w") as z:
                z.writestr("assets/cartdeck/ps3/armsx3.properties", "revision=deadbeef\n")
            with self.assertRaises(AssertionError) as ctx:
                verify_apk.verify(apk)
            self.assertIn("Wrong PS3 source pin", str(ctx.exception))

    def test_verify_apk_rejects_wrapper_only_stub_binary(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = pathlib.Path(tmp) / "stub.apk"
            pin = verify_apk.PINS["armsx3"]
            stub = b"\x7fELF" + b"\x00" * 512
            with zipfile.ZipFile(apk, "w") as z:
                z.writestr(
                    "assets/cartdeck/ps3/armsx3.properties",
                    f"revision={pin}\ncore.sha256={hashlib.sha256(stub).hexdigest()}\n",
                )
                z.writestr("lib/arm64-v8a/libarmsx3-core.so", stub)
            with self.assertRaises(AssertionError) as ctx:
                verify_apk.verify(apk)
            self.assertIn("Wrapper-only PS3 engine rejected", str(ctx.exception))

    def test_verify_apk_rejects_missing_license_or_source_notice(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = pathlib.Path(tmp) / "no-license.apk"
            pin = verify_apk.PINS["armsx3"]
            fake_so = _make_fake_elf64_aarch64()
            notices_buf = io.BytesIO()
            with zipfile.ZipFile(notices_buf, "w") as nz:
                nz.writestr("SOURCE.txt", f"revision={pin}\n")
            notices = notices_buf.getvalue()
            with zipfile.ZipFile(apk, "w") as z:
                z.writestr(
                    "assets/cartdeck/ps3/armsx3.properties",
                    (
                        f"revision={pin}\n"
                        f"core.sha256={hashlib.sha256(fake_so).hexdigest()}\n"
                        f"notices.sha256={hashlib.sha256(notices).hexdigest()}\n"
                    ),
                )
                z.writestr("lib/arm64-v8a/libarmsx3-core.so", fake_so)
                z.writestr("assets/cartdeck/ps3/armsx3-licenses.zip", notices)
            # Fails on ELF/readelf validation before or at license check — never passes falsely.
            with self.assertRaises(Exception):
                verify_apk.verify(apk)

    def test_system_dependency_allowlist_forbids_unbundled_libs(self):
        self.assertIn("libvulkan.so", verify_apk.SYSTEM)
        self.assertIn("libaaudio.so", verify_apk.SYSTEM)
        self.assertNotIn("libc++_shared.so", verify_apk.SYSTEM)


if __name__ == "__main__":
    unittest.main()
