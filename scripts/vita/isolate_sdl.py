#!/usr/bin/env python3
"""Relocate the pinned Vita SDL JNI/Java namespace without touching CARTDECK SDL."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

SDL_REVISION = "fa2c02bb6e21974a89ea9824bc53c9932abe5f9c"
VITA_REVISION = "d9c2be18a3df779e0cd06301737251bd80edc99d"
REPLACEMENTS = {
    b"org_libsdl_app": b"dev_prestwich_cartdeck_vita_sdl",
    b"org/libsdl/app": b"dev/prestwich/cartdeck/vita/sdl",
    b"org.libsdl.app": b"dev.prestwich.cartdeck.vita.sdl",
}


def git(root, *args, allowed=(0,)):
    result = subprocess.run(["git", "-C", str(root), *args], capture_output=True)
    if result.returncode not in allowed:
        raise RuntimeError(result.stderr.decode(errors="replace"))
    return result.stdout


def relocate(root, paths):
    args = ["grep", "-I", "-l", "-z", "-F"]
    for old in REPLACEMENTS:
        args += ["-e", old.decode()]
    names = git(root, *args, "--", *paths, allowed=(0, 1))
    changed = []
    for name in names.decode().split("\0"):
        if not name:
            continue
        p = root / name
        if p.is_symlink() or not p.is_file():
            raise ValueError(f"Unsafe source: {name}")
        original = p.read_bytes()
        modified = original
        for old, new in REPLACEMENTS.items():
            modified = modified.replace(old, new)
        if modified == original:
            raise ValueError(f"No replacement in {name}")
        p.write_bytes(modified)
        changed.append(name)
    return sorted(changed)


def isolate(root, evidence):
    root = root.resolve()
    sdl = root / "external/sdl"
    for directory, pin in ((root, VITA_REVISION), (sdl, SDL_REVISION)):
        if git(directory, "rev-parse", "HEAD").decode().strip() != pin:
            raise ValueError(f"Unexpected source revision: {directory}")
        if git(directory, "diff", "--name-only", "--ignore-submodules=all"):
            raise ValueError(f"Source must be pristine: {directory}")
    if git(root, "diff", "--cached", "--name-only", "--ignore-submodules=all") or git(sdl, "diff", "--cached", "--name-only"):
        raise ValueError("Unexpected staged changes")
    activity = sdl / "android-project/app/src/main/java/org/libsdl/app/SDLActivity.java"
    original = activity.read_text()
    if not all(x in original for x in (
        "SDL_MAJOR_VERSION = 3;", "SDL_MINOR_VERSION = 4;", "SDL_MICRO_VERSION = 16;",
    )):
        raise ValueError("Unexpected SDL Java version")
    sdl_files = relocate(sdl, ["src", "android-project/app/src/main/java"])
    vita_files = relocate(root, ["android/app/src/main/java", "vita3k"])
    if "src/core/android/SDL_android.c" not in sdl_files or not vita_files:
        raise ValueError("Required native/Java namespace references not relocated")
    if b"dev_prestwich_cartdeck_vita_sdl" not in (sdl / "src/core/android/SDL_android.c").read_bytes():
        raise ValueError("SDL JNI prefix missing")
    if "package dev.prestwich.cartdeck.vita.sdl;" not in activity.read_text():
        raise ValueError("SDL Java package missing")
    evidence.mkdir(parents=True, exist_ok=False)
    for directory, name, files in ((sdl, "sdl.patch", sdl_files), (root, "vita.patch", vita_files)):
        git(directory, "diff", "--check", "--", *files)
        diff = git(directory, "diff", "--binary", "--", *files)
        if not diff:
            raise ValueError("Missing corresponding source patch")
        (evidence / name).write_bytes(diff)
    metadata = {
        "vita_revision": VITA_REVISION,
        "sdl_revision": SDL_REVISION,
        "java_namespace": "dev.prestwich.cartdeck.vita.sdl",
        "jni_prefix": "dev_prestwich_cartdeck_vita_sdl",
        "sdl_files": sdl_files,
        "vita_files": vita_files,
        "patches": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(evidence.glob("*.patch"))},
    }
    (evidence / "isolation.json").write_text(json.dumps(metadata, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("upstream", type=Path)
    parser.add_argument("evidence", type=Path)
    args = parser.parse_args()
    isolate(args.upstream, args.evidence)
