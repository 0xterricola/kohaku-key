#!/usr/bin/env python3
"""Summarize one or more completed, independently verified physical run logs."""
import argparse
import json
import re
import statistics
from pathlib import Path

FIELDS = {'commitment_ms':'COMMITMENT_MS', 'approval_ms':'APPROVAL_MS',
          'challenge_begin_ms':'CHALLENGE_BEGIN_MS', 'upload_ms':'TOTAL_UPLOAD_MS',
          'compute_ms':'TOTAL_ROUND_COMPUTE_MS', 'protocol_ms':'SIGNATURE_PROTOCOL_MS'}
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('logs', type=Path, nargs='+')
parser.add_argument('--output', type=Path)
parser.add_argument('--verification-logs', type=Path, nargs='+', required=True)
parser.add_argument('--memory-before', type=Path, required=True)
parser.add_argument('--memory-after', type=Path, required=True)
args = parser.parse_args()
if len(args.verification_logs) != len(args.logs):
    raise SystemExit('one independent verification log required per signing log')
for verified in args.verification_logs:
    if 'FRESH_SIGNATURE: PASS' not in verified.read_text():
        raise SystemExit(f'independent verification missing: {verified}')
memory_before = json.loads(args.memory_before.read_text())
memory_after = json.loads(args.memory_after.read_text())
required_memory = {'persistent_free', 'reset_free', 'deselect_free'}
if set(memory_before) != required_memory or set(memory_after) != required_memory:
    raise SystemExit('memory snapshots require persistent_free/reset_free/deselect_free')
runs = []
for path in args.logs:
    text = path.read_text()
    if 'PHYSICAL_SIGNATURE_RETURNED: PASS' not in text or 'DUPLICATE_FINAL_ROUND_REJECTED_SW: 6985' not in text:
        raise SystemExit(f'incomplete log: {path}')
    run = {}
    for key, label in FIELDS.items():
        values = re.findall(r'^'+label+r': (\d+\.\d+)$', text, re.M)
        if len(values) != 1:
            raise SystemExit(f'{path}: expected exactly one {label}')
        run[key] = float(values[0])
    rounds = re.findall(r'^ROUND_(\d{2})_MS: (\d+\.\d+)$', text, re.M)
    statuses = re.findall(r'^ROUND_(\d{2})_SW: ([0-9A-F]{4})$', text, re.M)
    if statuses != [(f'{i:02d}', '9000') for i in range(68)]:
        raise SystemExit(f'{path}: round status words')
    if len(rounds) != 68 or [int(i) for i, _ in rounds] != list(range(68)):
        raise SystemExit(f'{path}: incomplete round timings')
    upload_statuses = re.findall(r'^UPLOAD_(\d{3})_SW: ([0-9A-F]{4})$', text, re.M)
    if upload_statuses != [(f'{i:03d}', '9000') for i in range(372)]:
        raise SystemExit(f'{path}: upload status words')
    if not re.search(r'^ROUND_UPLOAD_APDUS: 372$', text, re.M):
        raise SystemExit(f'{path}: upload count')
    run['round_ms'] = [float(t) for _, t in rounds]
    run['upload_apdus'] = 372
    runs.append(run)
summary = {key: {'min': min(r[key] for r in runs), 'max': max(r[key] for r in runs),
                 'median': statistics.median(r[key] for r in runs),
                 'mean': statistics.mean(r[key] for r in runs)} for key in FIELDS}
report = {'scope':'host-observed B2 through final B7; verification is external',
          'baseline_protocol_ms':347412.56, 'runs':runs, 'summary':summary,
          'memory_before':memory_before, 'memory_after':memory_after,
          'note':'Memory snapshots are externally supplied and are not card-attested by this parser.'}
if args.output:
    args.output.write_text(json.dumps(report,indent=2)+'\n')
else:
    print(json.dumps(report,indent=2))
