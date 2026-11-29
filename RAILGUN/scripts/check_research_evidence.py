#!/usr/bin/env python3
"""Offline RAILGUN research evidence and documentation consistency check."""
import hashlib
import csv
from decimal import Decimal
import json
import math
import re
import statistics
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RAILGUN = ROOT / "RAILGUN"

def load(path):
    return json.loads(path.read_text(encoding="utf-8"))

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def check_m386b_detail(root, status, artifacts):
    errors = []
    report_relative = "benchmarks/M3.86b-PHYSICAL-SIGNATURE.md"
    if status.get("technical_report") != report_relative or status.get("milestones", {}).get("M3.86b") != "m386b":
        errors.append("M3.86b canonical report/status drift")
    report = (root / report_relative).read_text(encoding="utf-8") if (root / report_relative).is_file() else ""
    csv_path = root / "evidence/m386b-round-timings.csv"
    log_path = root / "evidence/m386b-physical-log.txt"
    if not report or not csv_path.is_file() or not log_path.is_file():
        return errors + ["M3.86b report or detail evidence missing"]
    with csv_path.open(newline="", encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle))
    if len(rows) != 68 or [row.get("round") for row in rows] != [str(i) for i in range(68)]:
        errors.append("M3.86b round count/order/uniqueness drift")
        return errors
    if set(rows[0]) != {"round", "classification", "compute_ms", "upload_ms", "record_bytes", "upload_apdus"}:
        errors.append("M3.86b CSV schema drift")
        return errors
    for i, row in enumerate(rows):
        full = i < 4 or i >= 64
        size = 1761 if full else 961
        if (row["classification"] != ("full" if full else "partial") or row["upload_ms"] != ""
                or row["record_bytes"] != str(size) or row["upload_apdus"] != str((size + 199) // 200)):
            errors.append(f"M3.86b round structure drift: {i}")
    try:
        times = [Decimal(row["compute_ms"]) for row in rows]
    except Exception:
        return errors + ["M3.86b compute timing parse drift"]
    manifest = load(root / "evidence/m386b.json")
    if sum(times) != Decimal(str(manifest["round_compute_ms"])) or sum(int(row["record_bytes"]) for row in rows) != manifest["public_record_bytes"] or sum(int(row["upload_apdus"]) for row in rows) != manifest["upload_apdus"]:
        errors.append("M3.86b aggregate timing/transport drift")
    log = log_path.read_text(encoding="utf-8")
    log_rounds = re.findall(r"^ROUND_(\d{2})_MS: (\d+\.\d{2})$", log, re.M)
    if log_rounds != [(f"{i:02d}", f"{time:.2f}") for i, time in enumerate(times)]:
        errors.append("M3.86b physical log/CSV timing drift")
    report_rows = re.findall(r"^\| (\d{1,2}) \| (full|partial) \| (\d+\.\d{2}) \| — \| (\d+) \| (\d+) \|$", report, re.M)
    if report_rows != [(str(i), row["classification"], row["compute_ms"], row["record_bytes"], row["upload_apdus"]) for i, row in enumerate(rows)]:
        errors.append("M3.86b report round table drift")
    source_pins = {"m386b-round-timings": "801acad737eddd1b58ae005f907d028051ab88897d5fc638ac311844cdcdb5ba", "m386b-physical-log": "4109a0f090d5aef1e0a89712b3d374b507960e8e408cf66dfc194e54912cd1d1"}
    for label, source in source_pins.items():
        entry = artifacts.get(label, {})
        path = root / "evidence" / entry.get("public_file", "missing")
        if entry.get("source_sha256") != source or not path.is_file() or entry.get("public_sha256") != sha(path):
            errors.append(f"{label}: source/derivative digest binding drift")
    for page, link in {"README.md": "benchmarks/M3.86b-PHYSICAL-SIGNATURE.md", "benchmarks/RESULTS.md": "M3.86b-PHYSICAL-SIGNATURE.md", "docs/RESEARCH-HISTORY.md": "../benchmarks/M3.86b-PHYSICAL-SIGNATURE.md", "evidence/README.md": "../benchmarks/M3.86b-PHYSICAL-SIGNATURE.md"}.items():
        if link not in (root / page).read_text(encoding="utf-8"):
            errors.append(f"M3.86b report link missing: {page}")
    if (Decimal(str(manifest["total_signature_protocol_ms"])) - sum(Decimal(str(manifest[k])) for k in ("commitment_ms", "approval_ms", "challenge_begin_ms", "round_compute_ms", "round_upload_ms"))) != Decimal("210.83"):
        errors.append("M3.86b protocol remainder drift")
    return errors

def check_m386b_kit(root, status):
    errors = []
    relative = "experiments/m386b-physical-signature/README.md"
    if status.get("m386b_reproduction_kit") != relative or status.get("m386b_external_reproduction") != "source_cap_components_verified_locally_external_dependencies_and_second_card_unverified":
        errors.append("M3.86b reproduction status drift")
    reconstruction = status.get("m386b_source_reconstruction", {})
    if (
        reconstruction.get("local_build_verified") is not True
        or reconstruction.get("native_classes_identical") != 15
        or reconstruction.get("cap_components_identical") != 10
        or reconstruction.get("second_card_physical_reproduction_verified") is not False
    ):
        errors.append("M3.86b source reconstruction status drift")
    kit = root / "experiments/m386b-physical-signature"
    sums = kit / "SHA256SUMS"
    if not sums.is_file():
        return errors + ["M3.86b kit SHA256SUMS missing"]
    listed = set()
    for line in sums.read_text().splitlines():
        digest, name = line.split(None, 1)
        name = name.strip()
        listed.add(name)
        path = kit / name
        if not path.is_file() or sha(path) != digest:
            errors.append(f"M3.86b kit digest mismatch: {name}")
    required = {"build/original-m385.cap", "fixtures/record-hashes.json", "scripts/verify.py", "scripts/verify-cap.py", "host/PhysicalStreamingSignature.java"}
    required.update(f"fixtures/round-records/{i:02d}.bin" for i in range(68))
    required.add("expected/source-rebuild.json")
    required.add("card/recovery-inventory.json")
    required.add("scripts/rebuild-card.py")
    required.update(
        "card/source/" + row["class"] + ".java"
        for row in json.loads(
            (kit / "card/recovery-inventory.json").read_text()
        )["classes"]
    )
    if not required <= listed:
        errors.append("M3.86b kit required files not pinned")
    for page, link in {"README.md": relative, "benchmarks/RESULTS.md": "../"+relative,
                       "benchmarks/M3.86b-PHYSICAL-SIGNATURE.md": "../"+relative}.items():
        if link not in (root / page).read_text():
            errors.append(f"M3.86b kit link missing: {page}")
    return errors


def verify(root=RAILGUN):
    errors = []
    status = load(root / "research-status.json")
    index = load(root / status["evidence_index"])
    artifacts = index["artifacts"]
    source_pins = {
        "m381g1": "c25aa552ae7181a0f1f072f5195d6ce18fbc91eef73c57781dd0362962eb60ec",
        "m381h": "a7fa57fa1a2ab0d9f86f84ca1e1e11becd17569e1d5436b64df8b4afbd638efa",
        "m382d9": "75df69bb0b798e21c07bbc4788d292a6ca5cd8f0e3b3a3097c2e4bac4cb2e8c7",
        "m382h": "02f1db961597653b4b25357abc7d302d0b5469f278d0d2e95af6c203dc9b368b",
        "m383b": "6a5152647929f644a62a4f8e4304576a9d9216101b21427a22c6c50bb7472898",
        "m384b": "74159873532d4885e9e6f77ad3d31b2668cc915c3f44f62fee78f6d060265aa1",
        "m384c": "7b8e2dd563525b529b5421ca4b5b961b36c758a995ae7bc3b4df93d1f75d7760",
        "m385b1": "2f9cd740b18f2de930e9fe456a852d045166ae966a737e50afbe4b08ed004edf",
        "m385c1": "55ae0131af352b665f42df1114e3a73a5a63389200b9638d61df09b59118d834",
        "m385d": "25283856b37bb9e5d73c450f73ea4ec8e1637238feb3137362ed5503a6d98a33",
        "m386a3": "aef9d2e6af8f820a022655dc05e5d20f66f0d807e2028baf866e4b3062ef2e69",
        "m386b": "801acad737eddd1b58ae005f907d028051ab88897d5fc638ac311844cdcdb5ba",
        "m386b-round-timings": "801acad737eddd1b58ae005f907d028051ab88897d5fc638ac311844cdcdb5ba",
        "m386b-physical-log": "4109a0f090d5aef1e0a89712b3d374b507960e8e408cf66dfc194e54912cd1d1",
        "m386c1": "e8eaff4827ba99937ba6264fb0cf6c83416724fabe34089779da16df5b433e45",
        "m387a": "012a2e09d0c0f215d984053e7ab2bc0770b82bb70fcfdeaccb1488cbd4c08edf",
        "m387b": "96cd37a3fb745904b962f5d067f776ffb1df7bbd791c88d8ecafc333935a1b1b",
        "m387c": "e8fe6fda096fb2c8dffcbdc05dd88f274757cb6d07cc830a234f889d3f2612d3",
        "m387d": "ac688c4042e6e2a34c5aacdc757b20d421333974b71f9bc238bf0a3ac8ae8719",
        "m387e": "6700bcbc2497270e01313d47f200eee439c7373429909e4f6843c11297f8f0bb",
        "m387f": "ff3e0be79db4ebdac98f30af099456075815e52926dc8f36b5467efd79bb7c10",
        "m387g": "8b72a2f2acaf640edd157e50a57cbdd69530702ce6447e955f0f1f5742e07356",
        "m387g-samples": "f61334bac5289075425ba52d4ab92f7855d8d415bfb54c7d1361058b03e30e32",
        "jcop4-4e01-pace": "2f748b4c6b8726dec6354f9ee9f5985e144bf93b181f1806175dafc4ed0c1948",
        "jcop4-4e01-ops": "e51cda99af7cc89156c3fbc7f4136f7032eeccc3c918815e05ad4e1911c5b9bf",
        "m385c1-log": "95b853091c1f959a5dd56fda7044a3f0cb0cbfea61a38b8444374c8494d7fe0b",
        "m385d-log": "b491b31cb719e439eb1c08f6891369b124354bf2219feae7f9791906ec033c4b",
        "m387e-log": "ee386d5e7901b2baed71a304c5516fc03a1d407f5e083926f73e04177513893c",
        "reduction-contract": "e31269e8551931c173573caf0a81f9d1f6d043405ed784d3f39c6d2fea9668b5",
        "reduction-inputs": "9fb6077a2affdf2c5978ea8eb09082dae5b2ef8d8f5f2ffedcc894f198423cc2",
        "reduction-kernel": "77e977bb3fc43cc4d45134a58c8cd39936a3ee249c6f3527c6ffc0d0b02689bc",
    }
    for label, expected in source_pins.items():
        if artifacts.get(label, {}).get("source_sha256") != expected:
            errors.append(f"{label}: source SHA-256 pin mismatch")
    verbatim = {"reduction-contract", "reduction-inputs", "reduction-kernel"}
    for label, entry in artifacts.items():
        same = entry["source_sha256"] == entry["public_sha256"]
        if same != (label in verbatim):
            errors.append(f"{label}: source/public digest distinction drift")
    required = {"M3.82", "M3.83", "M3.84", "M3.84c", "M3.85", "M3.85c.1", "M3.85d", "M3.86a.3", "M3.86b", "M3.86c.1", "M3.87a", "M3.87b", "M3.87c", "M3.87d", "M3.87e", "M3.87f", "M3.87g"}
    if not required <= set(status["milestones"]):
        errors.append("milestone map incomplete")
    for milestone, label in status["milestones"].items():
        if label not in artifacts:
            errors.append(f"{milestone}: missing evidence index entry")
    missing_artifacts = False
    for label, entry in artifacts.items():
        path = root / "evidence" / entry["public_file"]
        if not path.is_file():
            errors.append(f"{label}: missing public artifact")
            missing_artifacts = True
        elif sha(path) != entry["public_sha256"]:
            errors.append(f"{label}: public SHA-256 mismatch")
        if not re.fullmatch("[0-9a-f]{64}", entry["source_sha256"]):
            errors.append(f"{label}: invalid source SHA-256")
    if status["last_evidence_update"] != index["last_evidence_update"]:
        errors.append("last evidence update mismatch")
    if (status["physical_signer"], status["latest_signer_validation"], status["latest_experiment"]) != ("M3.85", "M3.86c.1", "M3.87g"):
        errors.append("milestone status drift")
    if status["compact_corrections"] != "validated_offline_not_deployed" or status["barrett"] != "rejected_physical_performance" or status["production_ready"]:
        errors.append("deployment/security status drift")
    if status["milestones"].get(status["physical_signer"]) != "m385b1" or status["milestones"].get(status["latest_signer_validation"]) != "m386c1" or status["milestones"].get(status["latest_experiment"]) != "m387g":
        errors.append("milestone evidence mapping drift")
    if missing_artifacts:
        return errors
    errors.extend(check_m386b_detail(root, status, artifacts))
    errors.extend(check_m386b_kit(root, status))
    if sha(root / "evidence/m386b.json") != artifacts["m386b"]["public_sha256"]:
        errors.append("current signer evidence hash drift")
    a = load(root / "evidence/m382h.json"); b = load(root / "evidence/m384b.json"); c = load(root / "evidence/m386b.json")
    if status["signer_cap_sha256"] != c["cap_sha256"] or c["cap_sha256"] != "883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a":
        errors.append("current signer CAP fingerprint drift")
    if not math.isclose(c["total_signature_protocol_ms"], status["verified_signing_latency_ms"], abs_tol=0.005):
        errors.append("signing latency drift")
    if [a["total_signature_protocol_ms"], b["total_signature_protocol_ms"], c["total_signature_protocol_ms"]] != [726647.18, 553480.10, 347412.56]:
        errors.append("performance history drift")
    if not math.isclose((a["total_signature_protocol_ms"] - c["total_signature_protocol_ms"]) / a["total_signature_protocol_ms"] * 100, 52.19, abs_tol=0.01):
        errors.append("overall performance arithmetic")
    if not math.isclose((b["total_signature_protocol_ms"] - c["total_signature_protocol_ms"]) / b["total_signature_protocol_ms"] * 100, 37.231, abs_tol=0.001):
        errors.append("M3.83 performance arithmetic")
    if not math.isclose(b["round_compute_ms"] / c["round_compute_ms"], 1.783, abs_tol=0.001):
        errors.append("Poseidon performance arithmetic")
    compact = load(root / "evidence/m387a.json"); batched = load(root / "evidence/m385b1.json"); native = load(root / "evidence/m387b.json")
    if (batched["record_bytes"]-compact["record_bytes"], batched["upload_apdus"]-compact["upload_apdus"]) != (13056, 68):
        errors.append("compact record arithmetic")
    if compact["deployed"] or native["deployed"] or compact["physical_acceleration_verified"]:
        errors.append("compact deployment drift")
    barrett = load(root / "evidence/m387g.json")
    if barrett["barrett_recommended"] or barrett["transport_adjusted_speedup"] >= 1 or not barrett["probe_cleanup_verified"]:
        errors.append("Barrett decision drift")
    samples = load(root / "evidence/m387g-samples.json")
    fixture = (root / "evidence/reduction-inputs.bin").read_bytes()
    modulus = int("30644e72e131a029b85045b68181585d2833e84879b9709143e1f593f0000001", 16)
    if len(fixture) != 24 * 96 or any(
        int.from_bytes(fixture[i:i+64], "big") % modulus != int.from_bytes(fixture[i+64:i+96], "big")
        for i in range(0, len(fixture), 96)
    ):
        errors.append("public reduction fixture arithmetic mismatch")
    if len(samples) != 219 or sum(s["phase"] == "measured" for s in samples) != barrett["measured_apdus"]:
        errors.append("physical samples count drift")
    measured = [s for s in samples if s["phase"] == "measured"]
    if sum(s["response_match"] and s["status_word"] == "9000" for s in measured) != 216:
        errors.append("physical sample correctness drift")
    paired = {}
    for sample in measured:
        key = (sample["repetition"], sample["input_index"])
        paired.setdefault(key, {})[sample["operation"]] = sample["transmit_ms"]
    if len(paired) != 72 or any(set(triple) != {"transport", "long_division", "barrett"} for triple in paired.values()):
        errors.append("physical sample pairing drift")
    else:
        savings = [triple["long_division"] - triple["barrett"] for triple in paired.values()]
        input_medians = {}
        for (_, input_index), triple in paired.items():
            input_medians.setdefault(input_index, []).append(triple)
        input_wins = sum(
            statistics.median(t["barrett"] for t in triples) < statistics.median(t["long_division"] for t in triples)
            for triples in input_medians.values()
        )
        if (sum(saving > 0 for saving in savings) != barrett["barrett_paired_wins"]
                or input_wins != barrett["barrett_input_median_wins"]
                or not math.isclose(statistics.median(savings), barrett["median_paired_savings_ms"], abs_tol=0.001)):
            errors.append("physical paired comparison drift")
        if not math.isclose(barrett["long_division_adjusted_ms"] / barrett["barrett_adjusted_ms"], barrett["transport_adjusted_speedup"], abs_tol=0.001):
            errors.append("physical adjusted speedup drift")
    for operation, expected in {"transport": barrett["transport_median_ms"], "long_division": barrett["long_division_median_ms"], "barrett": barrett["barrett_median_ms"]}.items():
        timings = [s["transmit_ms"] for s in samples if s["phase"] == "measured" and s["operation"] == operation]
        if len(timings) != 72 or not math.isclose(statistics.median(timings), expected, abs_tol=0.001):
            errors.append(f"physical sample median drift: {operation}")
    pace = load(root / "evidence/jcop4-4e01-pace.json")
    if len(pace["samples"]) != 50 or sum(s["response_match"] and s["status_word"] == "9000" for s in pace["samples"]) != 50:
        errors.append("November 25 PACE count drift")
    if not math.isclose(statistics.median(s["transmit_ms"] for s in pace["samples"]), pace["median_transmit_ms"], abs_tol=0.001):
        errors.append("November 25 PACE median drift")
    ops = load(root / "evidence/jcop4-4e01-ops.json")["operations"]
    if len(ops) != 30 or sum(op["attempts"] for op in ops.values()) != 300 or sum(op["successes"] for op in ops.values()) != 300:
        errors.append("November 25 operation battery drift")
    for relative, expected in {"README.md": "347412.56", "benchmarks/HARDWARE-LEADERBOARD.md": "347412.56", "benchmarks/RESULTS.md": "347412.56", "docs/ROADMAP.md": "M3.88", "docs/SECURITY.md": "M3.86c.1"}.items():
        if expected not in (root / relative).read_text(encoding="utf-8"):
            errors.append(f"cross-document status drift: {relative}")
    # Existing integrity mechanism also covers earlier CAPs and vectors.
    pinned_files = set()
    for line in (root / "SHA256SUMS").read_text().splitlines():
        if not line.strip():
            continue
        digest, relative = line.split(None, 1)
        pinned_files.add(relative.strip())
        path = root.parent / relative.strip()
        if not path.is_file() or sha(path) != digest:
            errors.append(f"SHA256SUMS mismatch: {relative}")
    required_pins = {p.relative_to(root.parent).as_posix() for p in (root / "evidence").iterdir() if p.is_file()}
    required_pins.add("RAILGUN/research-status.json")
    if not required_pins <= pinned_files:
        errors.append("SHA256SUMS missing research artifact")
    if root == RAILGUN:
        import importlib.util
        spec = importlib.util.spec_from_file_location("check_documentation", root / "scripts/check_documentation.py")
        documentation = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(documentation)
        link_errors, _, _ = documentation.audit(ROOT, documentation.inventory(ROOT))
        errors.extend(f"documentation: {e}" for e in link_errors)
    return errors

if __name__ == "__main__":
    problems = verify()
    for problem in problems:
        print("FAIL:", problem)
    print("RESEARCH_EVIDENCE_CHECK:", "PASS" if not problems else "FAIL")
    print("ARTIFACTS_CHECKED:", len(load(RAILGUN / "evidence/index.json")["artifacts"]))
    sys.exit(bool(problems))
