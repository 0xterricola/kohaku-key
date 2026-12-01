# Keycard Shell — RAILGUN Research Safety Review Guide

**Date:** November 30, 2026
**Scope:** Private experimental signing firmware
**Integration:** [Keycard Shell PR #240](https://github.com/keycard-tech/keycard-shell/pull/240)
**Status:** Ready for maintainer safety review; physical Shell validation pending.

## 1. Purpose and scope

This document is a companion to PR #240, intended to assist the
maintainer in reviewing changes to critical Shell execution paths
before authorizing an experimental firmware build.

It prioritizes device safety, ordinary Keycard isolation, authenticated
session transitions, firmware updater accessibility, and failure handling.

The experiment performs three RAILGUN-compatible signatures over a
fixed public test message. It is not a complete wallet integration,
transaction authorization system, production release, or merge request.

### Reviewed revisions

| Revision | Purpose |
|---|---|
| `f0f22a174e2d5a66d9dfde6b64e9ac013c979fd6` | Upstream integration baseline |
| `ae80e1b6bd95aacd0c9455ed02ca01195bd28ce1` | Independently reviewed implementation |
| `c2903c0300d22128d07f252a2c2fc5aa748c3370` | Current experimental build |

The final revision changes the research configuration default from
OFF to ON. The previously reviewed runtime implementation is unchanged.

## 2. Original safety concern

The maintainer identified a critical requirement: ordinary Keycards
must remain usable without entering experimental execution paths,
particularly to preserve firmware updater accessibility.

The initial source review confirmed that the original research runner
could change core readiness and tear down an ordinary wallet session
before establishing research eligibility.

Consequently, selecting the research action with an unrelated card
could disrupt ordinary operation, attempt research application
selection, request PIN input, or lead to shutdown.

USB exclusion was also evaluated too late in the transition.

These were confirmed source-level hazards. No physical bricking
incident was demonstrated.

The remediation reverses the authorization order:

**Establish eligibility before performing any disruptive operation.**

## 3. Reviewer navigation

All source links below refer to the final experimental revision.

| Component | Review focus |
|---|---|
| [keycard.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/keycard/keycard.c) | Ordinary wallet authentication and eligibility |
| [secure_channel.h](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/keycard/secure_channel.h) | Research eligibility state |
| [secure_channel.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/keycard/secure_channel.c) | Eligibility lifecycle and channel closure |
| [secure_channel_v2.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/keycard/secure_channel_v2.c) | Identity possession proof |
| [railgun_research_runner.inc](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/tasks/railgun_research_runner.inc) | Entry gate, transitions, cleanup and shutdown |
| [research_activation.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/keycard/research_local/research_activation.c) | Research authentication and PIN handling |
| [keycard_railgun_reference.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/keycard/keycard_railgun_reference.c) | Signing protocol and public-key binding |
| [railgun_reference_signer.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/crypto/railgun_reference/railgun_reference_signer.c) | Reference arithmetic and verification |
| [railgun_research_test.inc](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/tasks/railgun_research_test.inc) | Benchmark evidence serialization |
| [core_task.c](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/app/tasks/core_task.c) | Menu dispatch and ordinary operation |
| [CMakeLists.txt](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/CMakeLists.txt) | Experimental firmware configuration |

## 4. Ordinary-wallet authentication boundary

### Original risk

The initial research action did not require an authenticated,
hardware-specific ordinary wallet identity before transitioning.

Card presence, application version, and certificate bytes alone are
insufficient authorization for research execution.

### Remediation

Research eligibility is represented by a RAM-only flag associated
with the normal secure-channel state.

Eligibility requires:

- Successful SCv2 identity possession proof.
- Exact comparison with the externally pinned normal-wallet identity.
- Successful ordinary wallet PIN authentication.
- An already initialized wallet.

The eligibility flag is cleared during secure-channel initialization,
opening, closure, and ordinary wallet setup.

A newly initialized wallet does not automatically acquire eligibility.

Failed authentication must not leave reusable eligibility state.

### Existing development-card support

Shell already supports user-approved non-production cards through
its SCv2 certificate whitelist.

This mechanism is retained without changing CA trust policy.

Acceptance by the existing whitelist does not imply RAILGUN
eligibility. The research identity binding is a separate authorization
decision.

### Reviewer focus

Inspect the placement of eligibility assignment relative to successful
SCv2 establishment and ordinary PIN verification, and inspect every
channel lifecycle operation that invalidates the flag.

Relevant remediation commits: `5352823`, `44a2f8e`.

## 5. Research entry and transition ordering

### Original risk

Ordinary wallet state could be modified before determining whether
the current card was eligible for research.

The blocking confirmation UI also introduces an interval during which
card presence, USB availability, or session state can change.

### Remediation

The research runner evaluates the following predicate:

```c
static bool rg_wallet_eligible(void) {
  return g_core.ready &&
         g_core.keycard.ch.open &&
         g_core.keycard.ch.version == SC_V2 &&
         g_core.keycard.ch.rg_wallet_eligible &&
         g_core.keycard.sc.state == SC_READY &&
         rg_card_available();
}
```

The card availability helper requires physical card presence and
absence of a USB connection.

The predicate is checked twice:

1. Before presenting the research confirmation.
2. After confirmation, before changing ordinary wallet state.

The confirmation is cancellable.

The essential ordering is:

```text
Ordinary authenticated wallet
    |
    v
Research eligibility check
    |
    +-- Rejected --> Return to ordinary menu
    |
    v
Cancellable confirmation
    |
    v
Revalidate eligibility
    |
    +-- Rejected --> Return to ordinary menu
    |
    v
Set core readiness false
Close ordinary secure channel
Deactivate card
Initialize card context
Reactivate card
    |
    v
Separate research authentication
```

The ineligible path must not execute research APDUs, request the
research PIN, close the normal session, deactivate the card, or
invoke research shutdown.

Relevant remediation commit: `9a91144`.

### Residual uncertainty

These checks do not establish atomic physical card continuity across
transport deactivation and reactivation.

Card replacement and GPIO event timing require physical validation.
A replacement could receive an initial application-selection command
before research identity authentication rejects it.

The fresh research authentication boundary protects subsequent
credential collection and signing. It is not a proof that every
possible physical replacement race has been eliminated.

## 6. Research application authentication

### Original risk

Leaving an authenticated ordinary wallet session does not authenticate
a subsequently selected research application.

Requesting a research PIN before establishing the new identity would
risk sending credentials to an unexpected application.

### Remediation

The separate research activation path checks:

- Expected application identifiers.
- Exact pinned research identity certificate.
- Supported application version.
- Fresh SCv2 identity possession proof.
- Authenticated application status.
- Research initialization state.
- Authenticated PIN retry count.

Only after successful authentication is the research PIN callback
permitted.

The normal-wallet identity and research identity are independently
bound through two external hardware-specific headers.

No private spending scalar is requested by this interface.

Relevant remediation commit: `cd8e652`.

## 7. PIN retry protection

### Original risk

A fixed or unvalidated retry count could misrepresent the card's
remaining authentication attempts and permit unnecessary retry
consumption.

Malformed counters could also reach the signed UI parameter.

### Remediation

The authenticated remaining retry count must satisfy:

```text
2 <= remaining_retries <= 10
```

Counts below 2 are rejected to preserve the remaining retry budget.

Counts above 10, including unavailable counter values, are rejected
before PIN collection.

The PIN callback independently enforces the same bounds before
conversion to the existing signed UI parameter.

Card and USB availability are checked before and after PIN entry.

Each research activation permits at most one research PIN VERIFY
attempt. The PIN buffer is cleared following use or failure.

The current UI does not display the numerical retry count.

Relevant remediation commits: `e45d7c4`, `7638fb4`, `76c0b28`.

## 8. Signing execution boundary

The authenticated research session implements a hybrid
commitment-response protocol:

| Operation | Execution environment |
|---|---|
| Spending scalar storage | Keycard |
| Nonce generation and commitment | Keycard |
| Poseidon challenge computation | Shell |
| Signature response | Keycard |
| Final signature verification | Shell |

The experiment uses a fixed public test message and the expected
research spending public key.

Shell performs point, subgroup, and canonical scalar validation,
rejects duplicate nonce commitments within the benchmark, and
verifies signatures before successful export.

The current model trusts Shell to compute the challenge correctly.

Independent secure-element transaction authorization, side-channel
resistance, fault-injection resistance, and production key
management are not established by this experiment.

These limitations do not change the ordinary-wallet isolation
requirement.

## 9. Failure handling and terminal lifecycle

Once the ordinary wallet session has been intentionally closed,
the research runner does not attempt to resume it.

Following research execution:

1. Close the research secure channel.
2. Deactivate the smartcard transport.
3. Display successful evidence only if the benchmark succeeds.
4. Otherwise display failure evidence without a successful signature.
5. Clear signature buffers.
6. Enter controlled shutdown.

A transport activation failure can proceed directly to shutdown.

Shutdown is a deliberate simplification for this experimental version.
It avoids implementing and validating an additional transition from
research execution back into ordinary wallet operation.

An ineligible wallet or cancelled pre-transition confirmation does
not reach this research shutdown path.

The terminal power behavior remains subject to physical testing.

## 10. Firmware updater and recovery

### Original risk

Disrupting ordinary wallet state could interfere with menu operation
and USB command processing, potentially preventing access to the
firmware updater.

### Remediation

The research entry rejects USB-connected and ineligible sessions
before changing core readiness.

Rejected research execution leaves the existing ordinary wallet
session intact.

The existing firmware update menu dispatch is preserved:

```c
case MENU_UPDATE:
  device_update_sw();
  break;
```

Existing USB command dispatch is also retained.

The research remediation does not attempt to replace the bootloader,
firmware updater, CA trust policy, or smartcard drivers.

The safety argument is preservation of ordinary control flow,
not introduction of an alternative recovery mechanism.

### Required physical confirmation

Verify ordinary operation and updater accessibility before and after
rejected research selection, and following controlled shutdown and
restart of the experimental firmware.

No claim of physical updater recovery is made from host tests alone.

## 11. Build configuration

This branch is exclusively intended for experimental firmware
distribution to the researcher.

`RAILGUN_RESEARCH_TEST` defaults to `ON`.

Both hardware-specific binding headers are required:

- `research_normal_identity.h`
- `research_hybrid_binding.h`

Missing headers cause configuration failure.

The bindings are supplied privately outside the repository.

Ordinary firmware regression configurations can explicitly set:

```text
-DRAILGUN_RESEARCH_TEST=OFF
```

Build-time exclusion and runtime eligibility are distinct mechanisms.

Enabling research does not authorize unrelated cards to execute it.

The Bitcoin-only firmware does not expose the research entry.

Firmware signing remains under the maintainer's established procedure.

Relevant final configuration commit: `c2903c0`.

## 12. Validation evidence

### Focused host regression suites

Reported independent scratch validation at `ae80e1b`:

| Suite | ASan/UBSan | No sanitizers |
|---|---:|---:|
| Research eligibility | 28/28 | 28/28 |
| Research authentication | 28/28 | 28/28 |
| Research transitions | 1/1 | 1/1 |
| Ordinary Keycard activation | 22/22 | 22/22 |
| SCv2 and cryptographic verification | 30/30 | 30/30 |
| Total | 109/109 | 109/109 |

No sanitizer findings were reported in these focused suites.

The single transition test contains 139 internal scenarios:

| Scenario | Result |
|---|---:|
| Ineligible state combinations | 127/127 |
| Confirmation revalidation | 4/4 |
| Activation failures | 2/2 |
| Research failure cleanup | 5/5 |
| Successful transition | 1/1 |

These are host-side modeled execution scenarios, not 139 physical
hardware tests.

Relevant test sources:

- [Research transition tests](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/tests/test_railgun_transition.c)
- [Research authentication tests](https://github.com/0xterricola/keycard-shell/blob/c2903c0300d22128d07f252a2c2fc5aa748c3370/tests/test_railgun_authentication.c)

Earlier broader host testing reported four baseline failing suites
with matching failures before and after the integration.

Official CI remains pending.

### Firmware compilation

At the reviewed implementation revision:

- Standard, test and Bitcoin-only unsigned ARM builds passed.
- Research-enabled unsigned ARM compilation passed.
- Ordinary firmware binary parity and research symbol isolation
  were verified.

At the final experimental revision, compilation and linking with
actual hardware bindings passed without explicitly enabling research.

Explicit research-disabled configuration also passed at the final
revision. A fresh disabled compilation was not repeated after the
one-line default change.

No firmware was signed or flashed during these checks.

## 13. Firmware resource and stack considerations

Actual-binding ARM compilation reported:

| Resource | Measurement |
|---|---:|
| Text | 329,246 bytes |
| Initialized data | 64 bytes |
| BSS | 642,756 bytes |
| Static data and BSS | 642,820 bytes |
| Total SRAM | 655,360 bytes |
| Application flash capacity | 622,592 bytes |

The preceding actual-binding ELF reports a flash load footprint of
329,320 bytes, approximately 52.9% of application flash.

The final experimental build reports identical text, data and BSS
sizes.

Final unsigned ELF SHA-256:

```text
4cb9e55f26cb1f32252708829a8485c4f031b504b6c5428190c99fbb784a2f38
```

The static SRAM footprint is approximately 98.1% of total SRAM.
This includes existing static allocations and is not a measurement
of runtime stack utilization.

Previous independent static analysis estimated a conservative
research-path stack consumption of 3,232 bytes against an 8,192-byte
core stack allocation.

The equivalent-build nested stack comparison with actual bindings
has not been finalized. The estimate must not be interpreted as a
formal worst-case bound.

A pre-existing recursive path in `core_wait_event()` was identified
during stack analysis. It was communicated to and acknowledged by
the maintainer. The research-path estimate excludes this recursion.

Runtime stack behavior, resource stability and recovery remain
physical validation concerns.

## 14. Maintainer review checklist

Recommended review priorities:

- [ ] Eligibility is assigned only after authenticated ordinary
      wallet setup and exact identity comparison.
- [ ] Channel invalidation clears research eligibility.
- [ ] Rejected research selection has no disruptive side effects.
- [ ] Confirmation is followed by eligibility revalidation.
- [ ] Research identity authentication precedes PIN collection.
- [ ] Retry bounds and single-attempt policy are enforced.
- [ ] Failure paths do not export successful signatures.
- [ ] Research session cleanup and shutdown are appropriate.
- [ ] Ordinary updater and USB dispatch remain accessible.
- [ ] Firmware memory consumption is acceptable for this experiment.
- [ ] Physical recovery procedure is available before testing.

## 15. Physical validation objectives

After maintainer safety review and receipt of an authorized build:

1. Confirm ordinary wallet operation using an unrelated Keycard.
2. Confirm research rejection without ordinary session teardown.
3. Verify firmware updater accessibility.
4. Exercise cancellation and physical card-removal boundaries.
5. Authenticate the dedicated research card.
6. Execute the three-signature benchmark.
7. Capture and independently verify QR evidence.
8. Measure authentication, signing and verification latency.
9. Verify controlled shutdown, restart and recovery.
10. Evaluate runtime stack behavior.

These are outstanding validation objectives, not completed results.

## 16. Assessment

The principal source-level defect identified after the maintainer's
warning has been addressed by fail-closed eligibility checks before
ordinary wallet teardown.

Research applet authentication, PIN retry protection, explicit
session separation and controlled termination provide additional
defensive boundaries.

Focused regression testing and actual-binding ARM compilation
support proceeding to maintainer safety review.

They do not establish that the firmware cannot brick the device,
that every physical replacement race is excluded, or that firmware
recovery is guaranteed.

**Current milestone: READY_FOR_MAINTAINER_REVIEW.**

The requested deliverable is an authorized private experimental
firmware build, followed by physical signing and safety validation.

## 17. AI authorship and evidence provenance

This reviewer companion was authored with OpenAI ChatGPT,
model **GPT-6.2**, at the request of the independent researcher.

The reasoning workflow was a multi-stage technical synthesis of:

- The maintainer's original safety concern.
- Initial source-review findings.
- Subsequent remediation commits.
- Recorded source inspections.
- Independent engineering and security review reports.
- Host regression logs.
- Actual-binding ARM compilation results.
- The current PR description and experimental build configuration.

The exact selectable reasoning-effort setting was not available
to the model and is therefore not asserted.

This document is AI-generated review assistance, not a new
independent security audit. No new tests, physical operations,
or source-level verification beyond the supplied evidence were
performed in preparing this companion.

The maintainer should verify the implementation against the
revision-pinned source and applicable test evidence.
