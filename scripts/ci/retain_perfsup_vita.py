"""Retain the signed #495 Vita payload only when current source and asset receipts agree."""
import hashlib
import json
from pathlib import Path
import shutil
import sys

# evidence/vita-component.json in the successful master APK artifact 17620615881.
RECEIPT = "39a4d8117c095bcb07bddc00e844742636c11b4cdb2588997696ca5c527fddb8"
LIBRARY = "jniLibs/arm64-v8a/libVita3K.so"
MANIFEST = "assets/cartdeck/vita3k.properties"


def retain(previous, current):
    receipt = (previous / "component.json").read_bytes()
    if hashlib.sha256(receipt).hexdigest() != RECEIPT:
        raise ValueError("Unexpected master Vita component")
    baseline = json.loads(receipt)
    actual = {path.relative_to(previous).as_posix(): hashlib.sha256(path.read_bytes()).hexdigest()
              for path in previous.rglob("*") if path.is_file() and path != previous / "component.json"}
    if actual != baseline["files"]:
        raise ValueError("Master Vita files differ from the signed release receipt")
    fresh = json.loads((current / "component.json").read_bytes())
    for key in (LIBRARY, MANIFEST):
        fresh["files"][key] = baseline["files"][key]
    if fresh != baseline:
        raise ValueError("Vita revision, dependencies, source patches or assets changed")
    for name in (LIBRARY, MANIFEST, "component.json"):
        shutil.copyfile(previous / name, current / name)
    print("Retained verified #495 Vita library and matching manifest", actual[LIBRARY])


if __name__ == "__main__":
    retain(Path(sys.argv[1]), Path(sys.argv[2]))
