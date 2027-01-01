"""Compare two local Advanced exports within one uninterrupted Trilogy session.

Do not emit player paths, IDs or game names. No time-series interpolation, FPS
inference, event polling or subtraction of independent peak measurements.
"""
import argparse
import json
from pathlib import Path
import re


def one(pattern, report):
    matches = re.findall(pattern, report, re.MULTILINE)
    if len(matches) != 1:
        raise ValueError("Missing or ambiguous capture field")
    return matches[0]


def parse(report):
    identity = tuple(one(r"^" + field + r"[ \t]*([^\r\n]+)", report).strip()
                     for field in ("session:", "cartridgeId:", "buildRevision:", "selected_core_file_sha256="))
    if any(x.lower() in ("", "not_captured", "unknown", "-") for x in identity):
        raise ValueError("Unverified session")
    if not re.fullmatch("[0-9a-fA-F]{64}", identity[-1]):
        raise ValueError("Missing core digest")
    settings = tuple(one(r"\b" + key + r"=(\d+)", report) for key in
                     ("dual", "shader", "wait", "skip_efb_ram", "skip_xfb_ram", "defer", "skip_dupe_xfb"))
    bins = one(r"bins_le_8334_16684_25000_33368_over=((?:\d+,){4}\d+)", report)
    totals = {"time_ms": int(one(r"^createdAtMillis:\s*(\d+)", report)),
              "fifo_missing_frames": int(one(r"FIFO missing stereo frames=(\d+)", report))}
    for label, count in zip(("le8334", "to16684", "to25000", "to33368", "over33368"), bins.split(",")):
        totals["run_us_" + label] = int(count)
    for key in ("fifo_short_callbacks", "prime_callbacks", "ram_readbacks", "gpu_loop_wall_ms",
                "gpu_loop_thread_cpu_ms", "sync_pipeline_count", "wbfs_reads"):
        totals[key] = int(one(r"\b" + key + r"=(\d+)", report))
    totals["readback_ms"] = int(one(r"ram_readbacks=\d+ max_us=\d+ total_ms=(\d+)", report))
    snapshot = {key: int(one(r"\b" + key + r"=(\d+)", report))
                for key in ("guest_speed_permille", "max_consecutive_short", "callback_gap_max_us")}
    return (identity, settings), totals, snapshot


def interval(first, last):
    a, x, start = parse(first)
    b, y, end = parse(last)
    delta = {key: y[key] - x[key] for key in x}
    if a != b or delta["time_ms"] <= 0 or min(delta.values()) < 0:
        raise ValueError("Changed session, settings, clock or counters")
    return {"interval": delta, "initial_snapshot": start, "final_snapshot": end}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("first", type=Path)
    parser.add_argument("last", type=Path)
    args = parser.parse_args()
    print(json.dumps(interval(args.first.read_text(), args.last.read_text()), indent=2))
