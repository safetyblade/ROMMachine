import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import isolate_sdl


class IsolationTest(unittest.TestCase):
    def test_relocates_java_and_jni_without_changing_vita_namespace(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "Bridge.java"
            source.write_bytes(
                b"package org.libsdl.app;\n"
                b"// org_libsdl_app org/libsdl/app org.vita3k.emulator\n"
            )
            with patch.object(isolate_sdl, "git", return_value=b"Bridge.java\0"):
                self.assertEqual(isolate_sdl.relocate(root, ["Bridge.java"]), ["Bridge.java"])
            content = source.read_bytes()
            self.assertIn(b"dev.prestwich.cartdeck.vita.sdl", content)
            self.assertIn(b"dev_prestwich_cartdeck_vita_sdl", content)
            self.assertIn(b"dev/prestwich/cartdeck/vita/sdl", content)
            self.assertIn(b"org.vita3k.emulator", content)
            for old in isolate_sdl.REPLACEMENTS:
                self.assertNotIn(old, content)

    def test_rejects_symlink(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            original = root / "Original.java"
            original.write_bytes(b"org.libsdl.app")
            (root / "Link.java").symlink_to(original)
            with patch.object(isolate_sdl, "git", return_value=b"Link.java\0"):
                with self.assertRaisesRegex(ValueError, "Unsafe source"):
                    isolate_sdl.relocate(root, ["."])
            self.assertEqual(original.read_bytes(), b"org.libsdl.app")
