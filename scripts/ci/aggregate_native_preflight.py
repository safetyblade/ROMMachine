#!/usr/bin/env python3
"""Aggregate isolated preflight evidence; never collapse matrix job outputs."""
import json
import os
from pathlib import Path

ENGINES = ["ps1","psp","dc","gc","ps2","hakux","xenia","armsx2","cemu","libretrodroid"]


def aggregate(root):
    result = {}
    rows = []
    for engine in ENGINES:
        row = json.loads((Path(root) / (engine + ".json")).read_text())
        if row["engine"] != engine or "selection" not in row:
            raise ValueError("Invalid native preflight record: " + engine)
        result[engine] = row["selection"]
        rows.append(row)
    return result, rows


if __name__ == "__main__":
    result, rows = aggregate("work/native-selection")
    missing = [engine for engine in ENGINES if result[engine] is None]
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        print("selection=" + json.dumps(result, separators=(",", ":")), file=output)
        print("missing=" + json.dumps(missing, separators=(",", ":")), file=output)
        print("count=" + str(len(missing)), file=output)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print("## Native preflight", file=summary)
        print("| Component | Decision | Candidates checked | Download bytes | Milliseconds |", file=summary)
        print("|---|---|---:|---:|---:|", file=summary)
        for row in rows:
            decision = "rebuild" if row["selection"] is None else "reuse"
            print("| {engine} | {decision} | {checked} | {downloaded_bytes} | {elapsed_ms} |".format(
                decision=decision, **row), file=summary)
