"""Generate and validate an architecture-bound verified mGBA engine bundle."""
import argparse
import hashlib
import struct
from pathlib import Path

REV = "26b7884bc25a5933960f3cdcd98bac1ae14d42e2"
FILES = ("cartdeck-gba-host.exe", "mgba_libretro.dll", "GameInputRedist.dll",
         "GameInputRawInputProxy.exe", "MGBA-LICENSE", "GAMEINPUT-LICENSE", "GAMEINPUT-NOTICE")
MACHINE = {"x64": 0x8664, "arm64": 0xaa64}

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def pe_machine(path):
    with path.open("rb") as stream:
        if stream.read(2) != b"MZ":
            raise ValueError(f"not a PE binary: {path.name}")
        stream.seek(0x3c)
        offset, = struct.unpack("<I", stream.read(4))
        stream.seek(offset)
        if stream.read(4) != b"PE\0\0":
            raise ValueError(f"invalid PE signature: {path.name}")
        return struct.unpack("<H", stream.read(2))[0]

def expected(directory, arch):
    for file in FILES:
        if not (directory / file).is_file() or not (directory / file).stat().st_size:
            raise ValueError(f"missing or empty engine component: {file}")
    for file in FILES[:2]:
        if pe_machine(directory / file) != MACHINE[arch]:
            raise ValueError(f"wrong native machine: {file}")
    return {"schema": "1", "id": "mgba", "version": "0.10.5", "revision": REV,
            "architecture": arch, "protocol": "gba-pipe-v1", "systems": "gba",
            "channel": "verified", **{f"sha256.{f}": sha(directory / f) for f in FILES}}

def run():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=("create", "verify"))
    parser.add_argument("--directory", type=Path, required=True)
    parser.add_argument("--arch", choices=MACHINE, required=True)
    args = parser.parse_args()
    data = expected(args.directory, args.arch)
    manifest = args.directory / "engine.properties"
    if args.action == "create":
        manifest.write_text("".join(f"{k}={v}\n" for k,v in data.items()), encoding="ascii")
    else:
        actual = dict(line.split("=", 1) for line in manifest.read_text(encoding="ascii").splitlines())
        if actual != data:
            raise ValueError("engine manifest or hash mismatch")
        extras = {p.name for p in args.directory.iterdir()} - set(FILES) - {"engine.properties"}
        if extras:
            raise ValueError(f"unexpected engine components: {sorted(extras)}")
    print(f"ENGINE_BUNDLE_PASS id=mgba architecture={args.arch} machine={MACHINE[args.arch]:04x}")

if __name__ == "__main__":
    run()
