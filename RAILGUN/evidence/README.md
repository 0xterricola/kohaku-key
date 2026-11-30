# Public RAILGUN research evidence archive

This is a minimal reproducible public subset, not a copy of the research workspace. [index.json](index.json) maps each source filename and original SHA-256 to the sanitized derivative filename and SHA-256. Source fingerprints are provenance checks on supplied files, not independent attestation of the bytes resident on a physical card. The M3.85 signer CAP source fingerprint is `883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a`.

The archive contains 20 sanitized M3.81–M3.87 JSON manifests, two sanitized November 25 external contributor reports, physical M3.87g per-APDU timing samples, four allowlisted regression/execution log excerpts, the [M3.86b 68-round timing CSV](m386b-round-timings.csv), and three public reduction research artifacts (contract, Java kernel, and public fixture). The [complete M3.86b technical report](../benchmarks/M3.86b-PHYSICAL-SIGNATURE.md) explains the timing and evidence boundaries. The JSON exporter uses an explicit field allowlist and strips local paths, AIDs, development credentials, certificates, unique public keys, message/signature payloads and host identities. Source SHA-256 values remain in the index; sanitized derivative SHA-256 values use different keys. The reduction kernel and fixture were inspected as public arithmetic material before inclusion. No whole workspace, GP log, card identity, or encrypted session transcript is archived.

M3.84c's ten witness case names and counts, M3.86a.3's aggregate available-memory figures, M3.87g's public timing samples, and the November 25 PACE sample timings are retained. The original 2026-11-19 JCOP4 reports remain a separate [historical archive](../benchmarks/jcop4-2026-11-19/README.md). The November 25 report is a different CAP and session. `REPORT(1).md` and `METHOD-2026-11-19(1).md` were not located; no claim requires them.

Earlier M2.22ba/bb/bc results remain in the [existing physical benchmark record](../benchmarks/BN254-RSA-PHYSICAL.md). No original M2 manifests were found in the supplied consolidation workspace; this archive does not fabricate them. Selected M3.81–M3.82 pre-signature results are summarized in the [chronology](../docs/RESEARCH-HISTORY.md), with their intermediate manifests retained in the read-only source workspace.

## Repeat the offline archive

With the source research directory and external contributor directory already present locally:

```sh
python3 -B RAILGUN/scripts/archive_research.py --research /path/to/research --external /path/to/jcop4-4e01-2026-11-25
python3 -B RAILGUN/scripts/archive_research.py --research /path/to/research --m386b-only
python3 -B RAILGUN/scripts/check_m386b_private.py --research /path/to/research
python3 -B RAILGUN/scripts/check_research_evidence.py
python3 -B RAILGUN/scripts/check_documentation.py
```

The archive script reads source files and checks pinned SHA-256 values before writing derivatives in `RAILGUN/evidence/`. Its `--m386b-only` mode independently rebuilds and byte-compares the reviewed M3.86b derivatives when the separate external contributor archive is unavailable. The separate private-archive verifier reads the original full signature and round records and emits only pass/fail; it cannot run from this sanitized public subset alone. These scripts have no card or network dependencies. For a new milestone, add a new label, relative source path, pinned source SHA-256 and reviewed field selection in the exporter. Inspect any new source schema and amend the explicit allowlist before use. The exporter checks every historical artifact and index entry before writing and refuses conflicts or unreviewed extra files. Review all output for sensitive fields, confirm counts and SHA-256 values, then update [research-status.json](../research-status.json), this index, relevant benchmark pages, [chronology](../docs/RESEARCH-HISTORY.md) and validator source pins in the same repository change. `RAILGUN/SHA256SUMS` pins earlier CAPs and vectors as well as every archived derivative, the index and the canonical status. `index.json` separately records each original source hash and derivative hash. Do not replace an old source fingerprint with a derivative fingerprint.

The public reduction fixture stores 24 records of 96 bytes each: 64-byte big-endian input followed by its 32-byte big-endian residue modulo BN254 scalar field `0x30644e72e131a029b85045b68181585d2833e84879b9709143e1f593f0000001`. The offline validator checks every record against Python integer modulo. `reduction-kernel.java` preserves the compared long-division and in-place Barrett source for inspection. This check reproduces fixture arithmetic, not JavaCard or physical timing.

## Evidence limits

Source manifests and sanitized logs document recorded experiments; they do not independently replay the card. The signed-message payload and unique wallet public key are intentionally omitted, so this public subset supports timing, architecture, security-regression and provenance review but not independent reconstruction of the exact physical signature. Public reduction fixtures permit independent arithmetic checks. Simulator RSA results cannot establish silicon performance. The isolated physical Barrett probe establishes reduction correctness and performance on public inputs, not complete signer behavior. Physical correction status-word rejection does not prove physical workspace erasure.

## P0.4-R1 physical reference signing evidence

The [benchmark report](../benchmarks/P0.4-R1-PHYSICAL-REFERENCE-SIGNING.md)
documents the verified physical measurements.

The [sanitized timing CSV](../benchmarks/P0.4-R1-timings.csv)
contains three recorded signing samples.

Original private evidence remains archived locally.
