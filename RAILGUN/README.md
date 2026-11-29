# RAILGUN — secure element research

Experimental BabyJubJub EdDSA-Poseidon signing and JavaCard arithmetic research. **The current physical signer is M3.85**, deployed and validated in M3.86. The latest complete physical signature took **347412.56 ms** (5 minutes 47.413 seconds) on the tested JCOP4 configuration. This is a research result, not production readiness or live RAILGUN transaction interoperability.

The [portable M3.86b reproduction kit](experiments/m386b-physical-signature/README.md) provides the original CAP, authenticated public records, offline verifier, and gated development-card host workflow. Its source rebuild remains review-required. The [M3.86b complete physical signature technical report](benchmarks/M3.86b-PHYSICAL-SIGNATURE.md) gives the full protocol, all 68 round timings, evidence bindings and reproduction limits. The machine-readable [research status](research-status.json) is authoritative for milestone and deployment state. Read the [research history](docs/RESEARCH-HISTORY.md), [evidence index](evidence/README.md), [performance index](benchmarks/HARDWARE-LEADERBOARD.md), [security boundaries](docs/SECURITY.md), and [roadmap](docs/ROADMAP.md) for interpretation.

## Current measured signer

M3.86b exercised the M3.85 authenticated batched linear arithmetic CAP after M3.86a.3 provisioning. A new research spending key was generated internally; no spending-key export was observed. The host used SCv2 and authenticated streaming Poseidon records. The card generated a nonce commitment, accepted message authorization, computed the challenge and returned a signature. An independent dense Poseidon reference and independent BabyJubJub signature equation verified the result. A wrong message and duplicate final round were rejected. No transaction was broadcast.

| Physical signing stage | Host-observed latency |
| --- | ---: |
| Commitment | 3047.90 ms |
| Approval | 65.37 ms |
| B9 challenge initialization | 13706.50 ms |
| Poseidon computation | 284601.71 ms |
| Record uploads | 45780.25 ms |
| **Complete protocol** | **347412.56 ms** |

The 68 authenticated rounds used 372 upload APDUs. Stage figures are diagnostic timing scopes and do not sum exactly to the complete protocol. M3.86c.1 then rejected corrupted correction terms at rounds 0, 4 and 67 with `6A80`; nine continuation attempts returned `6985`. Fresh-session recovery passed. These observations do not establish physical memory erasure, side-channel resistance, or fault-injection resistance.

## Architecture and evidence levels

```mermaid
flowchart LR
  H[Untrusted host: public records and witness] -->|SCv2 authenticated stream| C[Research card signer]
  C -->|nonce commitment and signature| H
  C --> K[Internally generated spending key]
  H --> V[Independent public verifier]
```

The host can supply public arithmetic witnesses and streaming records. The card authenticates records before arithmetic and verifies the public inverse witness internally, retaining a legacy fallback. The key stays inside the card during the recorded signing path. Authentication and cryptographic equation checks do not prove that a user understood or approved a RAILGUN transaction. The source CAP SHA-256 is a build fingerprint, **not independent attestation of the exact bytes resident on the card**.

Evidence is classified as mathematical validation, host JVM timing, JavaCard simulator execution with simulated RSA primitives, isolated physical public-input primitive measurements, or complete physical signatures. These are different claims. The [history](docs/RESEARCH-HISTORY.md) labels each milestone.

## Earlier hardware tracks

JCOP3 experiments established native custom-curve scalar multiplication, PACE-GM public point addition, RSA-assisted BN254 arithmetic, and Poseidon T3. The 7E RSA-5 T3 path verified five hashes and 325 round states at about 230.520 seconds/hash (reported); 7F Barrett verified one hash and 65 states at 255.289453 seconds. These are historical T3 workloads and are not the M3.85 T6 signer.

Mikkoph (bitgamma), an external Keycard developer, reported JCOP4 `setK((short)1)` compatibility for native custom-curve XY and PACE-GM. The tested curve's mathematical cofactor remains 8. The November 19 `4D01` PACE result was 50/50 at 150.046 ms median. A separate November 25 run physically verified the repository `4E01` CAP: 50/50 PACE vectors at 149.407 ms and 30/30 operation categories, 300/300 public APDUs, including native XY near 142 ms and RSA-1024 exponent-3 near 239 ms. These public-input primitive tests are not secret-key signing validation. See [JCOP4 results](benchmarks/JCOP4-2026-11-19.md) and the [November 25 evidence](benchmarks/JCOP4-2026-11-25.md).

## Active research decisions

- Keep M3.85 as the physical signer baseline. The M3.87 compact correction format is validated offline, not deployed; its estimated upload saving is 8368.43 ms, with physical acceleration unverified.
- Reject the M3.87 Barrett reduction candidate as a performance optimization. It was mathematically correct and faster in the host interpreter, but slower in 72/72 paired physical public-input reductions. Keep the existing long-division reducer. Do not deploy the combined Barrett candidate.
- Investigate native XY integration in M3.88. The inspected `RailgunEC` currently obtains native X values and reconstructs Y; test provider K=1, allocation constraints, full-point validation, and measured signing impact before changing the baseline.

## Offline reproduction

Run the [developer setup](DEVELOPER-SETUP.md) commands and [evidence validator](scripts/check_research_evidence.py). The [archive workflow](evidence/README.md) explains source and sanitized derivative SHA-256 values. This repository contains public research artifacts only. No wallet credentials, unique card certificates, or physical card access is required for offline validation.

### Public checkout reproduction

M3.86b was reproduced from the public GitHub checkout
on the existing JCOP4 signer in **347616.82 ms**.

The original fastest verified benchmark remains
**347412.56 ms**.

See the [reproduction kit](experiments/m386b-physical-signature/README.md)
and [public reproduction evidence](experiments/m386b-physical-signature/expected/public-reproduction.json).

Fresh installation and independent second-card execution
remain unverified.


### Architecture and security boundaries

The [M3.86b research overview](docs/M3.86b-RESEARCH-OVERVIEW.md)
explains the ZKNOX and Keycard foundations, host/card
responsibilities, signing-key containment, performance
progression, tested security properties and remaining
product-integration limitations.
