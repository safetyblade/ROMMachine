import io
import pathlib
import re
import unittest
import zipfile

from perf03_inventory import LEGACY, MODERN, NATIVE, engine_row, revision_for_manifest


class InventoryTest(unittest.TestCase):
    def test_registry_coverage(self):
        root = pathlib.Path(__file__).resolve().parents[2]
        coreid = root / "retrograde-app-shared/src/main/java/com/swordfish/lemuroid/lib/library/CoreID.kt"
        configured = set(re.findall(r'"lib([^"]+)_libretro_android\.so"', coreid.read_text()))
        self.assertEqual(configured, set(LEGACY) | set(MODERN))
        self.assertEqual(len(LEGACY) + len(MODERN) + len(NATIVE), 32)
        system_id = coreid.with_name("SystemID.kt")
        configured_systems = set(re.findall(r'\b[A-Z0-9_]+\("([^"]+)"\)', system_id.read_text()))
        systems = set().union(*LEGACY.values(), *(row[0] for row in MODERN.values()),
                              *(row[0] for row in NATIVE.values()))
        self.assertEqual(configured_systems, systems)
        self.assertEqual(len(systems), 34)

    def test_vita_revision_requires_packaged_library_digest(self):
        systems, libraries, manifest = NATIVE["vita3k"]
        blob = io.BytesIO()
        with zipfile.ZipFile(blob, "w") as apk:
            apk.writestr("assets/cartdeck/vita3k.properties",
                         "revision=" + "a" * 40 + "\nlibrary.libVita3K.so.sha256=" + "b" * 64)
        with zipfile.ZipFile(blob) as apk:
            for digest, expected in [("b" * 64, "a" * 40), ("c" * 64, None)]:
                records = {"lib/arm64-v8a/libVita3K.so": {
                    "sha256": digest, "size_bytes": "5", "elf_16kb": "ELF_16KB_PASS"}}
                row = engine_row("vita3k", systems, libraries, records, apk, manifest)
                self.assertTrue(row["packaged"])
                self.assertEqual(row["components"][0]["upstream_revision_verified_by_digest"], expected)

    def test_packaging_is_not_acceptance_and_manifest_requires_digest(self):
        blob = io.BytesIO()
        with zipfile.ZipFile(blob, "w") as apk:
            apk.writestr("assets/cartdeck/test.properties", "revision=" + "a" * 40 + "\ncore.sha256=" + "b" * 64)
        records = {"lib/arm64-v8a/test.so": {"sha256": "b" * 64, "size_bytes": "5", "elf_16kb": "ELF_16KB_PASS"}}
        with zipfile.ZipFile(blob) as apk:
            row = engine_row("test", ["sample"], ["test.so"], records, apk, "cartdeck/test.properties")
            self.assertTrue(row["packaged"])
            self.assertEqual(row["physical_acceptance"], "NOT_TESTED")
            self.assertEqual(row["components"][0]["upstream_revision_verified_by_digest"], "a" * 40)
            self.assertIsNone(row["metrics"]["cold_launch_ms"])
            missing = engine_row("test", ["sample"], ["other.so"], records, apk)
            self.assertFalse(missing["packaged"])
            self.assertIsNone(missing["components"][0]["sha256"])
        self.assertIsNone(revision_for_manifest({"revision": "a" * 40, "core.sha256": "c" * 64},
                                                "test.so", "b" * 64))
