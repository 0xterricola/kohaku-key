#!/usr/bin/env python3
"""Offline M3.85 source reconstruction; never opens a reader or card channel."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SOURCES = ROOT / "card/source"
INVENTORY = json.loads((ROOT / "card/recovery-inventory.json").read_text())
COMPONENTS = json.loads((ROOT / "expected/cap-components.json").read_text())


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require_hash(path, expected):
    if not path.is_file() or digest(path) != expected:
        raise SystemExit(f"missing or wrong pinned dependency: {path.name}")


def run(command):
    process = subprocess.run(command, text=True, capture_output=True)
    if process.returncode:
        # The caller may have a private dependency path. Do not print command lines.
        print(process.stdout[-3000:], file=sys.stderr)
        print(process.stderr[-3000:], file=sys.stderr)
        raise SystemExit(process.returncode)


def aid(suffix):
    return ":".join(f"0x{byte:02x}" for byte in bytes.fromhex("F0424E33383242" + suffix))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--api-jar", type=Path, required=True)
    parser.add_argument("--math-jar", type=Path, required=True)
    parser.add_argument("--math-export-dir", type=Path, required=True)
    parser.add_argument("--jc-kit", type=Path, required=True)
    args = parser.parse_args()

    if "17." not in subprocess.check_output(["javac", "-version"], stderr=subprocess.STDOUT, text=True):
        raise SystemExit("JDK 17 javac required")
    require_hash(args.math_jar, "ca36e1efe9f99fbf9f4bf28ded50333ccb66abad353ea5f4c17e6d1f620f7760")
    require_hash(args.math_export_dir / "im/status/keycard/math/javacard/math.cap", "3a331eb96a6f4b58432a9f155d16c49df3049b4942eebafccb45c82644d3ac28")
    require_hash(args.math_export_dir / "im/status/keycard/math/javacard/math.exp", "b75f7cddfd80a6e09af8b1fc5bc409592864d932a5c0d02f1caaa58fe5168aba")
    require_hash(args.jc_kit / "lib/tools.jar", "7a3c27f3c0856f73fb7eb10a8f918e4db6e82e593c50e097866c3bcd74b3717f")
    require_hash(args.api_jar, INVENTORY["api_jar_sha256"])

    for row in INVENTORY["classes"]:
        require_hash(SOURCES / (row["class"] + ".java"), row["source_sha256"])

    base = ROOT / "build/generated"
    base.mkdir(parents=True, exist_ok=True)
    build = Path(tempfile.mkdtemp(prefix="m385-", dir=base))
    classes = build / "classes"
    classes.mkdir()
    java = sorted(SOURCES.glob("*.java"))
    cp = os.pathsep.join([str(args.api_jar), str(args.math_jar), str(classes)])
    run(["javac", "-nowarn", "--release", "7", "-cp", cp, "-d", str(classes), *map(str, java)])
    overlays = ["Bn254UnifiedMath", "RailgunSigningEngine", "StreamingPoseidonCore", "RailgunEC", "RailgunBjjSigner"]
    run(["javac", "-nowarn", "-g:none", "--release", "7", "-cp", cp, "-d", str(classes), *[str(SOURCES / (name + ".java")) for name in overlays]])

    matches = 0
    for row in INVENTORY["classes"]:
        name = row["class"]
        actual = digest(classes / "im/status/keycard" / (name + ".class"))
        if actual != row["original_class_sha256"]:
            raise SystemExit(f"class mismatch: {name}: {actual}")
        matches += 1
    print(f"NATIVE_CLASSES_IDENTICAL: PASS ({matches}/15)")

    jars = sorted((args.jc_kit / "lib").glob("*.jar"))
    if not jars:
        raise SystemExit("converter jars missing")
    out = build / "converter"
    out.mkdir()
    command = ["java", "-Dstdout.encoding=UTF-8", f"-Djc.home={args.jc_kit}", "-cp", os.pathsep.join(map(str, jars)),
               "com.sun.javacard.converter.Main", "-target", "3.0.4", "-classdir", str(classes),
               "-exportpath", str(args.math_export_dir), "-d", str(out), "-out", "CAP", "EXP"]
    for suffix, name in [("01", "KeycardApplet"), ("02", "IdentApplet"), ("03", "CashApplet"), ("04", "NDEFApplet")]:
        command.extend(["-applet", aid(suffix), name])
    command.extend(["im.status.keycard", aid("00"), "1.0"])
    run(command)
    cap = out / "im/status/keycard/javacard/keycard.cap"
    with zipfile.ZipFile(cap) as archive:
        observed = {name: hashlib.sha256(archive.read(name)).hexdigest()
                    for name in archive.namelist() if not name.endswith("/")}
    canonical = {name: sha for name, sha in COMPONENTS.items() if name.endswith(".cap")}
    if any(observed.get(name) != sha for name, sha in canonical.items()):
        raise SystemExit("CAP component mismatch")
    print(f"CAP_COMPONENTS_IDENTICAL: PASS ({len(canonical)}/{len(canonical)})")
    print("CAP_ARCHIVE_SHA256:", digest(cap))
    print("CAP_ARCHIVE_IDENTICAL:", "PASS" if digest(cap) == "883c20ecc9b2408d0c4539b2ac6c48b5ad8c30e248e3923cb149677ff313805a" else "DIFFERENT (converter timestamps)")
    print("BUILD_OUTPUT:", cap.relative_to(ROOT))


if __name__ == "__main__":
    main()
