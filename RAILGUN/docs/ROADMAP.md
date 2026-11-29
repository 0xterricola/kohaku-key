# RAILGUN research roadmap

Updated November 29, 2026. The [canonical status](../research-status.json) records deployment state. The M3.85 signer is physically deployed and M3.86c.1 is its latest security regression. The latest experiment is M3.87g. No production readiness is claimed.

## M3.88 — native XY integration investigation

Inspect the current `RailgunEC` implementation first. The inspected M3.82d9 source (`RailgunEC.java` SHA-256 `9efbd911ef74f39fa9e3ca39578e77c98aa416ef8b3893f05b323383297f33e1`) uses two native X multiplications and arithmetic to reconstruct Y; it does not yet call the provider's native XY operation. The later M3.85 manifest changes the arithmetic and streaming classes, not `RailgunEC`. Benchmark a focused K=1 provider configuration and test whether direct XY can replace the reconstruction while preserving curve and subgroup validation, scalar boundary handling, and the exact signer output. The external contributor measured public-input native XY around 142 ms on a separate applet. That figure is only a feasibility input, not a signer speedup estimate.

Test key-object allocation: the contributor's JCOP4 setup rejected temporary EC key objects while a persistent key with temporary agreement worked. Record persistent and transient memory deltas, constructor behavior, reselect behavior, and failures. First validate mathematical equivalence and simulator behavior; then use a separately reviewed physical candidate and complete signing regression. Keep M3.85 until a materially better candidate passes.

## Compact corrections

M3.87a/b reduced correction constants from 64 to 32 bytes by taking them modulo `2p`, preserving parity and the value after exact halving. Mathematical and native simulator checks passed, with no extra transient arrays or RSA objects. This remains **validated offline, not deployed**. After M3.88 source review, combine it only behind authenticated-record, encrypted-session, negative-test, memory, and complete physical-signature gates. Measure upload savings rather than adopting the 8368.43 ms estimate as a result.

## Security and interoperability gates

Live RAILGUN transaction interoperability, trusted transaction authorization, side-channel resistance, fault-injection resistance, independent security review, and production readiness remain unverified. Review SCv2, key lifecycle and recovery, approval semantics, malicious-host behavior, nonce and session fault handling, and exact RAILGUN engine/circuit message encoding. The current physical signature verifies an experimental message, not a live transaction.

## Closed and preserved decisions

M3.82 proved complete physical streaming signing. M3.83/M3.84 accelerated B9 with a verified public inverse witness. M3.85 introduced authenticated batched linear arithmetic and M3.86 deployed and validated it. M3.87g rejected Barrett for physical performance while preserving its mathematical and native research record. See the [chronology](RESEARCH-HISTORY.md), [leaderboard](../benchmarks/HARDWARE-LEADERBOARD.md), and [evidence index](../evidence/README.md).
