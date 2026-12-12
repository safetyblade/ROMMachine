#!/usr/bin/env python3
"""Confine Vita3K host storage while retaining the original JNI classes."""
import sys
from pathlib import Path

root = Path(sys.argv[1])
path = root / "android/app/src/main/java/org/vita3k/emulator/data/AppStorage.kt"
source = path.read_bytes()
old = b'return (context.getExternalFilesDir(null) ?: context.filesDir ?: File(context.cacheDir, "files")).absolutePath'
new = b'return File(context.filesDir, "cartdeck/vita-owner").absolutePath'
if source.count(old) != 1:
    raise SystemExit("Unexpected Vita3K storage root; review upstream first")
path.write_bytes(source.replace(old, new))
