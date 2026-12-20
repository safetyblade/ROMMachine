"""Reject non-native candidate core/probe and emit a non-promotable manifest."""
import hashlib
import json
import struct
import sys
from pathlib import Path

arch, engine, core, probe = sys.argv[1:]
expected={"x64":0x8664,"arm64":0xaa64}[arch]
def machine(path):
    with Path(path).open("rb") as f:
        if f.read(2)!=b"MZ": raise ValueError("Not PE")
        f.seek(0x3c); offset,=struct.unpack("<I",f.read(4))
        f.seek(offset)
        if f.read(4)!=b"PE\0\0": raise ValueError("Invalid PE")
        return struct.unpack("<H",f.read(2))[0]
for p in (core,probe):
    if machine(p)!=expected: raise ValueError(f"Wrong machine: {p}")
data={"schema":1,"engine":engine,"architecture":arch,"machine":f"{expected:04x}",
      "channel":"candidate","promoted":False,"protocol":"classic-probe-v1",
      "core_sha256":hashlib.sha256(Path(core).read_bytes()).hexdigest(),
      "source":(Path(core).parent/"SOURCE.txt").read_text().strip()}
(Path(core).parent/"candidate.json").write_text(json.dumps(data,indent=2))
print(f"CLASSIC_MACHINE_PASS engine={engine} architecture={arch} machine={expected:04x}")
