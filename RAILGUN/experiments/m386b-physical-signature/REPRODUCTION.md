# External developer reproduction

## 1. Offline verification

From a clean copy of this directory, run `./scripts/offline-verify.sh`. It verifies the original CAP ZIP and its Java Card components; all 68 record SHA-256 values from the M3.85 manifest; the `4c565559…381c7` rooted chain and zero terminal link; 8 full and 60 partial record lengths; 71748 bytes; 372 uploads; a public Poseidon reference and six full-state checkpoints; an independently sourced circomlibjs 0.1.7 Poseidon5 vector; point validation; a generated equation-valid test signature; and wrong-message rejection. No original card or private signature is involved. `fixtures/message.bin` is the public 32-byte big-endian field element 42.

The full original record set came from the M3.86b physical run, where each record hash also matches the separately preserved M3.85 native manifest. The latter's hash root is embedded in the archived CAP. The 68 record hashes in `fixtures/record-hashes.json` are original evidence values, rather than digests invented by this kit.

## 2. Build and CAP identity

Acquire host dependencies exactly as [pinned](DEPENDENCIES.md), then:

```sh
export KC_SDK_JAR=/path/to/pinned/keycard-sdk.jar
export BC_JAR=/path/to/pinned/bcprov-1.65.jar
./scripts/compile-host.sh
python3 scripts/verify-cap.py --cap build/original-m385.cap
```

## Source-to-CAP reconstruction

The full 15-class M3.85 source set has been recovered.
A clean rebuild using Temurin JDK 17.0.21.1+2 and the
Java Card 3.0.4 target reproduced all original native
class hashes and all ten canonical CAP components.

Set these environment variables to your independently
acquired, pinned dependencies:

- `JC_API_JAR`: Java Card 3.0.4 API JAR.
- `KC_MATH_JAR`: pinned Keycard math JAR.
- `KC_MATH_EXPORT_DIR`: root containing the pinned math CAP
  and export file.
- `JC_KIT`: Java Card `jc310b43_kit` directory.

From the reproduction kit directory, run:

```sh
python3 scripts/rebuild-card.py --api-jar "$JC_API_JAR" --math-jar "$KC_MATH_JAR" --math-export-dir "$KC_MATH_EXPORT_DIR" --jc-kit "$JC_KIT"
```

Expected results:

```text
NATIVE_CLASSES_IDENTICAL: PASS (15/15)
CAP_COMPONENTS_IDENTICAL: PASS (10/10)
```

The CAP archive hash need not match because ZIP metadata
can differ. Canonical component equality is checked
separately.

The local controlled rebuild passed. Independent clean-machine
dependency acquisition, portable encrypted simulator execution,
and physical signing on a second card remain unverified.

## 3. Card compatibility and safety gates

Use a disposable development card that you own, with documented JavaCard compatibility, PC/SC T=1, native ECC and RSA behavior needed by M3.85, enough free memory, and Keycard SCv2. Back up the registry and measure persistent/reset/deselect free memory with your **own** secure card manager. Record reader, ATR locally, card model, platform, manager version, CAP hash, registry, and memory in a private run record. Do not publish unique ATR/certificates. The original card's post-provisioning free memory was 60800 persistent, 274 reset, 2896 deselect bytes; these are observations, not guaranteed requirements for another card.

Every command below is gated by `HARDWARE_AUTHORIZATION` matching the exact operation. This variable is an operation selection, not a secret. The Java classes also require operation-specific tokens. No operation is invoked by the offline entry point. Use a private `RUN_DIR` for generated artifacts and logs. Do not pass PINs, PUKs, SCP keys, identity private keys, or management keys on a command line. PIN/PUK input is through a terminal console; the upstream SDK's PIN API accepts Java Strings, so the Java heap can transiently contain them. Restrict process and core-dump access accordingly.

```sh
export READER_NAME='your exact PC/SC reader name'
export RUN_DIR=/private/path/to/your/new-run
mkdir -m 700 "$RUN_DIR"
cp fixtures/message.bin "$RUN_DIR/message.bin"
cp -R fixtures/round-records "$RUN_DIR/round-records"
HARDWARE_AUTHORIZATION=preflight ./scripts/hardware.sh --operation preflight
HARDWARE_AUTHORIZATION=cap ./scripts/hardware.sh --operation cap
```

Preflight sends only SELECT to the allowlisted signer `F0424E3338324201`, Ident `…02`, Cash `…03`, NDEF `…04` instance AIDs. It reports status words; it does not check management registry or free memory. Do that with your card manager before installation. Reject a card with an existing wallet, existing unknown applications, insufficient memory, or a conflicting exact AID. Never delete a wallet or unknown package to free space. Preserve factory applets and shared dependencies.

## 4. Installation and provisioning

`HARDWARE_AUTHORIZATION=install ./scripts/hardware.sh --operation install` is intentionally a **non-executing gate** until a vetted card-specific installer is supplied. With your own card manager and its interactive credential mechanism, verify a private registry snapshot and memory, confirm package AID `F0424E3338324200` and instances `F0424E3338324201` and `F0424E3338324202` are unoccupied, verify CAP SHA-256, install only that package and create only those two instances. Preserve Cash `…03`, NDEF `…04`, and all factory/shared applets if already present. Stop if memory is insufficient; do not delete anything to make room. The original M3.86a.3 workflow first retired an older research package; that historical deletion is **not** a step for an external card. No particular GP key set or life-cycle state is assumed.

After exact-AID installation and an empty Ident SELECT response, the included identity tool creates a fresh disposable identity and CA and stores the private identity only on your card. It writes the **new public** CA and certificate into your private run directory. These artifacts are card-specific and should stay private.

```sh
HARDWARE_AUTHORIZATION=identity ./scripts/hardware.sh --operation identity
```

On a newly installed, uninitialized signer, the provisioning harness prompts interactively for a new main PIN, alternate PIN, and PUK. It initializes the wallet, invokes protected `BC` to generate a spending key on-card, reads public `B1`, and verifies persistence across reselect. It refuses an already initialized signer. Do not use this on a wallet you intend to keep.

```sh
HARDWARE_AUTHORIZATION=keygen ./scripts/hardware.sh --operation keygen
```

## 5. Complete signature and independent verification

The commands below use the macOS BSD `script` utility to
allocate a real terminal for Java's interactive PIN prompt.
This exact PTY workflow was validated on 2026-11-29.

Do not pipe the Java process directly to `tee` if that
prevents access to `System.console()`. On other operating
systems, use an equivalent platform-specific PTY capture
mechanism. That alternative has not been tested here.

Enter the PIN only at the harness prompt. Never supply
it through a command argument, environment variable or
redirected input file. Keep both terminal transcripts
private. Stop if the exit-marker check fails; do not
automatically retry the signing operation.

Choose a canonical 32-byte big-endian field message before signing. Use the supplied development message or replace `RUN_DIR/message.bin` with your own public test element `< Fr`. The harness verifies the selected Ident certificate against your fresh local public certificate, opens SCv2, prompts for the main PIN, reads public B1, then times B2 nonce commitment, BB approval, B9 challenge initialization, 372 B8 chunks, and 68 B7 rounds. It requires B7's duplicate final call to return `6985`, checks the public key again, and writes the fresh commitment and scalar to the private run directory. It never signs or broadcasts a transaction.

```sh
umask 077
/usr/bin/script -q "$RUN_DIR/sign.tty.log" /bin/bash -c 'export HARDWARE_AUTHORIZATION=sign; ./scripts/hardware.sh --operation sign; rc=$?; printf "\nSIGN_HARNESS_EXIT: %s\n" "$rc"; exit "$rc"' </dev/tty >/dev/tty
python3 -c 'from pathlib import Path; import sys,re; p=Path(sys.argv[1]); s=(p/"sign.tty.log").read_bytes().decode("utf-8",errors="replace"); s=re.sub(r"\x1b\[[0-?]*[ -/]*[@-~]","",s).replace("\r\n","\n").replace("\r","\n"); (p/"sign.log").write_text(s)' "$RUN_DIR"
grep -qx 'SIGN_HARNESS_EXIT: 0' "$RUN_DIR/sign.log"
python3 scripts/verify.py --result "$RUN_DIR" | tee "$RUN_DIR/verify.log"
# Save your card-manager memory snapshots as JSON with persistent_free, reset_free, deselect_free.
python3 scripts/benchmark.py "$RUN_DIR/sign.log" --verification-logs "$RUN_DIR/verify.log" --memory-before "$RUN_DIR/memory-before.json" --memory-after "$RUN_DIR/memory-after.json" --output "$RUN_DIR/timings.json"
```

The verifier parses each fresh 65-byte uncompressed card short-Weierstrass point, converts it to Edwards coordinates with the M3.85 birational map, checks the public inverse witness, canonical coordinates, BabyJubJub curve membership and prime subgroup, computes the 68-round dense Poseidon challenge from the supplied message and public authenticated records, then checks `[S]Base8 = R8 + [8c]A` and rejects a changed message. It does not hardcode an expected signature. `S` is a 32-byte big-endian scalar less than `l`. This M3.85 convention stores the signing scalar after three doublings while its public point is derived before them; **the factor 8 is essential**. Ed25519's curve, hash, scalar encoding, and verification equation are different. Pair each passing verifier result with its own log; the timing parser alone cannot establish cryptographic correctness.

For repeated runs, use a fresh run directory per attempt or archive and clear the previous commitment/signature before repeating. Each successful B2 produces a fresh nonce commitment. Pass all complete logs to `benchmark.py` to obtain min/max/median/mean for each phase. Compare with `expected/baseline.json`; correctness is required and speed is descriptive. Keep exact timing boundaries as documented in the [technical report](../../benchmarks/M3.86b-PHYSICAL-SIGNATURE.md): total is immediately before B2 to immediately after final B7; B9 includes witness construction; uploads and round timings bracket protected commands; reader setup, PIN, memory reads, duplicate-final test, and independent verification are outside total. Record memory before and after with your manager and status words in your private result. The harness does not currently automate card memory measurement.

## 6. Optional negative regression and cleanup

Only after a successful signature and explicit new authorization, run:

```sh
HARDWARE_AUTHORIZATION=negative ./scripts/hardware.sh --operation negative
```

The adapted M3.86c.1 harness corrupts one correction byte in rounds 0, 4, 67 (separate sessions), requires `6A80`, then checks three denied continuation commands per case at `6985`, fresh-session recovery, and unchanged public key. It does not establish side-channel or fault-injection resistance. Do not reuse the test's revoked sessions for signing.

`HARDWARE_AUTHORIZATION=cleanup ./scripts/hardware.sh --operation cleanup` is also a non-executing gate. If you explicitly decide to remove the disposable research package, your manager must first confirm that **only** the exact package and instances above are targeted, that no other wallet/app uses the package, and that factory/shared dependencies are preserved. Capture the before/after registry. No cleanup is automatic.
