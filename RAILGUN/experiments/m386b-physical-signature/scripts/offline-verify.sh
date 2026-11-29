#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 scripts/verify-source.py
python3 scripts/verify-cap.py
python3 scripts/verify.py
python3 -m unittest discover -s tests -v
shasum -a 256 -c SHA256SUMS
