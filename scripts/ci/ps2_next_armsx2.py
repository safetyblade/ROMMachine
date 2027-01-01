#!/usr/bin/env python3
"""PS2-NEXT-A: build and prove a pinned ARMSX2 Android JNI core (never ship to users).

This lane is intentionally independent of the CARTDECK APK/Play! pipeline.
A successful build is *native feasibility*, not Android startup or gameplay QA.
"""
import argparse
import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone

from verify_gamecube_core import verify_android_elf

UPSTREAM = "https://github.com/ARMSX2/ARMSX2.git"
SOURCE_SHA = "1a505bd7714a6a675752fd4a3c32a4aaf78a4eee"
NDK_REV = "29.0.14206865"
# Source-pinned shaderc DEPS from ARMSX2's vendored shaderc tree.  The
# upstream snapshot contains CMake but omits these source checkouts.
# Tests and unrelated libraries are disabled by upstream Android CMake.
SHADERC_DEPS = {
    "spirv-headers": (
        "https://github.com/KhronosGroup/SPIRV-Headers.git",
        "465055f6c9128772e20082e893d974146acf7a02",
    ),
    "spirv-tools": (
        "https://github.com/KhronosGroup/SPIRV-Tools.git",
        "e4bceacf59fdfe742047e94e41ef65a48999a0dd",
    ),
    "glslang": (
        "https://github.com/KhronosGroup/glslang.git",
        "09c541ee5b22bbac307987b50d86ec2b4f683d75",
    ),
}
WRAPPER = pathlib.Path("platforms/android/gradlew")
REQUIRED_JNI = (
    "Java_kr_co_iefriends_pcsx2_NativeApp_initialize",
    "Java_kr_co_iefriends_pcsx2_NativeApp_getDiscTiming",
    "Java_kr_co_iefriends_pcsx2_NativeApp_getBlendingAccuracy",
    "Java_kr_co_iefriends_pcsx2_NativeApp_runVMThread",
    "Java_kr_co_iefriends_pcsx2_NativeApp_onNativeSurfaceChanged",
    "Java_kr_co_iefriends_pcsx2_NativeApp_onNativeSurfaceDestroyed",
    "Java_kr_co_iefriends_pcsx2_NativeApp_setPadButton",
    "Java_kr_co_iefriends_pcsx2_NativeApp_setPadButtonForPort",
    "Java_kr_co_iefriends_pcsx2_NativeApp_enablePad2",
    "Java_kr_co_iefriends_pcsx2_NativeApp_setMultitap",
    "Java_kr_co_iefriends_pcsx2_NativeApp_hasActiveVM",
    "Java_kr_co_iefriends_pcsx2_NativeApp_getNominalFrameRate",
    "Java_kr_co_iefriends_pcsx2_NativeApp_setAudioVolume",
    "Java_kr_co_iefriends_pcsx2_NativeApp_shutdown",
)
DENIED_DEPENDENCIES = ("libc.so.6", "libstdc++.so.6", "ld-linux", "discord_partner")
# Libraries supplied by Android itself, not app-private ELF payloads.
ANDROID_SYSTEM_LIBRARIES = frozenset({
    "libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so",
    "libEGL.so", "libGLESv1_CM.so", "libGLESv2.so", "libGLESv3.so", "libvulkan.so",
    "libz.so", "libjnigraphics.so", "libmediandk.so", "libOpenSLES.so",
    "libaaudio.so", "libnativewindow.so", "libbinder_ndk.so",
    "libsync.so", "libcamera2ndk.so",  # Camera2 NDK is supplied by Android since API 24.
})
# Upstream Android Java loads these optional UI runtimes by name, not DT_NEEDED.
# They still require actual Android ELF validation before a private APK is built.
UPSTREAM_LOAD_LIBRARY_EXTRAS = ("libflurry.so", "libsavers.so")


def run(*args, cwd=None):
    command = [str(arg) for arg in args]
    print("+", " ".join(command), flush=True)
    subprocess.run(command, cwd=cwd, check=True)



def run_gradle(*args, cwd=None):
    """Retry only dependency-resolution failures, retaining the pinned source and gates."""
    command = [str(arg) for arg in args]
    for attempt in range(1, 4):
        print("+", " ".join(command), flush=True)
        process = subprocess.Popen(
            command, cwd=cwd, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, errors="replace",
        )
        tail = []
        for line in process.stdout:
            print(line, end="", flush=True)
            tail.append(line)
            if len(tail) > 200:
                tail.pop(0)
        code = process.wait()
        if code == 0:
            return
        log = "".join(tail)
        dependency_failure = (
            "could not resolve plugin artifact" in log.lower()
            and "org.gradle.toolchains.foojay-resolver-convention" in log
        ) or bool(re.search(r"status code (429|502|503|504)", log, re.IGNORECASE))
        if not dependency_failure or attempt == 3:
            raise subprocess.CalledProcessError(code, command)
        print("Pinned Gradle dependency resolution failed; retrying", flush=True)
        time.sleep(attempt * 45)


def output(*args):
    return subprocess.check_output([str(arg) for arg in args], text=True).strip()


def sha256(path):
    with pathlib.Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def validate_jni_symbols(symbol_table):
    """Require upstream's actual Android JNI ABI; generic libretro exports do not qualify."""
    exported = {line.split()[-1].split("@", 1)[0] for line in symbol_table.splitlines()
                if " GLOBAL " in line and " UND " not in line and line.split()}
    missing = sorted(set(REQUIRED_JNI) - exported)
    if missing:
        raise ValueError("Missing Android JNI symbols: " + ", ".join(missing))
    return sorted(set(REQUIRED_JNI) & exported)


def validate_native(path, readelf):
    """Fail closed on host ELF, 4K-aligned LOAD, missing JNI, or proprietary linkage."""
    path = pathlib.Path(path)
    if not path.is_file() or path.stat().st_size < 65536:
        raise ValueError("No complete Android ARM64 native engine: " + str(path))
    dynamic = output(readelf, "-dW", path)
    verify_android_elf(path.read_bytes(), dynamic)
    symbols = output(readelf, "--dyn-syms", "-W", path)
    exported = validate_jni_symbols(symbols)
    note = output(readelf, "-nW", path)
    build_id = re.search(r"Build ID:\s*([0-9a-fA-F]+)", note)
    if not build_id:
        raise ValueError("Native ELF build ID missing")
    dependencies = sorted(set(re.findall(r"Shared library:\s*\[([^\]]+)\]", dynamic)))
    if any(bad in dep for dep in dependencies for bad in DENIED_DEPENDENCIES):
        raise ValueError("Non-Android or proprietary library dependency: " + str(dependencies))
    if not dependencies or "libc.so" not in dependencies:
        raise ValueError("Native dependency table is missing Android libc")
    return {
        "sha256": sha256(path),
        "size_bytes": path.stat().st_size,
        "build_id": build_id.group(1).lower(),
        "jni_symbols": exported,
        "needed": dependencies,
        "elf": "AArch64 ET_DYN, little-endian, all PT_LOAD >= 16 KiB",
        "device_tested": False,
        "gameplay_tested": False,
    }



def needed_libraries(dynamic):
    """Reject non-bare SONAMEs. Android resolves packaged dependencies by filename."""
    names = set(re.findall(r"Shared library:\s*\[([^\]]+)\]", dynamic))
    for name in names:
        if not re.fullmatch(r"lib[A-Za-z0-9_+.-]+\.so", name):
            raise ValueError("Unresolvable native DT_NEEDED SONAME: " + name)
        if any(bad in name for bad in DENIED_DEPENDENCIES):
            raise ValueError("Forbidden desktop/proprietary native dependency: " + name)
    return names


def inspect_dependency(path, readelf):
    """Validate every packaged JNI dependency, not only the main PS2 core."""
    library = pathlib.Path(path)
    if not library.is_file() or library.stat().st_size < 65536:
        raise ValueError("Missing complete native dependency: " + library.name)
    dynamic = output(readelf, "-dW", library)
    verify_android_elf(library.read_bytes(), dynamic)
    notes = output(readelf, "-nW", library)
    build = re.search(r"Build ID:\s*([0-9a-fA-F]+)", notes)
    if not build:
        raise ValueError("Missing ELF build ID: " + library.name)
    return {
        "sha256": sha256(library),
        "build_id": build.group(1).lower(),
        "needed": sorted(needed_libraries(dynamic)),
        "size_bytes": library.stat().st_size,
    }


def stage_dependency_closure(source, ndk, main_binary, destination, readelf):
    """Copy the full source-built Android ELF closure; fail instead of omitting libs."""
    app = pathlib.Path(source) / "platforms/android/app"
    ndk_root = pathlib.Path(ndk)
    target = ndk_root / (
        "toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib"
        "/aarch64-linux-android/libc++_shared.so"
    )
    candidates = {}
    for root in (app / ".cxx", app / "build/intermediates"):
        if root.is_dir():
            for candidate in root.rglob("*.so"):
                if candidate.is_file():
                    candidates.setdefault(candidate.name, []).append(candidate)
    result = {}
    initial = inspect_dependency(main_binary, readelf)["needed"]
    queue = list(set(initial) | set(UPSTREAM_LOAD_LIBRARY_EXTRAS))
    while queue:
        name = queue.pop()
        if name in ANDROID_SYSTEM_LIBRARIES or name in result:
            continue
        if not re.fullmatch(r"lib[A-Za-z0-9_+.-]+\.so", name):
            raise ValueError("Invalid private dependency name: " + name)
        possible = [target] if name == "libc++_shared.so" else candidates.get(name, [])
        possible = [p for p in possible if p.is_file()]
        if not possible:
            raise ValueError("Missing source-built Android ELF dependency: " + name)
        # Different Gradle intermediate paths are possible; use only real AArch64 ELF.
        source_lib = max(possible, key=lambda p: p.stat().st_mtime_ns)
        proof = inspect_dependency(source_lib, readelf)
        installed = destination / name
        if installed.exists():
            raise ValueError("Duplicate private dependency destination: " + name)
        shutil.copyfile(source_lib, installed)
        if sha256(installed) != proof["sha256"]:
            raise ValueError("Native dependency changed in staging: " + name)
        result[name] = proof
        queue.extend(proof["needed"])
    return result


def pinned_checkout(source):
    """Always checkout a full SHA, never a mutable branch or release."""
    source = pathlib.Path(source).resolve()
    if source.exists():
        if not (source / ".git").exists():
            raise ValueError("Source exists without git provenance: " + str(source))
    else:
        source.mkdir(parents=True)
        run("git", "init", "-q", source)
        run("git", "-C", source, "remote", "add", "origin", UPSTREAM)
    actual = output("git", "-C", source, "rev-parse", "HEAD") if (
        source / ".git/HEAD"
    ).is_file() and subprocess.run(
        ["git", "-C", str(source), "rev-parse", "--verify", "HEAD"],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    ).returncode == 0 else None
    if actual != SOURCE_SHA:
        run("git", "-C", source, "fetch", "--depth=1", "--no-tags", "origin", SOURCE_SHA)
        run("git", "-C", source, "checkout", "--detach", SOURCE_SHA)
    actual = output("git", "-C", source, "rev-parse", "HEAD")
    if actual != SOURCE_SHA:
        raise ValueError("Source SHA drift: " + actual)
    run("git", "-C", source, "submodule", "update", "--init", "--recursive")
    if output("git", "-C", source, "status", "--porcelain", "--untracked-files=no"):
        raise ValueError("Pinned upstream source has tracked local changes")
    return source



def stage_shaderc_dependencies(source):
    """Check and restore exact source commits named by upstream shaderc/DEPS."""
    root = pathlib.Path(source) / "platforms/android/app/src/main/cpp/3rdparty/shaderc"
    deps_file = root / "DEPS"
    if not deps_file.is_file():
        raise ValueError("Pinned upstream shaderc DEPS missing")
    declarations = deps_file.read_text(encoding="utf-8")
    for name, (_, revision) in SHADERC_DEPS.items():
        if revision not in declarations:
            raise ValueError("Upstream shaderc DEPS revision drift for " + name)
    recorded = {}
    for name, (url, revision) in SHADERC_DEPS.items():
        destination = root / "third_party" / name
        if destination.exists() and not (destination / ".git").exists():
            raise ValueError("Unverifiable shaderc dependency directory: " + str(destination))
        if not destination.exists():
            destination.mkdir(parents=True)
            run("git", "init", "-q", destination)
            run("git", "-C", destination, "remote", "add", "origin", url)
            run("git", "-C", destination, "fetch", "--depth=1", "--no-tags", "origin", revision)
            run("git", "-C", destination, "checkout", "--detach", revision)
        head = output("git", "-C", destination, "rev-parse", "HEAD")
        if head != revision:
            raise ValueError("Shaderc dependency source mismatch: " + name + ": " + head)
        recorded[name] = {"revision": revision, "upstream": url}
    return recorded


def collect_notices(source):
    """Inventory source licences. This does not itself clear distribution."""
    root = pathlib.Path(source)
    if not (root / "COPYING.GPLv3").is_file():
        raise ValueError("Upstream GPLv3 text unavailable; stop before distribution")
    notices = []
    for path in root.rglob("*"):
        if not path.is_file() or ".git" in path.parts:
            continue
        name = path.name.lower()
        if name.startswith(("license", "licence", "copying", "notice")):
            notices.append(path.relative_to(root).as_posix())
    if not notices:
        raise ValueError("No source notices found")
    return sorted(notices)


def patch_dynamic_loop(source):
    """ARMSX2 3.0.6, clear a dynamic feedback loop before ending its owning pass."""
    patch = pathlib.Path(__file__).resolve().parent / "patches/armsx2-loop.patch"
    run("git", "-C", source, "apply", patch)
    vk = source / "pcsx2/GS/Renderers/Vulkan/GSDeviceVK.cpp"
    text = vk.read_text()
    if "m_loop_declared_in_pass" in text or "if (m_declared_loop != 0)" not in text:
        raise ValueError("Incomplete dynamic loop backport")
    return {"path": patch.name, "sha256": sha256(patch), "renderer_sha256": sha256(vk),
            "upstream": "57f5d034573c58eaf25d2844fd1a43f244ebb85b"}


def patch_zip_allocation(source):
    """Disk and in-memory saves must not enter SaveState_AddToZip with a null archive."""
    name = "pcsx2/SaveState.cpp"
    path = source / name
    text = path.read_text()
    for flags in ("ZIP_CREATE | ZIP_TRUNCATE", "ZIP_TRUNCATE"):
        anchor = f"if (zs && !(zf = zip_open_from_source(zs, {flags}, &ze)))"
        if text.count(anchor) != 1:
            raise ValueError("Unexpected state archive construction")
        text = text.replace(anchor, """if (!zs)
    {
        Error::SetString(error, zip_error_strerror(&ze));
        zip_error_fini(&ze);
        return false;
    }
    """ + anchor.replace("zs && ", ""))
    path.write_text(text)
    return {"path": name, "sha256": sha256(path)}


def patch_compressed_media(source):
    """Adapt ARMSX2 e932958f to the pinned reader, including its precache path."""
    name = "pcsx2/CDVD/CsoFileReader.cpp"
    path = source / name
    text = path.read_text()
    changes = [
        ("m_frameSize = hdr.frame_size;", """if (!hdr.total_bytes || hdr.total_bytes > (1ULL << 35) ||
        hdr.frame_size > (1u << 26) || hdr.align > 26)
    {
        Error::SetString(error, "Invalid CSO/ZSO image size, frame size or alignment.");
        return false;
    }
    const u64 frames = (hdr.total_bytes + hdr.frame_size - 1) / hdr.frame_size;
    const s64 length = FileSystem::FSize64(m_src);
    if (length < 0 || static_cast<u64>(length) < m_dataoffset + sizeof(hdr) + (frames + 1) * sizeof(u32))
    {
        Error::SetString(error, "Incomplete CSO/ZSO frame index.");
        return false;
    }
    m_frameSize = hdr.frame_size;"""),
        # Full-table fread is mandatory before use. Never expose a short read.
        ("m_index = std::make_unique<u32[]>(indexSize);\n\tif (fread(m_index.get(), sizeof(u32), indexSize, m_src) != indexSize)",
         "m_index = std::make_unique_for_overwrite<u32[]>(indexSize);\n\tif (fread(m_index.get(), sizeof(u32), indexSize, m_src) != indexSize)"),
        ("const u32 frame = chunkID;", """if (static_cast<u64>(chunkID) >= (m_totalSize + m_frameSize - 1) / m_frameSize)
        return -1;
    const u32 frame = chunkID;"""),
        ("if (!compressed)", """if (index1 <= index0 || frameRawSize > m_frameSize + (1ULL << m_indexShift))
        return -1;
    const u32 required = static_cast<u32>(std::min<u64>(m_frameSize, m_totalSize - static_cast<u64>(frame) * m_frameSize));
    if (!compressed && frameRawSize < required)
        return -1;
    if (!compressed)"""),
        ("m_file_cache_size - frameRawPos, frameRawSize);",
         "m_file_cache_size - frameRawPos, std::min<u64>(m_frameSize, frameRawSize));"),
        ("return success ? m_frameSize : 0;", "return success ? required : 0;"),
        ("success = (res > 0);", "success = (res == dst_size || res == static_cast<int>(required));"),
    ]
    for before, after in changes:
        if text.count(before) != 1:
            raise ValueError(f"Unexpected compressed media reader at {before}")
        text = text.replace(before, after)
    path.write_text(text)
    return {"path": name, "sha256": sha256(path),
            "upstream": "e932958faa54add919b37f28b7ac2d6d9d120717"}


def patch_fractional_depth(source):
    """ARMSX2 16a7c986bd440437e12f85e338b7062595280c11, temporary depth only."""
    path = source / "pcsx2/GS/Renderers/HW/GSRendererHW.cpp"
    text = path.read_text()
    old = "GSVector2i ds_size = m_using_temp_z ? GSVector2i(g_texture_cache->GetTemporaryZ()->GetSize() / ds->m_scale) : (ds ? ds->m_unscaled_size : GSVector2i(0,0));"
    if text.count(old) != 1:
        raise ValueError("Unexpected GS temporary depth calculation")
    new = """GSVector2i ds_size = ds ? ds->m_unscaled_size : GSVector2i(0,0);
            if (m_using_temp_z)
            {
                const GSTexture* const temp_z = g_texture_cache->GetTemporaryZ();
                ds_size = GSVector2i(static_cast<int>(temp_z->GetWidth() / ds->m_scale),
                                     static_cast<int>(temp_z->GetHeight() / ds->m_scale));
            }"""
    path.write_text(text.replace(old, new))
    return {"path": "pcsx2/GS/Renderers/HW/GSRendererHW.cpp", "sha256": sha256(path),
            "upstream": "16a7c986bd440437e12f85e338b7062595280c11"}


def patch_ipu(source):
    """PCSX2 #15320, merge 6025d9289441b8e58d8978ba164a8370d58d5cc1."""
    patch = pathlib.Path(__file__).resolve().parent / "patches/armsx2-ipu.patch"
    run("git", "-C", source, "apply", patch)
    run(sys.executable, patch.parent.parent / "check_ipu.py", source)
    return {"path": patch.name, "sha256": sha256(patch),
            "decoder_sha256": sha256(source / "pcsx2/IPU/IPU_MultiISA.cpp"),
            "game_index_sha256": sha256(source / "bin/resources/GameIndex.yaml")}


def patch_rust_linker(source):
    """Retain build IDs and 16 KiB alignment in the actual Rust link, not a verifier exception."""
    path = pathlib.Path(source) / (
        "platforms/android/app/src/main/cpp/3rdparty/librashader/CMakeLists.txt"
    )
    before = path.read_bytes()
    old = b'"RUSTFLAGS=-C link-arg=-Wl,-soname,liblibrashader_capi.so"'
    new = (b'"RUSTFLAGS=-C link-arg=-Wl,-soname,liblibrashader_capi.so '
           b'-C link-arg=-Wl,--build-id=sha1 -C link-arg=-Wl,-z,max-page-size=16384"')
    if before.count(old) != 1:
        raise ValueError("Pinned librashader linker flags drift; refuse patch")
    path.write_bytes(before.replace(old, new))
    return {
        "path": path.relative_to(source).as_posix(),
        "before_sha256": hashlib.sha256(before).hexdigest(),
        "after_sha256": sha256(path),
        "purpose": "GNU build ID and 16 KiB Rust ELF alignment",
    }


def locate_build(source, stem):
    root = source / "platforms/android/app"
    # Gradle's AGP CXX outputs are not stable across plugin versions.
    found = [p for p in root.rglob("lib" + stem + ".so")
             if p.is_file() and (".cxx" in p.parts or "intermediates" in p.parts)]
    if not found:
        raise ValueError("Gradle did not produce lib" + stem + ".so")
    return max(found, key=lambda p: p.stat().st_mtime_ns)


def build_core(source):
    # 3.0.4 detects 4/16 KiB via sysconf at load. Keep the host's two
    # install names while compiling and checking one runtime-page core.
    if "DetectHostPageSize()" not in (source / "common/Linux/LnxHostSys.cpp").read_text():
        raise ValueError("Runtime page detection missing")
    root = source / "platforms/android"
    if not (source / WRAPPER).is_file():
        raise ValueError("Pinned upstream Android Gradle wrapper missing")
    run_gradle(
        "bash", root / "gradlew", ":app:externalNativeBuildGithubDebug",
        "-Parmsx2.ndkVersion=" + NDK_REV,
        "--no-daemon", "--max-workers=2", cwd=root,
    )
    return locate_build(source, "emucore")


def stage_page(source, built, output_dir, page, readelf):
    if page not in (4096, 16384):
        raise ValueError("Unsupported page model")
    name = "emucore_4k" if page == 4096 else "emucore_16k"
    details = validate_native(built, readelf)
    page_dir = output_dir / ("page-" + str(page))
    page_dir.mkdir(parents=True, exist_ok=False)
    destination = page_dir / ("lib" + name + ".so")
    shutil.copyfile(built, destination)
    if sha256(destination) != details["sha256"]:
        raise ValueError("Native output checksum changed while copying")
    ndk = pathlib.Path(os.environ["ANDROID_HOME"]) / "ndk" / NDK_REV
    details["dependency_closure"] = stage_dependency_closure(
        source, ndk, built, page_dir, readelf,
    )
    details["library"] = destination.relative_to(output_dir).as_posix()
    details["host_page_size"] = page
    return details


def execute(args):
    root = pathlib.Path(args.work).resolve()
    if root.exists() and any(root.iterdir()):
        raise ValueError("Use a new empty work root, never reuse source or previous outputs")
    root.mkdir(parents=True, exist_ok=True)
    sdk = pathlib.Path(os.environ.get("ANDROID_HOME", ""))
    ndk = sdk / "ndk" / NDK_REV
    readelf = ndk / "toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
    if not (ndk / "build/cmake/android.toolchain.cmake").is_file() or not readelf.is_file():
        raise ValueError("Pinned Android NDK " + NDK_REV + " not found in ANDROID_HOME")
    if not (sdk / "cmake/3.31.6/bin/cmake").is_file():
        raise ValueError("Pinned upstream requires Android SDK CMake 3.31.6")
    # Upstream silently omits librashader when cargo is absent. A complete
    # engineering engine must fail before building that reduced runtime.
    rust = {"cargo": output("cargo", "--version"), "rustc": output("rustc", "--version")}
    if "aarch64-linux-android" not in output("rustup", "target", "list", "--installed").splitlines():
        raise ValueError("Rust Android ARM64 target missing; refusing reduced shader runtime")
    source = pinned_checkout(root / "source")
    submodules = output("git", "-C", source, "submodule", "status", "--recursive")
    shaderc = stage_shaderc_dependencies(source)
    notices = collect_notices(source)
    loop_patch = patch_dynamic_loop(source)
    zip_patch = patch_zip_allocation(source)
    media_patch = patch_compressed_media(source)
    depth_patch = patch_fractional_depth(source)
    ipu_patch = patch_ipu(source)
    # Only the Android bridge changes. The pinned CDVD scheduler owns the acceleration policy.
    bridge = source / "platforms/android/app/src/main/cpp/native-lib.cpp"
    timing = pathlib.Path(__file__).resolve().parent / "patches/armsx2-timing.inc"
    run(sys.executable, timing.parent.parent / "check_armsx2_timing.py", source)
    if "SettingsWrapBitBool(fastCDVD)" not in (source / "pcsx2/Pcsx2Config.cpp").read_text():
        raise ValueError("Missing fastCDVD option")
    with bridge.open("a") as out:
        out.write("\n" + timing.read_text())
    timing_patch = {"path": timing.name, "sha256": sha256(timing)}
    rust_linker_patch = patch_rust_linker(source)
    binaries = root / "verified"
    binaries.mkdir()
    report = {
        "result": "NATIVE_BUILD_PENDING",
        "upstream": UPSTREAM,
        "source_sha": SOURCE_SHA,
        "ndk": NDK_REV,
        "rust_toolchain": rust,
        "submodules": submodules.splitlines(),
        "shaderc_dependencies": shaderc,
        "source_patches": [rust_linker_patch, ipu_patch, timing_patch, depth_patch, loop_patch, media_patch, zip_patch],
        "notices": notices,
        "notice_count": len(notices),
        "artifacts": [],
        "apk_packaged": False,
        "android_runtime_tested": False,
        "gameplay_tested": False,
    }
    sizes = (4096, 16384) if args.pages == "both" else (
        (4096,) if args.pages == "4k" else (16384,)
    )
    built = build_core(source)
    for page in sizes:
        report["artifacts"].append(stage_page(source, built, binaries, page, readelf))
    report["result"] = "NATIVE_SOURCE_BUILD_VERIFIED_ONLY"
    report["verified_at_utc"] = datetime.now(timezone.utc).isoformat()
    (root / "native-evidence.json").write_text(
        json.dumps(report, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "status": report["result"], "source": SOURCE_SHA,
        "binaries": [{
            "name": item["library"], "sha256": item["sha256"],
            "build_id": item["build_id"],
        } for item in report["artifacts"]],
        "no_apk_or_gameplay_claim": True,
    }, indent=2))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("work", help="New empty work directory; source and artefacts stay isolated")
    parser.add_argument("--pages", choices=("4k", "16k", "both"), default="4k")
    args = parser.parse_args()
    try:
        execute(args)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print("PS2-NEXT-A FAILED: " + str(error), file=sys.stderr)
        raise SystemExit(1) from error


if __name__ == "__main__":
    main()
