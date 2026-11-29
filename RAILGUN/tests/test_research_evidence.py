"""Offline status and public evidence regression tests."""
import importlib.util
import unittest
from pathlib import Path

PATH = Path(__file__).resolve().parents[1] / "scripts/check_research_evidence.py"
SPEC = importlib.util.spec_from_file_location("check_research_evidence", PATH)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)
ARCHIVE_SPEC = importlib.util.spec_from_file_location("archive_research", PATH.with_name("archive_research.py"))
ARCHIVE = importlib.util.module_from_spec(ARCHIVE_SPEC)
ARCHIVE_SPEC.loader.exec_module(ARCHIVE)
PRIVATE_SPEC = importlib.util.spec_from_file_location("check_m386b_private", PATH.with_name("check_m386b_private.py"))
PRIVATE = importlib.util.module_from_spec(PRIVATE_SPEC)
PRIVATE_SPEC.loader.exec_module(PRIVATE)

class EvidenceTests(unittest.TestCase):
    def test_m386b_verifier_public_curve_conventions(self):
        self.assertTrue(PRIVATE.on_curve(PRIVATE.BASE8))
        self.assertEqual(PRIVATE.multiply(PRIVATE.ORDER, PRIVATE.BASE8), PRIVATE.IDENTITY)
        self.assertEqual(PRIVATE.add(PRIVATE.BASE8, PRIVATE.multiply(PRIVATE.ORDER - 1, PRIVATE.BASE8)), PRIVATE.IDENTITY)

    def test_archive_and_status(self):
        self.assertEqual(MODULE.verify(), [])

    def test_rejects_tampered_artifact(self):
        import tempfile
        import shutil
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / "RAILGUN"
            shutil.copytree(MODULE.RAILGUN, root)
            artifact = root / "evidence/m386b.json"
            artifact.write_bytes(artifact.read_bytes() + b" ")
            self.assertTrue(any("m386b: public SHA-256 mismatch" in e for e in MODULE.verify(root)))

    def test_reports_missing_artifact(self):
        import tempfile
        import shutil
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / "RAILGUN"
            shutil.copytree(MODULE.RAILGUN, root)
            (root / "evidence/m387g-samples.json").unlink()
            self.assertTrue(any("m387g-samples: missing public artifact" in e for e in MODULE.verify(root)))

    def test_rejects_false_deployment_status(self):
        import json
        import tempfile
        import shutil
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / "RAILGUN"
            shutil.copytree(MODULE.RAILGUN, root)
            path = root / "research-status.json"
            status = json.loads(path.read_text())
            status["compact_corrections"] = "deployed"
            path.write_text(json.dumps(status))
            self.assertTrue(any("deployment/security status drift" in e for e in MODULE.verify(root)))

    def test_archive_refuses_changed_historical_artifact(self):
        import json
        import tempfile
        with tempfile.TemporaryDirectory() as temporary:
            out = Path(temporary)
            artifact = out / "example.json"
            artifact.write_bytes(b"original")
            entry = {"source_file": "source.json", "source_sha256": "a" * 64,
                     "public_file": artifact.name, "public_sha256": "b" * 64}
            index = {"artifacts": {"example": entry}}
            (out / "index.json").write_text(json.dumps(index))
            with self.assertRaisesRegex(ValueError, "historical evidence conflict"):
                ARCHIVE.protect_history(out, {artifact: b"replacement"}, index)
            self.assertEqual(artifact.read_bytes(), b"original")

    def test_archive_refuses_changed_historical_index(self):
        import json
        import tempfile
        with tempfile.TemporaryDirectory() as temporary:
            out = Path(temporary)
            old = {"artifacts": {"example": {"source_sha256": "a" * 64}}}
            (out / "index.json").write_text(json.dumps(old))
            new = {"artifacts": {"example": {"source_sha256": "b" * 64}}}
            with self.assertRaisesRegex(ValueError, "historical evidence conflict"):
                ARCHIVE.protect_history(out, {}, new)

    def test_m386b_round_table_detects_missing_and_reordered_rounds(self):
        import json
        import shutil
        import tempfile
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / "RAILGUN"
            shutil.copytree(MODULE.RAILGUN, root)
            csv_path = root / "evidence/m386b-round-timings.csv"
            lines = csv_path.read_text().splitlines()
            lines[2], lines[3] = lines[3], lines[2]
            csv_path.write_text("\n".join(lines) + "\n")
            status = json.loads((root / "research-status.json").read_text())
            index = json.loads((root / "evidence/index.json").read_text())
            self.assertTrue(any("round count/order/uniqueness" in e for e in MODULE.check_m386b_detail(root, status, index["artifacts"])))

    def test_m386b_round_table_detects_timing_and_transport_drift(self):
        import json
        import shutil
        import tempfile
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / "RAILGUN"
            shutil.copytree(MODULE.RAILGUN, root)
            csv_path = root / "evidence/m386b-round-timings.csv"
            data = csv_path.read_text().replace("0,full,8006.41,,1761,9", "0,full,8007.41,,1761,8")
            csv_path.write_text(data)
            status = json.loads((root / "research-status.json").read_text())
            index = json.loads((root / "evidence/index.json").read_text())
            errors = MODULE.check_m386b_detail(root, status, index["artifacts"])
            self.assertTrue(any("round structure drift" in e for e in errors))
            self.assertTrue(any("aggregate timing/transport drift" in e for e in errors))

    def test_m386b_report_link_and_source_digest_binding(self):
        import json
        import shutil
        import tempfile
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / "RAILGUN"
            shutil.copytree(MODULE.RAILGUN, root)
            status = json.loads((root / "research-status.json").read_text())
            index = json.loads((root / "evidence/index.json").read_text())
            index["artifacts"]["m386b-physical-log"]["source_sha256"] = "0" * 64
            (root / "README.md").write_text("broken")
            errors = MODULE.check_m386b_detail(root, status, index["artifacts"])
            self.assertTrue(any("source/derivative digest binding" in e for e in errors))
            self.assertTrue(any("report link missing" in e for e in errors))

if __name__ == "__main__":
    unittest.main()
