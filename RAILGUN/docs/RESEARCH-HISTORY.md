# RAILGUN research history through November 29, 2026

This chronology supplements the [canonical machine-readable status](../research-status.json). Public evidence derivatives and original source hashes are indexed in [evidence](../evidence/README.md). “Physical” means a recorded run on a research card; “native simulator” means JavaCard execution with simulated RSA primitives. Neither means production security.

## Earlier JCOP3 and JCOP4 work

The M2.22ba/bb/bc RSA-squaring evidence already recorded in [BN254 physical benchmarks](../benchmarks/BN254-RSA-PHYSICAL.md) reports 8/8, 40/40 and 72/72 physical public APDUs. Original M2 manifests were not present in the supplied consolidation workspace, so these historical results retain their existing documentation provenance; no new source digest or sample set is invented for them. The workspace does contain M3.81–M3.87 manifests and regression records, indexed here by selected public derivatives.

JCOP3 public-vector experiments established native BabyJubJub scalar multiplication through a short-Weierstrass mapping, PACE-GM public point addition, and RSA-assisted BN254 squaring. A controlled warm session verified 50/50 ECC/PACE APDUs; 120/120 historical RSA-square APDUs and five 7E Poseidon T3 hashes with 325/325 rounds passed. The 7E RSA-5 sparse-dictionary path reported about 230.520 seconds/hash. The 7F Barrett T3 experiment verified one hash and 65/65 rounds but took 255.289453 seconds against a 230.716374-second 7E `one-two` record. The timing boundaries differ. See [JCOP3 results](../benchmarks/RESULTS.md) and [7E/7F archives](../benchmarks/HARDWARE-LEADERBOARD.md).

The external November 19 JCOP4 probe found the original applets' XY/PACE paths returned `6F02`. Mikkoph's K=1 research variant passed 50/50 PACE vectors. The November 25 follow-up ran the repository `4E01` CAP successfully: 50/50 PACE and 300/300 public operation APDUs. `setK((short)1)` is a tested provider setting; the curve cofactor is 8. Temporary EC key objects were unsupported in that setup, while persistent keys with temporary agreement worked. See the [separate November 25 record](../benchmarks/JCOP4-2026-11-25.md).

## M3.81–M3.82: from arithmetic to a physical signer

M3.81 explored RSA-5 T6 arithmetic, compact constants and authenticated streaming records. The M3.81c build had no verified functional equivalence or physical operations. M3.81f reduced constant storage to 32096 bytes and verified 408 checkpoints, but did not prove physical memory fit. M3.81g.1 eliminated persistent round tables, used 1893 explicit transient kernel bytes, verified 408 simulator checkpoints and eight negative tests; RSA execution was still simulated. M3.81h then physically executed a **T6 hash, not a signature**: 68 verified rounds, 527.172 seconds computation, 532.252 seconds total wall time, 236 uploads and five negative tests. Its original `physical-results.json` SHA-256 is `a7fa57fa1a2ab0d9f86f84ca1e1e11becd17569e1d5436b64df8b4afbd638efa`.

Full resident T6 tables and early constructor layouts exceeded constrained card memory. M3.82d.3 cut dedicated kernel transient storage to 516 bytes; M3.82d.6 shared workspaces lowered it to 292 bytes; M3.82d.9 reused ECC workspace to reach 100 dedicated bytes, with 155 encrypted simulator assertions, six signatures and 408 signing rounds. Those manifests still marked physical fit and signing unverified. Subsequent staged construction and single-generation deployment addressed physical allocation. The APDU contract evolved from external challenge and record handling to internal challenge initialization and authenticated round streaming under SCv2. Physical failures and cleanup in intermediate experiments remain historical, not successful signer claims.

M3.82 integrated key lifecycle, on-card key generation, nonce commitment, message authorization, SCv2, authenticated streaming Poseidon and a bounded-memory signing engine. The M3.82h physical protocol completed in **726647.18 ms**. An independent BabyJubJub signature equation verified the output; wrong-message and duplicate-final-round cases were rejected. Key exports and transaction broadcasts were zero. The signature manifest's original SHA-256 is `02f1db961597653b4b25357abc7d302d0b5469f278d0d2e95af6c203dc9b368b`. This is a complete physical research signature, not a live RAILGUN spend.

## M3.83–M3.84: verified public inverse witness

Original B9 initialization cost **186588.55 ms**. M3.83 introduced a host-supplied *public* inverse witness for B9; the card verifies it internally before using the accelerated path. The legacy B9 path remains a fallback. The host witness cannot authorize a message or choose the secret key. M3.84b measured B9 at **13562.92 ms**, complete signing at **553480.10 ms**, Poseidon computation at **507473.07 ms**, and uploads at **29190.18 ms**. The physical signature manifest SHA-256 is `74159873532d4885e9e6f77ad3d31b2668cc915c3f44f62fee78f6d060265aa1`.

M3.84c physically tested ten invalid witness classes: zero, noncanonical, equivalent, mutated, stale, message substitution, short, long, unapproved, and duplicate begin. All ten rejected. Ten correct-witness and ten round-session continuation checks observed revocation. This proves the tested state-machine behavior, not resistance to fault injection.

## M3.85–M3.86: authenticated batched linear arithmetic

The M3.85 identity is

```text
2 * sum(x_j * c_j) = sum((x_j + c_j)^2) - sum(x_j^2) - sum(c_j^2).
```

The signer reuses state squares, authenticates correction terms with each round record, accumulates all wide integer terms exactly, halves the even result exactly, then reduces modulo the field. Reducing each partial term early would change the parity and cannot substitute for exact halving. Authentication runs before arithmetic. The RSA-5 S-box remains unchanged.

M3.85b1 reduced RSA2 calls from **1896 to 1356 per hash**, eliminating 540 RSA2 operations; RSA5 stayed at 108. It uses 408 linear reductions and 68 authenticated rounds, 71748 record bytes, and 372 upload APDUs. It adds 192 dedicated transient bytes and no RSA objects. The manifest SHA-256 is `2f9cd740b18f2de930e9fe456a852d045166ae966a737e50afbe4b08ed004edf`; current signer CAP SHA-256 is `883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a`.

M3.85c.1 executed the native streaming core in a JavaCard simulator across 37 vectors and 2516 checkpoints. Four correction negatives, twelve revocation checks, authentication-before-arithmetic and simulator workspace erasure passed. The RSA primitive was **simulated**, so this did not measure silicon RSA execution. M3.85d encrypted regression recorded 188 assertions, six verified signatures, 408 rounds, ten witness negatives, three correction negatives and nine correction-session revocations. The respective source manifest SHA-256 values are `55ae0131af352b665f42df1114e3a73a5a63389200b9638d61df09b59118d834` and `25283856b37bb9e5d73c450f73ea4ec8e1637238feb3137362ed5503a6d98a33`.

M3.86a.3 retired the prior research signer generation, left one active signer generation, provisioned a new development identity and generated a new spending key internally. Public curve/subgroup membership and persistence across reselect were checked; factory/shared applets and the memory probe were preserved. Available memory changed from **62004 to 60800 persistent**, **466 to 274 CLEAR_ON_RESET**, and **2896 to 2896 CLEAR_ON_DESELECT** bytes. The 192 additional bytes consumed reset RAM, not deselect RAM. The source provisioning SHA-256 is `aef9d2e6af8f820a022655dc05e5d20f66f0d807e2028baf866e4b3062ef2e69`. Public evidence excludes the development credential, certificate bytes and unique public wallet key.

M3.86b completed a physical signature in **347412.56 ms**: commitment 3047.90, approval 65.37, B9 13706.50, Poseidon computation 284601.71, uploads 45780.25 ms. It used 68 rounds and 372 uploads. Independent dense Poseidon and BabyJubJub equation references passed; wrong-message and duplicate-final-round cases rejected. Public key, memory and registry remained unchanged across the signing run; no spending-key export or broadcast occurred. Source manifest SHA-256: `801acad737eddd1b58ae005f907d028051ab88897d5fc638ac311844cdcdb5ba`.

The [complete M3.86b technical report](../benchmarks/M3.86b-PHYSICAL-SIGNATURE.md) includes all measured round times, exact host timing boundaries, authenticated record format, source digests and public verification limits.

M3.86c.1 physically corrupted correction terms at rounds 0, 4 and 67: 3/3 returned `6A80`. Nine continuation attempts returned `6985`; 71 valid prefix rounds and fresh-session recovery passed. Zero signatures completed in these negative tests. Public key, registry and memory were unchanged. The source SHA-256 is `e8eaff4827ba99937ba6264fb0cf6c83416724fabe34089779da16df5b433e45`. Status-word rejection does not prove physical memory erasure.

## M3.87a/b: compact corrections, offline only

Because exact halving depends on parity, a correction can be reduced modulo `2p` while preserving the field result after halving. Width drops from 64 to 32 bytes; full records from 1761 to 1569 bytes; partial records from 961 to 769 bytes. Total records fall from 71748 to 58692 bytes and uploads from 372 to 304: **13056 bytes and 68 APDUs eliminated**. The estimate is **8368.43 ms** saved in uploads, not a measured physical speedup. Record root: `440aa7b8c3c14ee4e2a4a05a1bf07cc3b583b0fea3826968db7cd6c66b198df2`.

Mathematical checks covered 408 corrections, 15096 linear rows, 2516 checkpoints, 1074 boundary cases and 408 record mutations. Native simulator checks included four correction negatives and twelve revocations. There were no additional transient arrays or RSA objects. Source SHA-256 values: M3.87a `012a2e09d0c0f215d984053e7ab2bc0770b82bb70fcfdeaccb1488cbd4c08edf`; M3.87b `96cd37a3fb745904b962f5d067f776ffb1df7bbd791c88d8ecafc333935a1b1b`. **Validated offline, not deployed; physical acceleration unverified.**

## M3.87c–g: correct Barrett arithmetic, rejected performance

The mathematical oracle verified 18743 reductions. In-place native Java validation covered 5665 direct reductions and 2516 simulator checkpoints. Quotient bytes overwrite the input workspace, with zero new transient arrays and a 33-byte persistent reciprocal. Each reduction has 1649 byte products and two fixed final correction passes; generic `modRed` and the S-box were preserved. The separate host JVM interpreter benchmark verified 14688 reductions and measured **40.728 μs legacy versus 37.250 μs Barrett per reduction**, a **1.093391×** speedup. These are host timings.

The isolated physical probe had a 2542-byte CAP component size, 64 explicit transient bytes, 2448 offline verified reductions and no wallet, signing or RSA dependencies. On JCOP4, 24 public inputs × three repetitions produced 216 measured APDUs. Both algorithms returned 72/72 correct results. Transport median was 67.163 ms; legacy/Barrett gross medians were 434.349/486.832 ms and transport-adjusted medians 367.159/419.631 ms. Adjusted speedup was **0.8750×**; Barrett won **0/72** paired trials and **0/24** input medians. Extrapolating 408 reductions gives a **21.435-second signing penalty estimate**, not a measured complete-signature result.

The temporary probe was removed; registry and available memory returned to 60800 persistent, 274 reset and 2896 deselect bytes. The combined Barrett signer candidate CAP SHA-256 was `440487d9ba4a5bfc81c94824c5e4ab2e51ee1cf3ed2b611fcf2985408ee2fa3a` and was not deployed. **Decision: reject Barrett as a physical performance optimization; keep long division and retain compact corrections independently.** The mathematical research remains valid. Source manifest SHA-256 values for M3.87c/d/e/f/g are in the [evidence index](../evidence/README.md), alongside the original physical samples SHA-256 `f61334bac5289075425ba52d4ab92f7855d8d415bfb54c7d1361058b03e30e32`.

## Superseded approaches and limits

The historical external-challenge path was superseded by card-controlled challenge initialization and authenticated streaming. Resident full Poseidon tables and early constructor layouts failed memory-fit work; shared workspace and bounded public record buffering enabled the physical signer. Public inverse witnesses are verified before acceleration, and invalid sessions revoke. Per-term modular reduction before exact halving is mathematically invalid for the batched identity. The 7F T3 Barrett path and M3.87 Barrett T6 reducer were correct but slower on measured cards. None of these results establishes trusted transaction approval, side-channel or fault resistance, live interoperability, independent review, or production readiness.

## P0.4-R1 — Physical ZKNOX reference signing

Physical JCOP4 compatibility and reference signing
validated with three independently verified signatures.

Median host-observed signing interval: 4.130233 seconds.

This is a separate host-trusted challenge architecture,
not a replacement for the M3.86b secure-element baseline.

See [benchmark](../benchmarks/P0.4-R1-PHYSICAL-REFERENCE-SIGNING.md).
