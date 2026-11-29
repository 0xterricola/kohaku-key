# Pinned dependencies and acquisition

The offline verifier uses Python 3 standard library and a SHA-256 utility. The archived CAP and fixtures are included, so offline use has no external dependency.

For external compilation and source reconstruction, acquire these public sources at exact revisions using an independently trusted network, or supply byte-identical local builds:

| Component | Source and revision | Role |
| --- | --- | --- |
| Keycard applet | `https://github.com/keycard-tech/status-keycard.git` at `37393a2cbe9a54352cc8d69e97fc7ea08a840625` | Base applet and Keycard math |
| Keycard Java SDK | `https://github.com/keycard-tech/status-keycard-java.git` at `b79a031932e14a718e082241934c2fbef4bec431` | `KeycardCommandSet`, SCv2, PC/SC adapter |
| Bouncy Castle | `https://github.com/bcgit/bc-java.git` tag `r1rv65`, resolved commit `3b40be3ca8f72c84cc4092aadde3a1edea2cf726` | Host provider 1.65 |
| jCardSim | `https://github.com/status-im/jcardsim.git` at `e1e351a5adebf203e36eec57d608ebaa6a9c55fb` | Optional simulator; not required offline |
| JavaCard SDK collection | `https://github.com/martinpaljak/oracle_javacard_sdks.git` at `7cad0e6870977a8ba39851eb64c7941bce1ddb23` | SDK acquisition reference; verified M3.85 rebuild uses jc310b43_kit and target API 3.0.4; obey Oracle license |
| ZKNOX simulation build reference | `https://github.com/ZKNoxHQ/keycard-sim.git` at `36d3a677af3cf489212e41e8aedfa31baefa7937` | Build instructions and research lineage; **not** an exact M3.85 source tree |

## Verified M3.85 source reconstruction dependencies

The successful controlled rebuild used:

| Component | Verified configuration |
| --- | --- |
| JDK | Temurin 17.0.21.1+2 |
| Java Card target | 3.0.4 |
| Java Card kit | jc310b43_kit |
| Native classes | 15 |
| CAP components | 10 |

Required artifact fingerprints:

| Artifact | SHA-256 |
| --- | --- |
| Keycard math JAR | `ca36e1efe9f99fbf9f4bf28ded50333ccb66abad353ea5f4c17e6d1f620f7760` |
| Keycard math CAP | `3a331eb96a6f4b58432a9f155d16c49df3049b4942eebafccb45c82644d3ac28` |
| Keycard math EXP | `b75f7cddfd80a6e09af8b1fc5bc409592864d932a5c0d02f1caaa58fe5168aba` |
| Java Card converter tools.jar | `7a3c27f3c0856f73fb7eb10a8f918e4db6e82e593c50e097866c3bcd74b3717f` |
| Historical Keycard SDK JAR | `28ee6ad93917c1cfb09ef447d48d6a0d6b55dbeea2aa189820045ed7abee6bc1` |
| Historical jCardSim JAR | `ff3ce568df0e5a59c41637c0610221f445c8a5c4a6b6b44e442e6e5f1451b031` |
| Historical Bouncy Castle JAR | `e409cc1cc1e501db4308946653186ef1774d533fec8b9c111c875e5628b3c6b5` |

The API JAR fingerprint and recovered source fingerprints
are recorded in `card/recovery-inventory.json`.

Use `scripts/rebuild-card.py` for the controlled compilation
and converter sequence. The local rebuild reproduced all
15 class hashes and all ten CAP components.

Independent acquisition of every pinned dependency remains
to be verified. Oracle SDK binaries are not redistributed.

A reproducible host SDK build recipe is in the pinned ZKNOX `build.sh`: compile BC `core` and `prov` with `javac --release 8`; compile Keycard Java `lib` and `desktop` with `javac --release 11` against BC. Point `KC_SDK_JAR` and `BC_JAR` at those jars, then run `./scripts/compile-host.sh`. The portable host was compiled locally with Temurin 17.0.21.1+2 using `--release 17`. This is **host compilation**, separate from CAP conversion.

For physical use, the external developer additionally needs a compatible development JavaCard with sufficient free persistent, reset, and deselect memory; a PC/SC T=1 reader; a card manager that supports interactive secure management credentials, registry inspection, memory reporting, and exact AID installation; and their own card-management authorization. No card model beyond the tested JCOP4 research configuration is promised compatible. The card manager and credentials are deliberately not bundled.
