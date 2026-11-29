# Experimental security boundaries

The current M3.85 research signer generated a spending key internally and produced a complete physical BabyJubJub EdDSA-Poseidon signature in M3.86b. M3.86c.1 rejected three corrupted correction cases and nine continuation attempts, then recovered in a fresh session. This supports the tested session revocation behavior only. The evidence does not establish physical memory erasure or resistance to fault injection and side channels.

## Implemented and observed boundaries

- On-card key generation, public curve/subgroup membership checks, persistence across reselect, nonce commitment, message authorization, and SCv2 authenticated streaming were observed in the recorded research sequence.
- A public inverse witness is verified internally before the accelerated B9 path; invalid witnesses are rejected and the legacy path remains available. Ten physical witness negatives passed, with recorded session revocations.
- Batched corrections are authenticated before arithmetic. The simulator showed dedicated workspace erasure; physical status-word rejection is not memory erasure evidence.
- The physical signature passed an independent dense Poseidon computation and independent BabyJubJub equation check, including wrong-message rejection.
- The hash of a source CAP identifies a source artifact. It does not independently attest which bytes were installed on the physical card.

## Unverified properties

- Live RAILGUN transaction interoperability and exact deployed engine/circuit encoding.
- Trusted transaction intent authorization and protection against a malicious host or compromised display.
- Durable nonce safety across power loss, interrupted updates, and faulted sessions.
- Side-channel resistance and fault-injection resistance.
- Independent security review and production readiness.

The November 19 and 25 external JCOP4 public-input primitive probes do not validate secret-key signing or these security properties. No wallet identifiers, credentials, unique certificates, or spending keys belong in public evidence. See the [evidence provenance](../evidence/README.md) and [roadmap](ROADMAP.md).
