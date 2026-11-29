#!/usr/bin/env python3
"""Check preserved research source snapshots against original M3.85 manifest pins."""
import hashlib
from pathlib import Path
root = Path(__file__).resolve().parents[1]
expected = {
    'Bn254UnifiedMath.java': '672e4c10d473f0f9273f5394d3f39335dc8e773bf3a39d56e8137fa3da15dcea',
    'RailgunSigningEngine.java': 'b169a2407ff995152d38a8f21a2986af7a2f951aadb66cbc042da50dbc5a2cb6',
    'StreamingPoseidonCore.java': '8d7058b44082d7d5a960fa6d566a4de253c646b550475ed017eee1ff964fec8a',
}
for name, digest in expected.items():
    assert hashlib.sha256((root/'card/source'/name).read_bytes()).hexdigest() == digest, name
print('PRESERVED_M385_SOURCES: PASS (3 original research snapshots)')


# Complete recovered source inventory
import json

inventory = json.loads(
    (root / "card/recovery-inventory.json").read_text()
)

rows = inventory["classes"]
names = {row["class"] for row in rows}

if len(rows) != 15 or len(names) != 15:
    raise SystemExit("Invalid recovered source inventory")

actual_names = {
    p.stem for p in (root / "card/source").glob("*.java")
}

if actual_names != names:
    raise SystemExit("Recovered source inventory mismatch")

for row in rows:
    p = root / "card/source" / (row["class"] + ".java")
    digest = hashlib.sha256(p.read_bytes()).hexdigest()
    if digest != row["source_sha256"]:
        raise SystemExit("Recovered source mismatch: " + p.name)

evidence = json.loads(
    (root / "expected/source-rebuild.json").read_text()
)

if evidence["source_inventory_sha256"] != hashlib.sha256(
    (root / "card/recovery-inventory.json").read_bytes()
).hexdigest():
    raise SystemExit("Source rebuild evidence mismatch")

print("RECOVERED_NATIVE_SOURCES: PASS (15/15)")
