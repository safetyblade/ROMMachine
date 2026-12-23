"""Package only the reviewed SR-02 reference entry and dependencies after npm ci && npm run build."""
import json
from pathlib import Path
import subprocess
import sys

repo = Path(sys.argv[1]).resolve()
revision = "356fd987b594ee496387921e38fee447959fd67a"
assert subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip() == revision
subprocess.run(["git", "diff", "--exit-code", "HEAD"], cwd=repo, check=True)
dist = repo / "dist"
manifest = json.loads((dist / "cartlink.json").read_text())
assert manifest["id"] == "splitrecord"
assert manifest["entryUrl"] == "https://splitrecord.vercel.app/cartlink-reference.html"
assert set(manifest["capabilities"]) == {"search", "pin", "reference"}
games = json.loads((repo / "src/data/catalog.json").read_text())["games"]
assert manifest["games"] == [g["title"] for g in games]
assert [g["id"] for g in games[:6]] == ["sm64", "kirby", "nes-golf", "alttp", "celeste", "mc-java"]

out = Path("lemuroid-app/src/main/assets/cartlink/splitrecord")
out.mkdir(parents=True, exist_ok=True)
tools = json.loads((dist / "cartlink-tools.json").read_text())
assert tools["schemaVersion"] == 1 and tools["transport"] == "cartlink/2"
assert len(games) == 20
for name in ("reference-v1.json", "cartlink-tools.json"):
    (out / name).write_bytes((dist / name).read_bytes())
assets = dist / "assets"
files = {"cartlink-reference.html": dist / "cartlink-reference.html",
         "icon.svg": dist / "icon.svg", "summit.svg": dist / "summit.svg"}
for name, pattern in [("provider.js", "cartlink-reference-*.js"), ("reference.js", "src-*.js"),
                      ("reference.css", "src-*.css"), ("sans.woff2", "plus-jakarta-*.woff2"),
                      ("mono.woff2", "jetbrains-mono-*.woff2")]:
    files[name], = assets.glob(pattern)
for name, src in files.items():
    content = src.read_bytes()
    if name.endswith((".html", ".js", ".css")):
        for target, item in files.items():
            if item.parent == assets:
                content = content.replace(("/assets/" + item.name).encode(), ("/" + target).encode())
                content = content.replace(("./" + item.name).encode(), ("./" + target).encode())
        if name.endswith(".html"):
            content = content.replace(b"</body>", b'<script src="/navigation.js"></script></body>')
    (out / name).write_bytes(content)
licenses = [manifest["license"], (dist / "LiveSplit-LICENSE.txt").read_text()]
for dep in ["react", "react-dom", "scheduler", "lucide-react", "tailwindcss",
            "@fontsource-variable/jetbrains-mono", "@fontsource-variable/plus-jakarta-sans"]:
    licenses.extend([dep, (repo / "node_modules" / dep / "LICENSE").read_text()])
(out / "NOTICES.txt").write_text("\n\n".join(licenses).rstrip() + "\n")
