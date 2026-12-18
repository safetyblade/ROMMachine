#!/usr/bin/env python3
"""Verify and stage the pinned Android Vita3K component for host integration."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "ci"))
from verify_gamecube_core import verify_android_elf

REVISION = "d9c2be18a3df779e0cd06301737251bd80edc99d"
VCPKG = "77df67cfff9c12ccfdb52284e07c87c75092f723"
SYSTEM_LIBRARIES = {
    "libandroid.so", "libaaudio.so", "libc.so", "libdl.so", "libEGL.so",
    "libGLESv1_CM.so", "libGLESv2.so", "libGLESv3.so", "libjnigraphics.so", "liblog.so", "libm.so",
    "libmediandk.so", "libOpenSLES.so", "libvulkan.so", "libz.so",
}
ASSET_DIRECTORIES = ("data", "shaders-builtin", "icons")


def output(*command):
    return subprocess.check_output(command, text=True).strip()


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def stage(binary, source, vcpkg, destination, isolation_evidence=None):
    revision = output("git", "-C", str(source), "rev-parse", "HEAD")
    baseline = output("git", "-C", str(vcpkg), "rev-parse", "HEAD")
    if revision != REVISION or baseline != VCPKG:
        raise ValueError("Unexpected Vita3K or vcpkg revision")
    submodules = output("git", "-C", str(source), "submodule", "status", "--recursive")
    if not submodules or any(line.startswith(("-", "+", "U")) for line in submodules.splitlines()):
        raise ValueError("Vita3K submodules must match their upstream gitlinks")

    dynamic = output("readelf", "-Wd", str(binary))
    verify_android_elf(binary.read_bytes(), dynamic)
    needed = sorted(set(re.findall(r"\(NEEDED\).*?\[(.*?)\]", dynamic)))
    unknown = set(needed) - SYSTEM_LIBRARIES
    if not needed or unknown:
        raise ValueError(f"Unexpected Android dependency closure: {sorted(unknown)}")
    symbols = output("readelf", "-W", "--dyn-syms", str(binary))
    exports = {line.split()[-1] for line in symbols.splitlines() if " GLOBAL " in line and " UND " not in line}
    if "Java_org_vita3k_emulator_NativeLib_init" not in exports or "SDL_main" not in exports:
        raise ValueError("Vita3K Android frontend or SDL entry point is missing")

    for signal in ("cartdeckGuestRunning", "cartdeckPresented"):
        if f"Java_org_vita3k_emulator_NativeLib_{signal}" not in exports:
            raise ValueError(f"Vita presentation signal missing: {signal}")

    destination.mkdir()
    library = destination / "jniLibs/arm64-v8a/libVita3K.so"
    library.parent.mkdir(parents=True)
    shutil.copyfile(binary, library)
    manifest = destination / "assets/cartdeck/vita3k.properties"
    manifest.parent.mkdir(parents=True, exist_ok=True)
    manifest.write_text(f"revision={revision}\nlibrary.libVita3K.so.sha256={sha256(library)}\n")
    assets = source / "android/app/assets"
    for directory in ASSET_DIRECTORIES:
        shutil.copytree(assets / directory, destination / "assets" / directory)
    shutil.copyfile(source / "COPYING.txt", destination / "COPYING.txt")
    if isolation_evidence is not None:
        metadata = json.loads((isolation_evidence / "isolation.json").read_text())
        if metadata["vita_revision"] != REVISION or metadata["java_namespace"] != "dev.prestwich.cartdeck.vita.sdl":
            raise ValueError("Unexpected Vita SDL isolation provenance")
        target = destination / "source-patches"
        target.mkdir()
        for name in ("vita.patch", "sdl.patch"):
            patch_file = isolation_evidence / name
            if sha256(patch_file) != metadata["patches"][name]:
                raise ValueError("SDL isolation patch checksum mismatch")
            shutil.copyfile(patch_file, target / name)
        shutil.copyfile(isolation_evidence / "isolation.json", target / "isolation.json")
    files = {p.relative_to(destination).as_posix(): sha256(p)
             for p in sorted(destination.rglob("*")) if p.is_file()}
    receipt = {"source": "https://github.com/Vita3K/Vita3K", "revision": revision,
               "vcpkg": baseline, "submodules": submodules.splitlines(), "abi": "arm64-v8a",
               "system_dependencies": needed, "files": files}
    (destination / "component.json").write_text(json.dumps(receipt, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for argument in ("binary", "source", "vcpkg", "destination"):
        parser.add_argument(argument, type=Path)
    parser.add_argument("--isolation-evidence", type=Path)
    args = parser.parse_args()
    stage(args.binary, args.source, args.vcpkg, args.destination, args.isolation_evidence)
