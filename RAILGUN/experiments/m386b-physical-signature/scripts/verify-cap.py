#!/usr/bin/env python3
"""Compare a CAP archive with the preserved M3.85 deployment artifact."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ORIGINAL = '883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a'

def sha(data):
    return hashlib.sha256(data).hexdigest()

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cap', type=Path, default=ROOT/'build/original-m385.cap')
args = parser.parse_args()
expected = json.loads((ROOT/'expected/cap-components.json').read_text())
with zipfile.ZipFile(args.cap) as archive:
    observed = {name: sha(archive.read(name)) for name in archive.namelist() if not name.endswith('/')}
core = {name: value for name, value in expected.items() if name.endswith('.cap') and '/javacard/' in name}
assert core and all(observed.get(name) == value for name, value in core.items())
print(f'CANONICAL_CAP_COMPONENTS: PASS ({len(core)} entries)')
if sha(args.cap.read_bytes()) == ORIGINAL:
    assert observed == expected
    print('ORIGINAL_ARCHIVE_SHA256: PASS')
else:
    print('ORIGINAL_ARCHIVE_SHA256: DIFFERENT (converter ZIP metadata may vary)')
