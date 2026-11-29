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

class EvidenceTests(unittest.TestCase):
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

if __name__ == "__main__":
    unittest.main()
