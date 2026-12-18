import json
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch

import stage_component


def arm64_elf():
    data = bytearray(120)
    data[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<HH", data, 16, 3, 183)
    struct.pack_into("<Q", data, 32, 64)
    struct.pack_into("<HH", data, 54, 56, 1)
    struct.pack_into("<I", data, 64, 1)
    struct.pack_into("<Q", data, 112, 16384)
    return data


class StageComponentTest(unittest.TestCase):
    def setUp(self):
        work = self.enterContext(tempfile.TemporaryDirectory())
        root = Path(work)
        self.source = root / "upstream"
        self.vcpkg = root / "vcpkg"
        self.destination = root / "component"
        self.binary = root / "libVita3K.so"
        self.binary.write_bytes(arm64_elf())
        for name in stage_component.ASSET_DIRECTORIES:
            asset = self.source / "android/app/assets" / name / "test.txt"
            asset.parent.mkdir(parents=True)
            asset.write_text(name)
        (self.source / "COPYING.txt").write_text("license fixture")

    def stage(self, library="libc.so", omit=None):
        symbols = "\n".join("FUNC GLOBAL DEFAULT 5 " + name for name in
                            ("Java_org_vita3k_emulator_NativeLib_init", "SDL_main",
                             "Java_org_vita3k_emulator_NativeLib_cartdeckGuestRunning",
                             "Java_org_vita3k_emulator_NativeLib_cartdeckPresented")
                            if name != omit)
        responses = [stage_component.REVISION, stage_component.VCPKG, " abc external/sdl",
                     f"(NEEDED) Shared library: [{library}]", symbols]
        with patch.object(stage_component, "output", side_effect=responses):
            stage_component.stage(self.binary, self.source, self.vcpkg, self.destination)

    def test_stages_binary_assets_and_hashes(self):
        self.stage("libGLESv1_CM.so")
        receipt = json.loads((self.destination / "component.json").read_text())
        library = "jniLibs/arm64-v8a/libVita3K.so"
        self.assertEqual(receipt["files"][library], stage_component.sha256(self.binary))
        self.assertEqual(receipt["system_dependencies"], ["libGLESv1_CM.so"])
        self.assertEqual(len(receipt["files"]), 6)
        manifest = self.destination / "assets/cartdeck/vita3k.properties"
        self.assertEqual(manifest.read_text(), f"revision={stage_component.REVISION}\n"
                         f"library.libVita3K.so.sha256={stage_component.sha256(self.binary)}\n")

    def test_rejects_unbundled_dependency(self):
        with self.assertRaisesRegex(ValueError, "Unexpected Android dependency closure"):
            self.stage("libSDL3.so")
        self.assertFalse(self.destination.exists())

    def test_rejects_host_without_presentation_signals(self):
        for signal in ("cartdeckGuestRunning", "cartdeckPresented"):
            with self.subTest(signal=signal), self.assertRaisesRegex(ValueError, signal):
                self.stage(omit=f"Java_org_vita3k_emulator_NativeLib_{signal}")
            self.assertFalse(self.destination.exists())

    def test_rejects_4k_only_binary(self):
        data = arm64_elf()
        struct.pack_into("<Q", data, 112, 4096)
        self.binary.write_bytes(data)
        with self.assertRaisesRegex(ValueError, "16 KiB"):
            self.stage()
        self.assertFalse(self.destination.exists())


if __name__ == "__main__":
    unittest.main()
