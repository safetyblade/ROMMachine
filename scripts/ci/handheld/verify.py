"""Offline Support Intake evidence. Read a signed bundle, never a player's ROM or save."""
import argparse
import hashlib
import json
import pathlib
import re
import subprocess
import tempfile
import zipfile

# Exact reference binaries in the signed 94627286 control. New binaries require review.
CONTROL = {
    "mgba": ("fbb03681b7d7ea4fa04bac0f60a005d9fcdc732ece3df1b715fabc19d1f9b2ab", b"0.11-dev c758314a6"),
    "gambatte": ("546c3f3a5517518b74258290983164638561c47fc779588f702a5cc215a5ec59", b"v0.5.0-netlink b752252"),
}
OPTIONS = {"melonds": "melonds_touch_mode", "desmume": "desmume_pointer_device_r", "citra": "citra_analog_function"}
EXPORTS = {"retro_" + name for name in (
    "init", "deinit", "run", "load_game", "unload_game", "serialize_size", "serialize",
    "unserialize", "get_memory_data", "get_memory_size", "set_input_state", "set_video_refresh",
)}


def verify(apk):
    with apk.open("rb") as stream:
        report = {"apk": hashlib.file_digest(stream, "sha256").hexdigest(), "device": "unverified"}
    with zipfile.ZipFile(apk) as archive, tempfile.TemporaryDirectory() as work:
        for engine in [*CONTROL, *OPTIONS]:
            path = f"lib/arm64-v8a/lib{engine}_libretro_android.so"
            if archive.namelist().count(path) != 1 or archive.getinfo(path).file_size > 128 << 20:
                raise ValueError(f"Missing, duplicate or oversized component: {engine}")
            data = archive.read(path)
            if data[:6] != b"\x7fELF\x02\x01" or data[18:20] != b"\xb7\x00":
                raise ValueError(f"Expected AArch64: {engine}")
            lib = pathlib.Path(work) / "component.so"
            lib.write_bytes(data)
            output = subprocess.check_output(["nm", "-D", "--defined-only", lib], text=True)
            missing = EXPORTS - set(re.findall(r"\bretro_\w+", output))
            if missing:
                raise ValueError(f"{engine} missing {sorted(missing)}")
            digest = hashlib.sha256(data).hexdigest()
            report[engine] = {"sha256": digest}
            if engine in CONTROL:
                expected, tag = CONTROL[engine]
                if digest != expected or tag not in data:
                    raise ValueError(f"{engine} changed from control. Review source, ABI and state compatibility.")
                report[engine]["embedded_version"] = tag.decode()
            else:
                if OPTIONS[engine].encode() + b"\0" not in data:
                    raise ValueError(f"{engine} option string absent")
                report[engine]["option_string"] = OPTIONS[engine]
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=pathlib.Path)
    print(json.dumps(verify(parser.parse_args().apk), indent=2))
