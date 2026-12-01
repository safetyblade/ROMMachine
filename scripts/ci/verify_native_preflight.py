#!/usr/bin/env python3
"""Use the same receipt and packaging checks in selective preflight and APK assembly."""
import json
import sys
from pathlib import Path

from ci01_legacy_engines import contract as verify_legacy
from ci01_remaining_engines import verify as verify_remaining
from retain_ci01_host_metadata import check as check_host
from retain_ci01_sources import check as check_sources
from wiiu_cemu_contract import require_guest_atomic64, require_visible_drc_guard


def verify(engine, directory):
    directory = Path(directory)
    if engine in ("ps1", "psp", "dc", "gc", "ps2"):
        verify_legacy(engine, directory)
        return
    verify_remaining(engine, directory)
    if engine in ("hakux", "xenia", "armsx2"):
        check_sources(engine, directory)
    elif engine == "libretrodroid":
        check_host(directory)
    elif engine == "cemu":
        proof = json.loads((directory / "native-evidence.json").read_text())
        require_guest_atomic64(proof)
        require_visible_drc_guard(proof)


if __name__ == "__main__":
    try:
        verify(sys.argv[1], sys.argv[2])
    except (ValueError, OSError, KeyError, TypeError) as error:
        print("Native candidate rejected: " + str(error), file=sys.stderr)
        sys.exit(2)
    print("Exact native receipt and packaging contract verified")
