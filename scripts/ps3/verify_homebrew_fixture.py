#!/usr/bin/env python3
"""Validate the generated package and PowerPC guest executable, not runtime."""
import hashlib
import json
import pathlib
import struct
import sys

root = pathlib.Path(sys.argv[1])
pkg = root / "rsxtest_flip.pkg"
elf = root / "rsxtest_flip.elf"
sfo = root / "PARAM.SFO"
with pkg.open("rb") as f:
    h = f.read(128)
assert len(h) == 128 and h[:4] == b"\x7fPKG", "not a PS3 PKG"
revision, platform = struct.unpack_from(">HH", h, 4)
assert revision in (0, 0x8000) and platform == 1, "scanner-incompatible package"
total, offset, data_size = struct.unpack_from(">QQQ", h, 24)
assert total == pkg.stat().st_size and 128 <= offset <= total and data_size <= total - offset
assert h[48:96].rstrip(b"\0") == b"UP0001-CDHB00001_00-0000000000000000"
with elf.open("rb") as f:
    e = f.read(64)
assert len(e) == 64 and e[:6] == b"\x7fELF\x02\x02", "not a 64-bit big-endian guest ELF"
assert struct.unpack_from(">H", e, 18)[0] == 21, "not PowerPC64"
assert struct.unpack_from(">Q", e, 24)[0] != 0, "missing ELF entry"
b = sfo.read_bytes()
magic, version, keys, values, count = struct.unpack_from("<5I", b)
assert magic == 0x46535000 and version == 0x101
assert 1 <= count <= 256 and 20 + count * 16 <= keys <= values <= len(b)
fields = {}
for i in range(count):
    key, fmt, size, capacity, offset = struct.unpack_from("<HHIII", b, 20 + i * 16)
    assert keys + key < values and size <= capacity and values + offset + capacity <= len(b)
    name = b[keys + key:b.index(b"\0", keys + key, values)].decode("ascii")
    if fmt == 0x204:
        assert size > 0 and b[values + offset + size - 1] == 0
        fields[name] = b[values + offset:values + offset + size - 1].decode("utf-8")
assert fields["TITLE_ID"] == "CDHB00001" and fields["CATEGORY"] in ("HG", "DG", "GD", "HM", "CB")
print(json.dumps({
    "fixture": "CDHB00001", "source_revision": "045c225d176f381cae4484b867ce1f21907c2e86",
    "package_sha256": hashlib.sha256(pkg.read_bytes()).hexdigest(),
    "elf_sha256": hashlib.sha256(elf.read_bytes()).hexdigest(),
    "package_metadata": "PASS", "powerpc64_elf": "PASS", "guest_execution": "UNVERIFIED",
    "firmware_or_commercial_content_included": False,
}, indent=2))
