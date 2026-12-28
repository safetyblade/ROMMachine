"""Active CI-01 component recipes for production and verification.

The shared CI-01 packager is itself a hashed input to all five recipes.
Keep its #495 defaults intact. Register the 3.0.4 recipe here so only
ARMSX2 includes the new configuration module in its build fingerprint.
"""
from ci01_remaining_engines import (
    EXTRA_SCRIPTS, PATCHES, SPECS, build_recipe_files, expected, main, prepare, produce, verify,
)
from ps2_next_armsx2 import SOURCE_SHA

SPECS["armsx2"] = dict(SPECS["armsx2"], sha=SOURCE_SHA)
EXTRA_SCRIPTS["armsx2"] = [
    "scripts/ci/package_ps2_runtime_support.py",
    "scripts/ci/check_ipu.py",
    "scripts/ci/check_armsx2_timing.py",
    "scripts/ci/ps2_rust_notices.py",
    "scripts/ci/ps2_sdl_contract.py",
    "scripts/ci/ci01_current_engines.py",
]
PATCHES["armsx2"] = ["armsx2-ipu.patch", "armsx2-timing.inc", "armsx2-loop.patch"]

if __name__ == "__main__":
    main()
