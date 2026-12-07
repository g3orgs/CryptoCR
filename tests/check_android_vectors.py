"""Check the shared Java core against the fixed CQR1/CQR2 test vectors.

Usage: python3 tests/check_android_vectors.py /path/to/bcprov.jar /path/to/jdk
"""

import json
import subprocess
import sys
import tempfile
from pathlib import Path

root = Path(__file__).resolve().parents[1]
jar = Path(sys.argv[1])
jdk = Path(sys.argv[2])
sources = root / "core/src/main/java/org/cryptoqr/core"
checks = root / "core/src/check/java/org/cryptoqr/core"

with tempfile.TemporaryDirectory(prefix="cryptoqr-core-") as directory:
    out = Path(directory)
    subprocess.run([
        str(jdk / "bin/javac"), "-cp", str(jar), "-d", str(out),
        *(str(sources / (name + ".java")) for name in (
            "CqrArchive", "CqrFrames", "CqrCollector", "CompressionSizer", "PageEstimator",
            "PrintGrid",
        )),
        *(str(checks / (name + ".java")) for name in (
            "CqrArchiveVectorCheck", "CqrArchiveIntegrityCheck", "Cqr2ArchiveVectorCheck",
            "CqrFramesCheck", "PageEstimatorCheck",
        )),
    ], check=True)
    for case in json.loads((root / "vectors/cqr1-v1.json").read_text())["cases"]:
        subprocess.run([
            str(jdk / "bin/java"), "-Xmx256m", "-cp", f"{out}:{jar}",
            "org.cryptoqr.core.CqrArchiveVectorCheck",
            case["archive_hex"], case["test_password"], case["input_hex"],
            case["salt_hex"], case["nonce_hex"],
        ], check=True)
        print(case["name"], "OK")
    for case in json.loads((root / "vectors/cqr2-v1.json").read_text())["cases"]:
        subprocess.run([
            str(jdk / "bin/java"), "-Xmx256m", "-cp", f"{out}:{jar}",
            "org.cryptoqr.core.Cqr2ArchiveVectorCheck",
            case["archive_hex"], case["file_name"], case["input_hex"],
            case["test_password"], case["salt_hex"], case["nonce_hex"],
        ], check=True)
        print(case["name"], "OK")
    for check in ("CqrFramesCheck", "PageEstimatorCheck"):
        subprocess.run([
            str(jdk / "bin/java"), "-Xmx256m", "-cp", f"{out}:{jar}",
            "org.cryptoqr.core." + check,
        ], check=True)
