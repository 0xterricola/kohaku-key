# Hybrid RAILGUN signing — physical research v1

This archive preserves the dedicated JavaCard research
implementation used as the card-side counterpart of
[Keycard Shell PR #240](https://github.com/keycard-tech/keycard-shell/pull/240).

It is an experimental signing implementation, not a
production wallet or transaction authorization system.

## Artifacts

| Path | Description |
| --- | --- |
| `build/hybrid.cap` | Original physically tested deployment CAP |
| `card/source/` | Frozen JavaCard source snapshot |
| `card/UPSTREAM-LICENSE-APACHE-2.0.txt` | Upstream license |
| `card/KEYCARD-SIM-NOTICE.txt` | Archived upstream attribution |
| `SHA256SUMS` | Publication integrity manifest |

Original CAP SHA-256:

`13d14161ec4831db9d0ad9eaf57b80acf20cd08dd7fc608c1fe3790d0ddecf83`

The CAP is preserved byte-for-byte. It was not rebuilt for
this publication.

The accompanying source snapshot is preserved without
modification. Publication checksums establish archive
integrity, not independent source-to-CAP build equivalence
or attestation of resident card bytes.

## Application identifiers

| Component | AID |
| --- | --- |
| Research package | `F0424E4859423100` |
| Research signer | `F0424E4859423101` |
| Research identity | `F0424E4859423102` |

These applications are separate from the ordinary Keycard
wallet application.

## Hybrid signing architecture

| Operation | Execution environment |
| --- | --- |
| Spending scalar storage | Research applet |
| Nonce generation | Research applet |
| Nonce commitment | Research applet |
| Poseidon challenge computation | Host |
| Signature response | Research applet |
| Final signature verification | Host |

The signing protocol uses:

- B1: retrieve the spending public key.
- B2: generate and retrieve a nonce commitment.
- B3: submit the host-computed challenge and retrieve the
  signature response.

The signing interface does not export the private spending
scalar.

The host computes the Poseidon challenge. Independent
secure-element transaction authorization is not established
by this architecture.

## Source review

The principal card-side review locations are:

| Source | Review focus |
| --- | --- |
| `KeycardApplet.java` | Command dispatch and authentication |
| `RailgunSigningEngine.java` | Research command lifecycle |
| `RailgunBjjSigner.java` | Spending key, nonce and response |
| `RailgunBabyJubJub.java` | Curve parameters |
| `RailgunEC.java` | Elliptic curve operations |
| `SecureChannelV2.java` | Secure-channel lifecycle |
| `IdentApplet.java` | Research identity |
| `SharedMemory.java` | Shared identity state |
| `Bn254UnifiedMath.java` | Field arithmetic |

The archive also preserves accompanying source files that
may not be exercised by the hybrid signing path.

## Physical evidence

The dedicated JCOP4 hybrid research configuration previously
produced three independently verified signatures using a
computer as the host.

The median B2-to-B3 execution time was approximately
4.1 seconds, including host-side challenge computation.

These are previous physical card results, not Shell
firmware results.

Physical Shell signing measurements remain pending.

## Reproduction requirements

Use only a dedicated development card without valuable
wallet credentials.

Reproducing the experiment requires:

1. A compatible JCOP4 development card.
2. Authorized installation of the research package and
   its signer and identity instances.
3. Research identity and credential provisioning.
4. Research signing-key initialization.
5. An initialized SCv2-capable ordinary wallet.
6. Generation of the corresponding hardware binding headers.
7. An authorized experimental Shell firmware build.

The Shell benchmark does not install applets or initialize
their signing material.

The exact original provisioning harness and a verified
source-to-CAP rebuild procedure are not bundled in this
archive. Independent second-card reproduction is not claimed.

Card-specific bindings, credentials and private provisioning
material are deliberately excluded.

## Shell integration

Experimental Shell revision:

`c2903c0300d22128d07f252a2c2fc5aa748c3370`

The firmware requires two hardware-specific headers:

- `research_normal_identity.h`
- `research_hybrid_binding.h`

Developers reproducing the experiment must supply bindings
corresponding to their own provisioned development card.

See the [Shell Safety Review Guide](../../docs/SHELL-SAFETY-REVIEW.md)
for the firmware-side authentication, session isolation,
failure handling and outstanding physical validation.

## Provenance and limitations

The research builds on the ZKNOX Keycard simulator and
reference signing work, alongside existing Keycard applet
implementation code.

Reference upstream revision:

`7e0d650d4e6df74690a38bbdef9024296fbd05ae`

Original source notices are preserved. The accompanying
upstream license and attribution files are retained from
the related research archive.

This publication supports source inspection and experimental
reproduction. It is not a comprehensive applet security
audit, production authorization, side-channel assessment,
or certification of physical safety.
