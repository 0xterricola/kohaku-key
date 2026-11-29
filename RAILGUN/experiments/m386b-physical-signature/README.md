# M3.86b physical signature reproduction kit

**Status: source-to-CAP reproduction verified locally.**
This kit includes the original deployment CAP, all 15
recovered native Java source files, 68 authenticated public
round records, a portable host harness, independent verifier,
and benchmark instrumentation.

A clean source rebuild reproduced all 15 original native
class fingerprints and all 10 canonical CAP components.
The CAP ZIP archive differs, but its Java Card component
bytes are identical.

Independent physical execution on a second card, external
dependency acquisition, and the portable encrypted simulator
regression remain unverified. Card installation requires
the developer's own vetted card-management tooling.

Run the single offline entry point from this directory:

```sh
./scripts/offline-verify.sh
```

See [REPRODUCTION.md](REPRODUCTION.md) for the complete sequence, [DEPENDENCIES.md](DEPENDENCIES.md) for pinned acquisition, and [card/PROVENANCE.md](card/PROVENANCE.md) for verified source and CAP reconstruction. Offline verification needs Python 3 and `shasum`; no Java, reader, card, network, or dependency installation. Hardware operations require separate card-owner authorization and are disabled until `HARDWARE_AUTHORIZATION` matches the selected operation.

The **M3.85** implementation remains the current physical signer. **M3.87g** remains the latest completed research experiment. The original measured M3.86b protocol was 347412.56 ms; the number is a comparison baseline, not a pass threshold.

The unfinished simulator port is not included in this public reproduction kit.

## Validated public checkout reproduction

On 2026-11-29, this published implementation was cloned
over HTTPS, rebuilt and executed on the existing JCOP4
research signer using the public message 42.

The reproduced complete signing protocol took
**347616.82 ms**, compared with the original
**347412.56 ms** benchmark.

The independent signature verifier, benchmark parser,
all 68 rounds and 372 uploads, and memory preservation
checks passed.

See [public reproduction evidence](expected/public-reproduction.json).

The reproduction used existing pinned dependencies and
an already provisioned card. Fresh dependency acquisition,
fresh installation and second-card execution remain
unverified.
