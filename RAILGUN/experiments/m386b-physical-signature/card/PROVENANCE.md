# M3.85 signer source and CAP provenance

`build/original-m385.cap` is the archived deployment
CAP, SHA-256
`883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a`.

The controlled rebuild produced CAP archive SHA-256
`d9eda3bbf64273bdeb47f573ac8325ed0eedbf56663e32e48b812816c8ea1488`.

All ten canonical CAP components, totaling 29514 bytes,
are byte-identical. The ZIP archives differ. These results
establish component-equivalent local source reconstruction,
not independent attestation of resident physical card bytes.

The following three research source files match the M3.85 native implementation manifest exactly:

| Research source | SHA-256 |
| --- | --- |
| `Bn254UnifiedMath.java` | `672e4c10d473f0f9273f5394d3f39335dc8e773bf3a39d56e8137fa3da15dcea` |
| `RailgunSigningEngine.java` | `b169a2407ff995152d38a8f21a2986af7a2f951aadb66cbc042da50dbc5a2cb6` |
| `StreamingPoseidonCore.java` | `8d7058b44082d7d5a960fa6d566a4de253c646b550475ed017eee1ff964fec8a` |

The complete native source set has since been recovered.
`card/source/` contains all 15 Java source files, with source
and original class fingerprints recorded in
`recovery-inventory.json`.

A fresh controlled compilation reproduced 15/15 original
native class SHA-256 values. Conversion reproduced 10/10
original CAP component SHA-256 values.

The build procedure is implemented in
`../scripts/rebuild-card.py`.

Independent source reconstruction on another developer's
machine remains unverified. The portable encrypted simulator
regression and second-card physical execution also remain
pending.

Upstream Keycard and Keycard Java source are Apache-2.0; the license text is preserved in `card/UPSTREAM-LICENSE-APACHE-2.0.txt`. ZKNOX keycard-sim is Apache-2.0; its NOTICE is preserved in `card/KEYCARD-SIM-NOTICE.txt`. The research source derivatives and CAP are included at the owner's request as research derivatives. Oracle SDK tools and proprietary card firmware are not redistributed. Anyone redistributing a full reconstructed source tree must retain upstream copyright headers, Apache-2.0 LICENSE and NOTICE, and applicable third-party notices. Bouncy Castle and Oracle SDK must be acquired under their own terms.
