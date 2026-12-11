#!/usr/bin/env python3
"""Reconstruct and verify the approved ASSET-11 package; no app files are modified."""
import argparse, hashlib, json, zipfile
from pathlib import Path

root = Path(__file__).resolve().parent
meta = json.loads((root / "transport_manifest.json").read_text(encoding="utf-8"))
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("output", type=Path, help="New extraction directory outside Android production sources")
args = parser.parse_args()
out = args.output.resolve()
if out.exists():
    raise SystemExit("Refusing to overwrite an existing output directory")
data = bytearray()
for part in meta["parts"]:
    block = (root / part["filename"]).read_bytes()
    if len(block) != part["size_bytes"]:
        raise SystemExit("Part size mismatch: " + part["filename"])
    git_hash = hashlib.sha1(f"blob {len(block)}\0".encode() + block).hexdigest()
    if git_hash != part["git_blob_sha1"]:
        raise SystemExit("Part checksum mismatch: " + part["filename"])
    data.extend(block)
if len(data) != meta["size_bytes"] or hashlib.sha256(data).hexdigest() != meta["sha256"]:
    raise SystemExit("Archive checksum mismatch")
import io
with zipfile.ZipFile(io.BytesIO(data)) as z:
    if z.testzip() is not None:
        raise SystemExit("ZIP CRC verification failed")
    for entry in z.infolist():
        path = (out / entry.filename).resolve()
        if not path.is_relative_to(out):
            raise SystemExit("Unsafe ZIP path: " + entry.filename)
    out.mkdir(parents=True)
    z.extractall(out)
entries = (out / "SHA256SUMS.txt").read_text(encoding="utf-8").splitlines()
for line in entries:
    if not line.strip():
        continue
    digest, name = line.split(maxsplit=1)
    file = (out / name.lstrip("*")).resolve()
    if not file.is_relative_to(out) or hashlib.sha256(file.read_bytes()).hexdigest() != digest:
        raise SystemExit("File checksum mismatch: " + name)
print(f"Verified archive and {len(entries)} file checksums; extracted to {out}")
print("Read CODEX_HANDOVER.md and runtime_import.csv before changing any Android files.")
