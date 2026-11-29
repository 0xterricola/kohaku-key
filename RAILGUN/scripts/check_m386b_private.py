#!/usr/bin/env python3
"""Offline private-archive verifier for M3.86b; emits no identity or signature data.

Requires the original research workspace. It performs no card, wallet, or network I/O.
The public repository intentionally lacks the original message, points, signature,
and round records, so this cannot validate the original signature by itself.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

FIELD = int("30644e72e131a029b85045b68181585d2833e84879b9709143e1f593f0000001", 16)
ORDER = 2736030358979909402780800718157159386076813972158567259200215660948447373041
BASE8 = (
    5299619240641551281634865583518297030282874472190772894086521144482721001553,
    16950150798460657717958625567821834550301663161624707787222815936182638968203,
)
MANIFEST_SHA256 = "801acad737eddd1b58ae005f907d028051ab88897d5fc638ac311844cdcdb5ba"
LOG_SHA256 = "4109a0f090d5aef1e0a89712b3d374b507960e8e408cf66dfc194e54912cd1d1"
HARNESS_SHA256 = "bb4808f69384181d64b08298e488576c8e0ba542f61cbd02db076ba8d28b4637"
CAP_SHA256 = "883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a"
IDENTITY = (0, 1)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def on_curve(point):
    x, y = point
    return 0 <= x < FIELD and 0 <= y < FIELD and (168700*x*x + y*y - 1 - 168696*x*x*y*y) % FIELD == 0


def add(left, right):
    x, y = left
    u, v = right
    t = 168696*x*u*y*v % FIELD
    return ((x*v + y*u) * pow((1+t) % FIELD, -1, FIELD) % FIELD,
            (y*v - 168700*x*u) * pow((1-t) % FIELD, -1, FIELD) % FIELD)


def multiply(scalar, point):
    result = IDENTITY
    while scalar:
        if scalar & 1:
            result = add(result, point)
        point = add(point, point)
        scalar >>= 1
    return result


def dense_poseidon(records, nonce_point, public_point, message):
    state = [0, *nonce_point, *public_point, message]
    for round_index, record in enumerate(records):
        full = round_index < 4 or round_index >= 64
        constants = [int.from_bytes(record[1+i*32:33+i*32], "big") for i in range(6)]
        state = [(x+c) % FIELD for x, c in zip(state, constants)]
        for i in range(6 if full else 1):
            state[i] = pow(state[i], 5, FIELD)
        width = 36 if full else 11
        coefficients = [int.from_bytes(record[193+i*32:225+i*32], "big") for i in range(width)]
        if full:
            state = [sum(state[j] * coefficients[i*6+j] for j in range(6)) % FIELD for i in range(6)]
        else:
            state = [sum(state[j] * coefficients[j] for j in range(6)) % FIELD] + [
                (state[i] + state[0] * coefficients[5+i]) % FIELD for i in range(1, 6)
            ]
    return state[0]


def verify(research):
    base = research / "m386b-batched-signature-zoi_fqdb"
    if sha((base / "physical-signature.json").read_bytes()) != MANIFEST_SHA256:
        return False
    if sha((base / "physical-signature.log").read_bytes()) != LOG_SHA256:
        return False
    if sha((base / "host/PhysicalStreamingSignature.java").read_bytes()) != HARNESS_SHA256:
        return False
    cap = research / "m385b1-authenticated-batched-bfr93x01/output/im/status/keycard/javacard/keycard.cap"
    if sha(cap.read_bytes()) != CAP_SHA256:
        return False
    manifest = json.loads((base / "physical-signature.json").read_text(encoding="utf-8"))
    records = [(base / "round-records" / f"{i:02d}.bin").read_bytes() for i in range(68)]
    if [len(record) for record in records] != [1761 if i < 4 or i >= 64 else 961 for i in range(68)]:
        return False
    if sha(records[0]) != manifest["record_root_sha256"]:
        return False
    if any(records[i][0] != i or records[i][-32:] != hashlib.sha256(records[i+1]).digest() for i in range(67)):
        return False
    if records[-1][0] != 67 or records[-1][-32:] != bytes(32):
        return False
    nonce = tuple(map(int, manifest["signature"]["R8"]))
    public = (int(manifest["public_key_edwards"]["x"]), int(manifest["public_key_edwards"]["y"]))
    scalar = int(manifest["signature"]["S"])
    message = int(manifest["message"], 0) if manifest["message"].startswith("0x") else int(manifest["message"])
    if not on_curve(BASE8) or multiply(ORDER, BASE8) != IDENTITY:
        return False
    if not all(on_curve(point) and point != IDENTITY and multiply(ORDER, point) == IDENTITY for point in (nonce, public)):
        return False
    if not (0 <= scalar < ORDER and 0 <= message < FIELD - 1):
        return False
    challenge = dense_poseidon(records, nonce, public, message)
    altered_challenge = dense_poseidon(records, nonce, public, message + 1)
    left = multiply(scalar, BASE8)
    return (challenge == int(manifest["challenge_hex"], 16)
            and left == add(nonce, multiply(8 * challenge % ORDER, public))
            and left != add(nonce, multiply(8 * altered_challenge % ORDER, public)))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--research", type=Path, required=True)
    args = parser.parse_args()
    try:
        passed = verify(args.research)
    except Exception:
        passed = False
    print("M386B_PRIVATE_CRYPTO_CHECK:", "PASS" if passed else "FAIL")
    sys.exit(not passed)
