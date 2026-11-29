#!/usr/bin/env python3
"""Offline M3.86b public record and fresh-signature verifier. Standard library only."""
import argparse
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
P = int('30644e72e131a029b85045b68181585d2833e84879b9709143e1f593f0000001', 16)
L = 2736030358979909402780800718157159386076813972158567259200215660948447373041
BASE8 = (5299619240641551281634865583518297030282874472190772894086521144482721001553,
         16950150798460657717958625567821834550301663161624707787222815936182638968203)
ZERO = (0, 1)
ROOT_HASH = '4c565559a3d0eabd51c8223736152f94394c6df28225be50a8e1d255965381c7'


def digest(data):
    return hashlib.sha256(data).hexdigest()


def point(data):
    if len(data) != 65 or data[0] != 4:
        raise ValueError('expected 04 || 32-byte big-endian x || 32-byte big-endian y')
    xy = (int.from_bytes(data[1:33], 'big'), int.from_bytes(data[33:], 'big'))
    if not curve(xy) or xy == ZERO or mul(L, xy) != ZERO:
        raise ValueError('point is noncanonical, off curve, identity, or outside prime subgroup')
    return xy


def card_point(data):
    """Convert canonical uncompressed short-Weierstrass card point to Edwards."""
    if len(data) != 65 or data[0] != 4:
        raise ValueError('expected uncompressed card point')
    X, Y = int.from_bytes(data[1:33], 'big'), int.from_bytes(data[33:], 'big')
    if X >= P or not 0 < Y < P:
        raise ValueError('noncanonical card point')
    u = (X - 168698 * pow(3, -1, P)) % P
    if (u + 1) % P == 0:
        raise ValueError('conversion denominator zero')
    xy = (u * pow(Y, -1, P) % P, (u-1) * pow((u+1) % P, -1, P) % P)
    if not curve(xy) or xy == ZERO or mul(L, xy) != ZERO:
        raise ValueError('converted point outside BabyJubJub prime subgroup')
    return xy


def encode_card(xy):
    """Reference Edwards -> card Weierstrass conversion for public tests."""
    x, y = xy
    if not curve(xy) or x == 0 or (1-y) % P == 0:
        raise ValueError('point cannot be converted')
    u = (1+y) * pow((1-y) % P, -1, P) % P
    X = (u + 168698 * pow(3, -1, P)) % P
    Y = u * pow(x, -1, P) % P
    return b'\x04' + X.to_bytes(32, 'big') + Y.to_bytes(32, 'big')


def conversion_witness(card_nonce, card_public):
    """Recompute the public B9 inverse witness used by the original harness."""
    denominator = 1
    for data in (card_nonce, card_public):
        card_point(data)
        X, Y = int.from_bytes(data[1:33], 'big'), int.from_bytes(data[33:], 'big')
        u = (X - 168698 * pow(3, -1, P)) % P
        denominator = denominator * Y * (u+1) % P
    if denominator == 0:
        raise ValueError('zero witness denominator')
    inverse = pow(denominator, -1, P)
    assert denominator * inverse % P == 1
    return inverse


def encode(xy):
    return b'\x04' + xy[0].to_bytes(32, 'big') + xy[1].to_bytes(32, 'big')


def curve(xy):
    x, y = xy
    return 0 <= x < P and 0 <= y < P and (168700*x*x+y*y-1-168696*x*x*y*y) % P == 0


def add(a, b):
    x, y = a
    u, v = b
    t = 168696*x*u*y*v % P
    return ((x*v+y*u)*pow((1+t) % P, -1, P) % P,
            (y*v-168700*x*u)*pow((1-t) % P, -1, P) % P)


def mul(n, xy):
    acc = ZERO
    while n:
        if n & 1:
            acc = add(acc, xy)
        xy = add(xy, xy)
        n >>= 1
    return acc


def records():
    files = [ROOT/'fixtures/round-records'/f'{i:02d}.bin' for i in range(68)]
    data = [p.read_bytes() for p in files]
    expected = json.loads((ROOT/'fixtures/record-hashes.json').read_text())
    assert len(expected) == 68
    assert digest(data[0]) == ROOT_HASH
    assert sum(map(len, data)) == 71748
    assert sum((len(d)+199)//200 for d in data) == 372
    for i, d in enumerate(data):
        assert len(d) == (1761 if i < 4 or i >= 64 else 961), i
        assert d[0] == i, i
        assert digest(d) == expected[f'{i:02d}.bin'], i
        assert d[-32:] == (hashlib.sha256(data[i+1]).digest() if i < 67 else bytes(32)), i
    return data


def poseidon(rounds, r, a, message, checkpoints=False):
    if not (0 <= message < P):
        raise ValueError('message must be canonical BN254 scalar field element')
    state = [0, *r, *a, message]
    observed = []
    for i, record in enumerate(rounds):
        full = i < 4 or i >= 64
        constants = [int.from_bytes(record[1+j*32:33+j*32], 'big') for j in range(6)]
        coeff = [int.from_bytes(record[193+j*32:225+j*32], 'big') for j in range(36 if full else 11)]
        if any(x >= P for x in constants+coeff):
            raise ValueError(f'noncanonical coefficient at round {i}')
        state = [(x+c) % P for x, c in zip(state, constants)]
        for j in range(6 if full else 1):
            state[j] = pow(state[j], 5, P)
        if full:
            state = [sum(state[j]*coeff[6*k+j] for j in range(6)) % P for k in range(6)]
        else:
            first = sum(state[j]*coeff[j] for j in range(6)) % P
            state = [first]+[(state[j]+state[0]*coeff[5+j]) % P for j in range(1, 6)]
        if checkpoints:
            observed.append([str(x) for x in state])
    return (state[0], observed) if checkpoints else state[0]


def verify_signature(rounds, nonce, public, message, scalar):
    r, a = card_point(nonce), card_point(public)
    conversion_witness(nonce, public)
    if len(message) != 32 or len(scalar) != 32:
        raise ValueError('message and S must be 32 bytes')
    m, s = int.from_bytes(message, 'big'), int.from_bytes(scalar, 'big')
    if not 0 <= s < L:
        raise ValueError('noncanonical S')
    c = poseidon(rounds, r, a, m)
    valid = mul(s, BASE8) == add(r, mul((8*c) % L, a))
    wrong = poseidon(rounds, r, a, (m+1) % P)
    wrong_rejected = mul(s, BASE8) != add(r, mul((8*wrong) % L, a))
    return {'valid': valid, 'wrong_message_rejected': wrong_rejected, 'challenge': str(c)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--result', type=Path, help='directory with commitment.bin, railgun-public-key.bin, message.bin, signature-s.bin')
    args = parser.parse_args()
    rounds = records()
    print('PUBLIC_RECORDS: PASS (68, 71748 bytes, 372 uploads, rooted chain)')
    vector = json.loads((ROOT/'fixtures/reference-vector.json').read_text())
    r, a = point(bytes.fromhex(vector['R8_hex'])), point(bytes.fromhex(vector['A_hex']))
    challenge, states = poseidon(rounds, r, a, int(vector['message']), True)
    assert str(challenge) == vector['challenge']
    assert str(poseidon(rounds, (1,2), (3,4), 5)) == vector['circomlib_poseidon5']['expected']
    for i, expected in vector['checkpoints'].items():
        assert states[int(i)] == expected, i
    print('PUBLIC_REFERENCE: PASS (dense Poseidon and checkpoints)')
    if args.result:
        files = ['commitment.bin', 'railgun-public-key.bin', 'message.bin', 'signature-s.bin']
        d = [args.result.joinpath(f).read_bytes() for f in files]
        result = verify_signature(rounds, *d)
        assert result['valid'] and result['wrong_message_rejected']
        print('FRESH_SIGNATURE: PASS (curve, subgroup, Poseidon, equation, wrong message)')
        # No key, commitment, message, scalar, or challenge printed.


if __name__ == '__main__':
    main()
