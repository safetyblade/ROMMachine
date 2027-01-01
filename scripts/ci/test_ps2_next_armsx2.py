#!/usr/bin/env python3
"""Offline, deterministic fail-closed tests for PS2-NEXT-A native verification."""
import pathlib
import struct
import subprocess
import tempfile
import unittest
from unittest.mock import Mock, patch

import ps2_next_armsx2 as candidate


def fake_elf(machine=183, align=16384, shared=3):
    """Construct an ELF64 header + one PT_LOAD (no real native code)."""
    value = bytearray(128)
    value[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<H", value, 16, shared)
    struct.pack_into("<H", value, 18, machine)
    struct.pack_into("<Q", value, 32, 64)
    struct.pack_into("<H", value, 54, 56)
    struct.pack_into("<H", value, 56, 1)
    struct.pack_into("<I", value, 64, 1)
    struct.pack_into("<Q", value, 64 + 48, align)
    return bytes(value)


def dyn_symbols(missing=None):
    return "\n".join(
        "  1: 00000000 1 FUNC GLOBAL DEFAULT 1 " + value
        for value in candidate.REQUIRED_JNI if value != missing
    )


class NativeGuardTests(unittest.TestCase):
    def test_compressed_header_limits_before_allocation(self):
        with tempfile.TemporaryDirectory() as directory:
            root = pathlib.Path(directory)
            path = root / "pcsx2/CDVD/CsoFileReader.cpp"
            path.parent.mkdir(parents=True)
            path.write_text("""m_frameSize = hdr.frame_size;
m_index = std::make_unique<u32[]>(indexSize);
\tif (fread(m_index.get(), sizeof(u32), indexSize, m_src) != indexSize)
const u32 frame = chunkID;
if (!compressed)
m_file_cache_size - frameRawPos, frameRawSize);
return success ? m_frameSize : 0;
success = (res > 0);""")
            candidate.patch_compressed_media(root)
            self.assertIn("m_index = std::make_unique_for_overwrite<u32[]>(indexSize);", path.read_text())
            guard = path.read_text().split("m_frameSize = hdr.frame_size;")[0]
            source = """
#include <cassert>
#include <cstdint>
using u32 = uint32_t;
using u64 = uint64_t;
using s64 = int64_t;
struct Header { u64 total_bytes; u32 frame_size,align; };
struct Error { static void SetString(void*, const char*) {} };
namespace FileSystem { s64 FSize64(s64 length){return length;} }
bool check(Header hdr, s64 m_src, u32 m_dataoffset=0){
    void* error=nullptr;
""" + guard + """
    return true;
}
int main(){
    Header h{4097,2048,0};
    assert(check(h,32) && !check(h,31) && !check(h,32,1) && !check(h,-1));
    assert(!check({4096,2048,27},100));
    assert(!check({4096,1u<<27,0},100));
    assert(!check({UINT64_MAX,2048,0},INT64_MAX));
    assert(!check({0,2048,0},100));
}
"""
            binary = root / "header"
            subprocess.run(["c++", "-std=c++17", "-x", "c++", "-", "-o", binary],
                           input=source, text=True, check=True)
            subprocess.run([binary], check=True)


    def test_foojay_dependency_failure_retries_pinned_command(self):
        failed = Mock()
        failed.stdout = iter([
            "Could not resolve plugin artifact org.gradle.toolchains.foojay-resolver-convention\n",
        ])
        failed.wait.return_value = 1
        successful = Mock()
        successful.stdout = iter(["BUILD SUCCESSFUL\n"])
        successful.wait.return_value = 0
        with patch.object(candidate.subprocess, "Popen", side_effect=[failed, successful]) as launch:
            with patch.object(candidate.time, "sleep") as sleep:
                candidate.run_gradle("gradlew", ":app:cleanCxx")
        self.assertEqual(2, launch.call_count)
        self.assertEqual(launch.call_args_list[0], launch.call_args_list[1])
        sleep.assert_called_once_with(45)

    def test_real_native_compile_failure_is_not_retried(self):
        failed = Mock()
        failed.stdout = iter(["fatal error: invalid native source\n"])
        failed.wait.return_value = 1
        with patch.object(candidate.subprocess, "Popen", return_value=failed) as launch:
            with patch.object(candidate.time, "sleep") as sleep:
                with self.assertRaises(subprocess.CalledProcessError):
                    candidate.run_gradle("gradlew", ":app:externalNativeBuildGithubDebug")
        self.assertEqual(1, launch.call_count)
        sleep.assert_not_called()

    def test_exact_pinned_revision_is_full_sha(self):
        self.assertRegex(candidate.SOURCE_SHA, r"^[0-9a-f]{40}$")
        self.assertEqual("1a505bd7714a6a675752fd4a3c32a4aaf78a4eee", candidate.SOURCE_SHA)
        self.assertEqual("29.0.14206865", candidate.NDK_REV)

    def test_complete_jni_contract(self):
        self.assertEqual(len(candidate.REQUIRED_JNI), len(candidate.validate_jni_symbols(dyn_symbols())))

    def test_missing_jni_entry_point_fails_closed(self):
        with self.assertRaisesRegex(ValueError, "Missing Android JNI"):
            candidate.validate_jni_symbols(dyn_symbols(candidate.REQUIRED_JNI[0]))

    def test_wrong_machine_wrong_class_or_4k_only_alignment_fails_closed(self):
        for value in (fake_elf(machine=62), fake_elf(align=4096),
                      fake_elf(shared=2), fake_elf()[:30]):
            with self.subTest(size=len(value)):
                with self.assertRaises(ValueError):
                    candidate.verify_android_elf(value, "[libc.so]")

    def test_native_verification_rejects_non_android_dependencies(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "libemucore_4k.so"
            path.write_bytes(fake_elf() + b"\0" * 65536)
            for dep in ("libc.so.6", "libstdc++.so.6", "discord_partner_sdk.so"):
                with self.subTest(dep=dep), patch.object(candidate, "output", side_effect=[
                    "Shared library: [libc.so]\nShared library: [" + dep + "]",
                    dyn_symbols(), "Build ID: abc123",
                ]):
                    with self.assertRaisesRegex(ValueError, "dependenc"):
                        candidate.validate_native(path, "llvm-readelf")

    def test_native_verification_reports_no_playability(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "libemucore_4k.so"
            path.write_bytes(fake_elf() + b"\0" * 65536)
            with patch.object(candidate, "output", side_effect=[
                "Shared library: [libc.so]\nShared library: [libandroid.so]",
                dyn_symbols(), "Build ID: abc123",
            ]):
                found = candidate.validate_native(path, "llvm-readelf")
            self.assertFalse(found["gameplay_tested"])
            self.assertFalse(found["device_tested"])
            self.assertEqual("abc123", found["build_id"])
            self.assertEqual(64, len(found["sha256"]))

    def test_shaderc_dependency_pins_match_source_review(self):
        expected = {
            "spirv-headers": "465055f6c9128772e20082e893d974146acf7a02",
            "spirv-tools": "e4bceacf59fdfe742047e94e41ef65a48999a0dd",
            "glslang": "09c541ee5b22bbac307987b50d86ec2b4f683d75",
        }
        self.assertEqual(
            expected,
            {name: details[1] for name, details in candidate.SHADERC_DEPS.items()},
        )

    def test_shaderc_revision_drift_fails_before_any_download(self):
        with tempfile.TemporaryDirectory() as tmp:
            deps = (pathlib.Path(tmp) / "platforms/android/app/src/main/cpp"
                    / "3rdparty/shaderc/DEPS")
            deps.parent.mkdir(parents=True)
            deps.write_text("vars = {}\n")
            with self.assertRaisesRegex(ValueError, "revision drift"):
                candidate.stage_shaderc_dependencies(tmp)

    def test_native_dependency_sonames_reject_path_traversal(self):
        expected = "Shared library: [libSDL3.so]\nShared library: [libc.so]"
        self.assertEqual({"libSDL3.so", "libc.so"}, candidate.needed_libraries(expected))
        for bad in ("../../libevil.so", "libc.so.6", "libstdc++.so.6"):
            with self.subTest(bad=bad):
                with self.assertRaises(ValueError):
                    candidate.needed_libraries("Shared library: [" + bad + "]")

    def test_platform_camera_is_not_a_private_payload(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            with patch.object(candidate, "UPSTREAM_LOAD_LIBRARY_EXTRAS", ()), patch.object(
                candidate, "inspect_dependency", return_value={"needed": ["libcamera2ndk.so", "libmediandk.so"]}
            ):
                self.assertEqual({}, candidate.stage_dependency_closure(
                    root, root, root / "libemucore.so", root / "output", "llvm-readelf",
                ))
            self.assertNotIn("libcamera_client.so", candidate.ANDROID_SYSTEM_LIBRARIES)

    def test_native_dependency_closure_fails_closed_without_output_libraries(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            core = root / "libemucore_4k.so"
            core.write_bytes(fake_elf() + b"\0" * 65536)
            with patch.object(candidate, "inspect_dependency", return_value={
                "needed": ["libSDL3.so"], "sha256": "a" * 64,
            }):
                with self.assertRaisesRegex(ValueError, "Missing source-built Android ELF"):
                    candidate.stage_dependency_closure(
                        root, root, core, root / "output", "llvm-readelf",
                    )

    def test_no_licence_inventory_fails_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaisesRegex(ValueError, "GPLv3"):
                candidate.collect_notices(tmp)

    def test_rust_linker_patch_adds_real_buildid_and_rejects_drift(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            p = root / "platforms/android/app/src/main/cpp/3rdparty/librashader/CMakeLists.txt"
            p.parent.mkdir(parents=True)
            p.write_text('"RUSTFLAGS=-C link-arg=-Wl,-soname,liblibrashader_capi.so"')
            proof = candidate.patch_rust_linker(root)
            self.assertNotEqual(proof['before_sha256'], proof['after_sha256'])
            self.assertIn('--build-id=sha1', p.read_text())
            self.assertIn('max-page-size=16384', p.read_text())
            with self.assertRaisesRegex(ValueError, 'drift'):
                candidate.patch_rust_linker(root)

    def test_rust_dependency_without_buildid_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = pathlib.Path(tmp) / 'liblibrashader_capi.so'
            p.write_bytes(fake_elf() + b'r' * 65536)
            with patch.object(candidate, 'output', side_effect=[
                'Shared library: [libc.so]', 'No build ID',
            ]):
                with self.assertRaisesRegex(ValueError, 'Missing ELF build ID'):
                    candidate.inspect_dependency(p, 'llvm-readelf')

    def test_nonempty_build_root_rejected_before_any_source_fetch(self):
        with tempfile.TemporaryDirectory() as tmp:
            work = pathlib.Path(tmp)
            (work / "previous").write_text("do not overwrite")
            with self.assertRaisesRegex(ValueError, "new empty"):
                candidate.execute(type("Options", (), {"work": tmp, "pages": "4k"})())


if __name__ == "__main__":
    unittest.main()
