#!/usr/bin/env python3
"""Create a small, allowlisted public evidence archive from local sources.

Offline only. Run from the repository root with --research and --external.
Source files are read, SHA-256 checked, and never modified. Output is confined
to RAILGUN/evidence. No card or network APIs are imported.
"""
import argparse
import csv
import hashlib
import io
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "RAILGUN/evidence"
SOURCES = {
    "m381g1": ("m381g1-simulator-cdwwzt03/streaming-manifest.json", "c25aa552ae7181a0f1f072f5195d6ce18fbc91eef73c57781dd0362962eb60ec"),
    "m381h": ("m381h-physical-streaming-yq0tal3b/physical-results.json", "a7fa57fa1a2ab0d9f86f84ca1e1e11becd17569e1d5436b64df8b4afbd638efa"),
    "m382d9": ("m382d9-ecc-workspace-ly2rjkbg/ecc-workspace-manifest.json", "75df69bb0b798e21c07bbc4788d292a6ca5cd8f0e3b3a3097c2e4bac4cb2e8c7"),
    "m382h": ("m382h-physical-signature-eq3og873/physical-signature.json", "02f1db961597653b4b25357abc7d302d0b5469f278d0d2e95af6c203dc9b368b"),
    "m383b": ("m383b-public-inverse-tikscdpr/verified-inverse-manifest.json", "6a5152647929f644a62a4f8e4304576a9d9216101b21427a22c6c50bb7472898"),
    "m384b": ("m384b-accelerated-signature-it7kw76d/physical-signature.json", "74159873532d4885e9e6f77ad3d31b2668cc915c3f44f62fee78f6d060265aa1"),
    "m384c": ("m384c-physical-witness-i5nbqd55/physical-witness-validation.json", "7b8e2dd563525b529b5421ca4b5b961b36c758a995ae7bc3b4df93d1f75d7760"),
    "m385b1": ("m385b1-authenticated-batched-bfr93x01/native-batched-manifest.json", "2f9cd740b18f2de930e9fe456a852d045166ae966a737e50afbe4b08ed004edf"),
    "m385c1": ("m385c1-fail-closed-g0wi3hyk/native-execution-manifest.json", "55ae0131af352b665f42df1114e3a73a5a63389200b9638d61df09b59118d834"),
    "m385d": ("m385d-encrypted-batched-iq625q79/encrypted-batched-manifest.json", "25283856b37bb9e5d73c450f73ea4ec8e1637238feb3137362ed5503a6d98a33"),
    "m386a3": ("m386a3-batched-physical-tvq1y5wl/provisioning.json", "aef9d2e6af8f820a022655dc05e5d20f66f0d807e2028baf866e4b3062ef2e69"),
    "m386b": ("m386b-batched-signature-zoi_fqdb/physical-signature.json", "801acad737eddd1b58ae005f907d028051ab88897d5fc638ac311844cdcdb5ba"),
    "m386c1": ("m386c1-correction-security-ndng3chs/physical-correction-validation.json", "e8eaff4827ba99937ba6264fb0cf6c83416724fabe34089779da16df5b433e45"),
    "m387a": ("m387a-compact-corrections-0t1kra_c/compact-correction-manifest.json", "012a2e09d0c0f215d984053e7ab2bc0770b82bb70fcfdeaccb1488cbd4c08edf"),
    "m387b": ("m387b-compact-native-e1g3ptn1/compact-native-manifest.json", "96cd37a3fb745904b962f5d067f776ffb1df7bbd791c88d8ecafc333935a1b1b"),
    "m387c": ("m387c-barrett-oracle-_s3qdmsr/barrett-oracle-manifest.json", "e8fe6fda096fb2c8dffcbdc05dd88f274757cb6d07cc830a234f889d3f2612d3"),
    "m387d": ("m387d-inplace-barrett-1bfuea27/barrett-native-manifest.json", "ac688c4042e6e2a34c5aacdc757b20d421333974b71f9bc238bf0a3ac8ae8719"),
    "m387e": ("m387e-barrett-candidate-y5_s6km1/barrett-cap-candidate.json", "6700bcbc2497270e01313d47f200eee439c7373429909e4f6843c11297f8f0bb"),
    "m387f": ("m387f-isolated-reduction-077djhhw/reduction-probe-manifest.json", "ff3e0be79db4ebdac98f30af099456075815e52926dc8f36b5467efd79bb7c10"),
    "m387g": ("m387g-physical-reduction-sjp5yy1z/physical-reduction-comparison.json", "8b72a2f2acaf640edd157e50a57cbdd69530702ce6447e955f0f1f5742e07356"),
}
EXTERNAL = {
    "jcop4-4e01-pace": ("raw/pace-k1-4e01-2026-11-25.json", "2f748b4c6b8726dec6354f9ee9f5985e144bf93b181f1806175dafc4ed0c1948"),
    "jcop4-4e01-ops": ("raw/native-ops-4e01-2026-11-25.json", "e51cda99af7cc89156c3fbc7f4136f7032eeccc3c918815e05ad4e1911c5b9bf"),
}
# Pin every source, including verbatim public arithmetic files and filtered logs.
# New milestones require an explicitly reviewed path and source digest here.
EXTRA_SOURCE_SHA256 = {
    "m386b-log": "4109a0f090d5aef1e0a89712b3d374b507960e8e408cf66dfc194e54912cd1d1",
    "m386b-harness": "bb4808f69384181d64b08298e488576c8e0ba542f61cbd02db076ba8d28b4637",
    "m387g-samples": "f61334bac5289075425ba52d4ab92f7855d8d415bfb54c7d1361058b03e30e32",
    "reduction-contract": "e31269e8551931c173573caf0a81f9d1f6d043405ed784d3f39c6d2fea9668b5",
    "reduction-kernel": "77e977bb3fc43cc4d45134a58c8cd39936a3ee249c6f3527c6ffc0d0b02689bc",
    "reduction-inputs": "9fb6077a2affdf2c5978ea8eb09082dae5b2ef8d8f5f2ffedcc894f198423cc2",
    "m385c1-log": "95b853091c1f959a5dd56fda7044a3f0cb0cbfea61a38b8444374c8494d7fe0b",
    "m385d-log": "b491b31cb719e439eb1c08f6891369b124354bf2219feae7f9791906ec033c4b",
    "m387e-log": "ee386d5e7901b2baed71a304c5516fc03a1d407f5e083926f73e04177513893c",
}
# Explicit scalar fields accepted for public derivative JSON. Paths, AIDs,
# certificate hashes, key material, messages and signatures are excluded.
FIELDS = set("""cap_sha256 baseline_cap_sha256 retired_cap_sha256 candidate_manifest_sha256
verified_rounds computation_seconds constant_upload_seconds total_wall_seconds
full_round_median_ms partial_round_median_ms maximum_compute_apdu_ms
persistent_round_table_bytes physical_negative_tests_passed verified_checkpoints
explicit_kernel_transient_bytes negative_tests_passed physical_memory_fit_verified
physical_operations kernel_dedicated_transient_bytes total_transient_bytes_saved
ecc_reentry_workspace_isolation populated_workspace_revocation
physical_signature_manifest_sha256 provisioning_manifest_sha256 baseline_manifest_sha256
native_execution_manifest_sha256 compact_math_manifest_sha256 compact_native_manifest_sha256
barrett_oracle_manifest_sha256 barrett_candidate_manifest_sha256 probe_manifest_sha256
record_root_sha256 samples_sha256 fixture_sha256 record_bytes public_record_bytes
upload_apdus upload_apdus_per_signature authenticated_rounds commitment_ms approval_ms
challenge_begin_ms round_compute_ms round_upload_ms total_signature_protocol_ms
baseline_b9_ms baseline_signature_protocol_ms b9_speedup total_speedup poseidon_speedup
latency_reduction_percent signature_equation_verified wrong_message_rejected
duplicate_final_round_rejected physical_signature_verified spending_key_exports
transaction_broadcast verified_public_inverse_used legacy_b9_supported
witness_negative_tests_passed correct_witness_session_revocations round_session_revocations
physical_witness_security_verified valid_accelerated_begin_verified full_signature_attempts
rsa2_calls_per_hash rsa5_calls_per_hash linear_reductions_per_hash
additional_dedicated_transient_bytes additional_persistent_public_bytes additional_rsa_objects
full_record_bytes partial_record_bytes additional_transient_arrays
verified_vectors verified_round_checkpoints verified_linear_rows verified_corrections
boundary_cases correction_mutation_checks correction_negative_tests session_revocation_checks
observed_rsa2_calls_per_hash observed_rsa5_calls_per_hash rsa_primitive_simulated
native_streaming_core_executed authentication_before_arithmetic
dedicated_workspace_wipe_verified rejected_session_state_erasure_verified
fresh_session_recovery_verified encrypted_assertions verified_signatures verified_signing_rounds
witness_negative_tests_passed correction_negative_tests_passed correction_session_revocations
physical_acceleration_verified physical_speedup_verified deployed
identity_provisioned signer_initialized spending_key_generated public_key_subgroup_verified
key_persists_across_reselect single_active_signer_generation protected_registry_preserved
physical_constructor_memory_fit_verified physical_round_execution_memory_fit_verified
tested_correction_rounds valid_prefix_rounds public_key_unchanged registry_unchanged
completed_signatures fault_injection_resistance_verified side_channel_resistance_verified
correction_width_bytes correction_modulus persistent_packet_bytes_saved
estimated_upload_savings_ms verified_boundary_cases verified_random_wide_inputs
total_verified_reductions direct_native_reduction_cases inplace_python_model_cases
byte_products_per_reduction fixed_final_subtraction_passes additional_persistent_constant_bytes
generic_modred_preserved sbox_implementation_preserved
verified_reductions benchmark_trials unique_input_positions long_division_median_ms
barrett_median_ms interpreter_speedup interpreter_performance_improved
physical_inputs repetitions measured_apdus warmup_apdus verified_legacy_reductions
verified_barrett_reductions transport_median_ms long_division_adjusted_ms
barrett_adjusted_ms gross_physical_speedup transport_adjusted_speedup
median_paired_savings_ms barrett_paired_wins barrett_input_median_wins
estimated_408_reduction_savings_seconds barrett_recommended
physical_reduction_execution_verified physical_reduction_speedup_observed
complete_signer_speedup_verified probe_cleanup_verified baseline_memory_restored
signer_apdus wallet_pin_operations cap_component_bytes transient_deselect_bytes
public_constant_bytes physical_fixture_cases verified_extracted_kernel_reductions
status mode rounds operations_verified operations_total failed_operations
apdu_attempts exact_matches vectors median_transmit_ms min_transmit_ms max_transmit_ms
wallet_signing installation stage_initialized_by_this_run
""".split())

def digest(data):
    return hashlib.sha256(data).hexdigest()

def encoded_json(value):
    return (json.dumps(value, indent=2, sort_keys=True) + "\n").encode("utf-8")

def checked_source(path, expected, label):
    raw = path.read_bytes()
    if digest(raw) != expected:
        raise ValueError(f"source SHA-256 mismatch: {label}")
    return raw

def m386b_derivatives(research):
    """Return reviewed public timing derivatives and their original source hashes."""
    base = research / "m386b-batched-signature-zoi_fqdb"
    manifest_path = base / "physical-signature.json"
    manifest_raw = checked_source(manifest_path, SOURCES["m386b"][1], "m386b")
    obj = json.loads(manifest_raw)
    log_path = base / "physical-signature.log"
    log_raw = checked_source(log_path, EXTRA_SOURCE_SHA256["m386b-log"], "m386b-log")
    checked_source(base / "host/PhysicalStreamingSignature.java", EXTRA_SOURCE_SHA256["m386b-harness"], "m386b-harness")
    rounds = obj["round_times_ms"]
    if len(rounds) != 68 or round(sum(rounds), 2) != obj["round_compute_ms"]:
        raise ValueError("M3.86b round computation mismatch")
    records = [(base / "round-records" / f"{i:02d}.bin").read_bytes() for i in range(68)]
    expected_sizes = [1761 if i < 4 or i >= 64 else 961 for i in range(68)]
    if [len(record) for record in records] != expected_sizes:
        raise ValueError("M3.86b record size mismatch")
    if hashlib.sha256(records[0]).hexdigest() != obj["record_root_sha256"] or any(
        records[i][0] != i or records[i][-32:] != hashlib.sha256(records[i+1]).digest()
        for i in range(67)
    ) or records[67][0] != 67 or records[67][-32:] != bytes(32):
        raise ValueError("M3.86b record chain mismatch")
    if sum(expected_sizes) != obj["public_record_bytes"] or sum((n + 199) // 200 for n in expected_sizes) != obj["upload_apdus"]:
        raise ValueError("M3.86b record transport mismatch")
    csv_file = io.StringIO(newline="")
    writer = csv.writer(csv_file, lineterminator="\n")
    writer.writerow(("round", "classification", "compute_ms", "upload_ms", "record_bytes", "upload_apdus"))
    for i, ms in enumerate(rounds):
        writer.writerow((i, "full" if i < 4 or i >= 64 else "partial", f"{ms:.2f}", "", expected_sizes[i], (expected_sizes[i] + 199) // 200))
    # The source log has no per-round upload latency or independent verification
    # transcript. Only exact, reviewed status/timing lines are retained here.
    pattern = re.compile(r"(?:SIGNER_SELECT_SW|AUTHENTICATED_SCV2|PRE_PIN_COMMIT_REJECTED_SW|MAIN_PIN_VERIFICATION_SW|PUBLIC_KEY_READ_SW|PROVISIONED_PUBLIC_KEY|SIGNATURE_ATTEMPT|NONCE_COMMITMENT_SW|COMMITMENT_MS|MESSAGE_APPROVAL_SW|APPROVAL_MS|CHALLENGE_BEGIN_B9|CHALLENGE_BEGIN_B9_SW|CHALLENGE_BEGIN_MS|ROUND_\d{2}(?:_MS)?|AUTHENTICATED_ROUNDS_COMPLETED|ROUND_UPLOAD_APDUS|TOTAL_UPLOAD_MS|TOTAL_ROUND_COMPUTE_MS|SIGNATURE_PROTOCOL_MS|DUPLICATE_FINAL_ROUND_REJECTED_SW|FINAL_PUBLIC_KEY_READ_SW|PUBLIC_KEY_UNCHANGED|PHYSICAL_SIGNATURE_RETURNED): (?:PASS|STARTED|[0-9]+(?:\.[0-9]+)?)")
    lines = [line for line in log_raw.decode("utf-8").splitlines() if pattern.fullmatch(line)]
    if len([line for line in lines if re.fullmatch(r"ROUND_\d{2}_MS: [0-9]+\.[0-9]+", line)]) != 68:
        raise ValueError("M3.86b log round sequence incomplete")
    for i, ms in enumerate(rounds):
        if f"ROUND_{i:02d}_MS: {ms:.2f}" not in lines:
            raise ValueError("M3.86b log/manifest round mismatch")
    lines += ["# Manifest-only fields below; absent from the original physical log."]
    for key in ("signature_equation_verified", "wrong_message_rejected", "physical_signature_verified", "spending_key_exports", "transaction_broadcast", "public_record_bytes", "record_root_sha256"):
        lines.append(f"MANIFEST_{key.upper()}: {obj[key]}")
    for boundary in ("before", "after"):
        for key in ("persistent_free", "reset_free", "deselect_free"):
            lines.append(f"MANIFEST_MEMORY_{boundary.upper()}_{key.upper()}: {obj['memory_'+boundary][key]}")
    return csv_file.getvalue().encode(), ("\n".join(lines) + "\n").encode(), digest(manifest_raw), digest(log_raw)

def protect_history(out, planned, index):
    """Refuse a changed historical label or public artifact before any write."""
    index_path = out / "index.json"
    if index_path.is_symlink():
        raise ValueError("evidence index is a symbolic link")
    if index_path.exists():
        old = json.loads(index_path.read_text(encoding="utf-8"))
        for label, entry in old["artifacts"].items():
            if index["artifacts"].get(label) != entry:
                raise ValueError(f"historical evidence conflict: {label}")
    for path, data in planned.items():
        if path.is_symlink() or (path.exists() and path.read_bytes() != data):
            raise ValueError(f"historical evidence conflict: {path.name}")
    allowed = set(planned) | {out / "README.md", index_path}
    if set(out.iterdir()) - allowed:
        raise ValueError("unreviewed files in evidence directory")
    return allowed

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--research", type=Path, required=True)
    ap.add_argument("--external", type=Path)
    ap.add_argument("--m386b-only", action="store_true", help="regenerate and compare M3.86b reviewed derivatives without external evidence")
    args = ap.parse_args()
    if args.m386b_only:
        csv_data, log_data, manifest_hash, log_hash = m386b_derivatives(args.research)
        index = json.loads((OUT / "index.json").read_text(encoding="utf-8"))["artifacts"]
        for label, filename, source_hash, data in (
            ("m386b-round-timings", "m386b-round-timings.csv", manifest_hash, csv_data),
            ("m386b-physical-log", "m386b-physical-log.txt", log_hash, log_data),
        ):
            entry = index[label]
            if entry["source_sha256"] != source_hash or entry["public_sha256"] != digest(data) or (OUT / filename).read_bytes() != data:
                raise ValueError(f"M3.86b derivative mismatch: {label}")
        print("M3.86b reviewed derivatives reproduce byte-for-byte")
        return
    if args.external is None:
        ap.error("--external is required except with --m386b-only")
    if OUT.is_symlink():
        raise ValueError("evidence directory is a symbolic link")
    OUT.mkdir(exist_ok=True)
    status = json.loads((ROOT / "RAILGUN/research-status.json").read_text(encoding="utf-8"))
    index = {"schema": 1, "last_evidence_update": status["last_evidence_update"], "artifacts": {}}
    planned = {}
    for label, base, relative, expected in [(k, args.research, *v) for k, v in SOURCES.items()] + [(k, args.external, *v) for k, v in EXTERNAL.items()]:
        src = base / relative
        raw = checked_source(src, expected, label)
        source_hash = digest(raw)
        obj = json.loads(raw)
        public = {k: v for k, v in obj.items() if k in FIELDS and isinstance(v, (str, int, float, bool))}
        if label == "m384c":
            public["witness_negative_case_names"] = sorted(obj["witness_negative_cases"])
        if label == "m386a3":
            public["memory"] = {k: {n: v for n, v in values.items() if n in {"persistent_free", "reset_free", "deselect_free"}} for k, values in obj["memory"].items()}
        if label == "m387g":
            public["memory"] = {k: {n: v for n, v in values.items() if n in {"persistent_free", "reset_free", "deselect_free"}} for k, values in obj["memory"].items()}
        if label == "jcop4-4e01-pace":
            public["samples"] = [{k: s[k] for k in ("index", "status_word", "response_match", "response_bytes", "transmit_ms")} for round_ in obj["rounds_detail"] for s in round_]
        if label == "jcop4-4e01-ops":
            public["operations"] = {name: {k: val for k, val in op.items() if k in {"attempts", "successes", "median_ms", "min_ms", "max_ms", "expected_bytes", "mismatches"} and isinstance(val, (str, int, float, bool))} for name, op in obj["operations"].items()}
        path = OUT / f"{label}.json"
        planned[path] = encoded_json(public)
        index["artifacts"][label] = {"source_file": relative, "source_sha256": source_hash, "public_file": path.name, "public_sha256": digest(planned[path])}
    csv_data, log_data, manifest_hash, log_hash = m386b_derivatives(args.research)
    for label, filename, source, source_hash, data in (
        ("m386b-round-timings", "m386b-round-timings.csv", SOURCES["m386b"][0], manifest_hash, csv_data),
        ("m386b-physical-log", "m386b-physical-log.txt", "m386b-batched-signature-zoi_fqdb/physical-signature.log", log_hash, log_data),
    ):
        path = OUT / filename
        planned[path] = data
        index["artifacts"][label] = {"source_file": source, "source_sha256": source_hash, "public_file": filename, "public_sha256": digest(data)}
    sample_source = args.research / "m387g-physical-reduction-sjp5yy1z/samples.jsonl"
    raw = checked_source(sample_source, EXTRA_SOURCE_SHA256["m387g-samples"], "m387g-samples")
    samples = [{k: s[k] for k in ("phase", "repetition", "input_index", "operation", "status_word", "response_match", "transmit_ms")} for s in (json.loads(line) for line in raw.splitlines())]
    path = OUT / "m387g-samples.json"
    planned[path] = encoded_json(samples)
    index["artifacts"]["m387g-samples"] = {"source_file": sample_source.parent.name + "/" + sample_source.name, "source_sha256": digest(raw), "public_file": path.name, "public_sha256": digest(planned[path])}
    # Public arithmetic code and fixture contain no identity or wallet state.
    for label, relative in {
        "reduction-contract": "m387c-barrett-oracle-_s3qdmsr/reduction-contract.txt",
        "reduction-kernel": "m387f-isolated-reduction-077djhhw/source/Bn254UnifiedMath.java",
        "reduction-inputs": "m387f-isolated-reduction-077djhhw/physical-reduction-inputs.bin",
    }.items():
        raw = checked_source(args.research / relative, EXTRA_SOURCE_SHA256[label], label)
        suffix = Path(relative).suffix
        path = OUT / (label + suffix)
        planned[path] = raw
        index["artifacts"][label] = {"source_file": relative, "source_sha256": digest(raw), "public_file": path.name, "public_sha256": digest(raw)}
    # Only summary counters and public vector pass lines survive from logs.
    for label, relative, pattern in [
        ("m385c1-log", "m385c1-fail-closed-g0wi3hyk/native-regression.log", r"(?:VECTOR_\d{2}|ROUND_CHECKPOINTS|RSA[25]_CALLS_PER_HASH|TOTAL_RSA[25]_CALLS|WORKSPACE_WIPE_CHECKS|ABORT_STATE_ERASURE_ROUND_\d+|SESSION_REVOKED_ROUND_\d+|CORRECTION_REJECTED_ROUND_\d+|FRESH_SESSION_RECOVERY|AUTHENTICATION_BEFORE_ARITHMETIC|NATIVE_BATCHED_EXECUTION): [A-Za-z0-9/ ]+"),
        ("m385d-log", "m385d-encrypted-batched-iq625q79/regression.log", r"(?:ASSERTIONS_PASSED|SIGNATURES_VERIFIED|DISTINCT_COMMITMENTS|ENCRYPTED_AUTHORIZATION_ORACLE|KEY_LIFECYCLE_ORACLE): [A-Za-z0-9/ ]+"),
        ("m387e-log", "m387e-barrett-candidate-y5_s6km1/reduction-comparison.log", r"(?:WARMUP_CORRECTNESS|TRIAL_\d{2}_(?:LONG_DIVISION|BARRETT)_MS|LONG_DIVISION_MEDIAN_MS|BARRETT_MEDIAN_MS|INTERPRETER_SPEEDUP|VERIFIED_REDUCTIONS|BOTH_REDUCERS_CORRECT|PUBLIC_CONSTANTS_UNCHANGED): [A-Za-z0-9/. ]+"),
    ]:
        raw = checked_source(args.research / relative, EXTRA_SOURCE_SHA256[label], label)
        lines = [line for line in raw.decode("utf-8").splitlines() if re.fullmatch(pattern, line)]
        if not lines:
            raise ValueError(f"no public regression lines: {label}")
        path = OUT / (label + ".txt")
        planned[path] = ("\n".join(lines) + "\n").encode("utf-8")
        index["artifacts"][label] = {"source_file": relative, "source_sha256": digest(raw), "public_file": path.name, "public_sha256": digest(planned[path])}
    # Preflight every historical derivative before writing any output. A revised
    # result needs a new label, rather than silently replacing archived evidence.
    index_path = OUT / "index.json"
    allowed = protect_history(OUT, planned, index)
    for path, data in planned.items():
        if not path.exists():
            path.write_bytes(data)
    if not index_path.exists() or index_path.read_bytes() != encoded_json(index):
        index_path.write_bytes(encoded_json(index))
    sums = ROOT / "RAILGUN/SHA256SUMS"
    if sums.is_symlink():
        raise ValueError("SHA256SUMS is a symbolic link")
    retained = [line for line in sums.read_text(encoding="utf-8").splitlines()
                if "  RAILGUN/evidence/" not in line and not line.endswith("  RAILGUN/research-status.json")]
    pinned = sorted(allowed) + [ROOT / "RAILGUN/research-status.json"]
    sums.write_text("\n".join(retained + [f"{digest(p.read_bytes())}  {p.relative_to(ROOT).as_posix()}" for p in pinned if p.is_file()]) + "\n", encoding="utf-8")
    print(f"Archived {len(index['artifacts'])} public artifacts; source and derivative SHA-256 recorded")

if __name__ == "__main__":
    main()
