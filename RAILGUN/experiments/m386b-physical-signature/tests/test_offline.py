"""Safe offline checks; no card, APDU, network, or secret data."""
import importlib.util
import unittest
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[1]/'scripts/verify.py'
spec = importlib.util.spec_from_file_location('m386b_verifier', SOURCE)
v = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v)

class OfflineChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.rounds = v.records()

    def test_reference_and_external_poseidon_anchor(self):
        import json
        fixture = json.loads((SOURCE.parents[1]/'fixtures/reference-vector.json').read_text())
        r = v.point(bytes.fromhex(fixture['R8_hex']))
        a = v.point(bytes.fromhex(fixture['A_hex']))
        actual, states = v.poseidon(self.rounds, r, a, 42, True)
        self.assertEqual(str(actual), fixture['challenge'])
        for i, expected in fixture['checkpoints'].items():
            self.assertEqual(states[int(i)], expected)
        self.assertEqual(str(v.poseidon(self.rounds, (1,2), (3,4), 5)),
                         fixture['circomlib_poseidon5']['expected'])

    def test_fresh_signature_and_wrong_message(self):
        r = v.mul(3, v.BASE8)
        a = v.mul(2, v.BASE8)
        m = (42).to_bytes(32, 'big')
        c = v.poseidon(self.rounds, r, a, 42)
        s = ((3+16*c) % v.L).to_bytes(32, 'big')
        result = v.verify_signature(self.rounds, v.encode_card(r), v.encode_card(a), m, s)
        self.assertTrue(result['valid'])
        self.assertTrue(result['wrong_message_rejected'])
        self.assertFalse(v.verify_signature(self.rounds, v.encode_card(r), v.encode_card(a),
                                            (43).to_bytes(32, 'big'), s)['valid'])

    def test_point_encoding_and_subgroup(self):
        self.assertEqual(v.point(v.encode(v.BASE8)), v.BASE8)
        self.assertEqual(v.card_point(v.encode_card(v.BASE8)), v.BASE8)
        self.assertTrue(0 < v.conversion_witness(v.encode_card(v.BASE8), v.encode_card(v.mul(2,v.BASE8))) < v.P)
        with self.assertRaises(ValueError):
            v.point(v.encode((0, 1)))
        with self.assertRaises(ValueError):
            v.point(b'\x04'+v.P.to_bytes(32, 'big')+bytes(32))

    def test_record_mutation_breaks_chain(self):
        import hashlib
        first = bytearray(self.rounds[0])
        first[-33] ^= 1
        self.assertNotEqual(hashlib.sha256(first).hexdigest(), v.ROOT_HASH)
        self.assertEqual(self.rounds[-1][-32:], bytes(32))

if __name__ == '__main__':
    unittest.main()
