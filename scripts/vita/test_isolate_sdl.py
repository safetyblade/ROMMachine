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

    def test_partial_pages_and_screen_vertex_visibility(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            header = root / "vita3k/renderer/include/renderer/vulkan/types.h"
            screen = root / "vita3k/renderer/src/vulkan/screen_filters.cpp"
            header.parent.mkdir(parents=True)
            screen.parent.mkdir(parents=True)
            header.write_text("bool always_trap = false, bool cover_everything = false")
            screen.write_text("screen.current_cmd_buffer.updateBuffer(vao.buffer, screen.swapchain_image_idx * "
                              "sizeof(screen_vertices_t), sizeof(screen_vertices_t), &vertex_buffer_data);")
            isolate_sdl.patch_vulkan_visibility(root)
            self.assertIn("cover_everything = true", header.read_text())
            self.assertLess(screen.read_text().index("updateBuffer"), screen.read_text().index("pipelineBarrier"))
            self.assertIn("eVertexAttributeRead", screen.read_text())
            with self.assertRaises(ValueError):
                isolate_sdl.patch_vulkan_visibility(root)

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
