"""python schema_check.py <browser output dir>   (requires jsonschema 4)"""
import json
import sys
from pathlib import Path
from jsonschema import Draft202012Validator as Schema

root = Path(__file__).resolve().parents[1]
def read(name):
    return json.loads((root / name).read_text())

card = read("interactive-card.schema.json")
pack = read("data-pack.schema.json")
web = read("web-provider.schema.json")
for contract in (card, pack, web):
    Schema.check_schema(contract)
pack["properties"]["records"]["items"]["properties"]["interactive"] = card
Schema(web).validate(read("example-web-manifest.json"))
validator = Schema(pack)
for path in sorted(Path(sys.argv[1]).glob("*.json")):
    data = json.loads(path.read_text())
    if isinstance(data, dict) and data.get("type") == "data":
        validator.validate(data)
        print(path.name, len(data["records"]), "OK", flush=True)
