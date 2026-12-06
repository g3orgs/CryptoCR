"""Check Android CQR1/CQR2 Java core against the fixed Python-format test vectors.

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

with tempfile.TemporaryDirectory(prefix="cryptoqr-cqr1-") as directory:
    out = Path(directory)
    subprocess.run([
        str(jdk / "bin/javac"), "-cp", str(jar), "-d", str(out),
        str(root / "android/app/src/main/java/org/cryptoqr/android/CqrArchive.java"),
        str(root / "android/app/src/test/java/org/cryptoqr/android/CqrArchiveVectorCheck.java"),
        str(root / "android/app/src/test/java/org/cryptoqr/android/CqrArchiveIntegrityCheck.java"),
        str(root / "android/app/src/test/java/org/cryptoqr/android/Cqr2ArchiveVectorCheck.java"),
    ], check=True)
    for case in json.loads((root / "vectors/cqr1-v1.json").read_text())["cases"]:
        subprocess.run([
            str(jdk / "bin/java"), "-Xmx256m", "-cp", f"{out}:{jar}",
            "org.cryptoqr.android.CqrArchiveVectorCheck",
            case["archive_hex"], case["test_password"], case["input_hex"],
            case["salt_hex"], case["nonce_hex"],
        ], check=True)
        print(case["name"], "OK")
    for case in json.loads((root / "vectors/cqr2-v1.json").read_text())["cases"]:
        subprocess.run([
            str(jdk / "bin/java"), "-Xmx256m", "-cp", f"{out}:{jar}",
            "org.cryptoqr.android.Cqr2ArchiveVectorCheck",
            case["archive_hex"], case["file_name"], case["input_hex"],
            case["test_password"], case["salt_hex"], case["nonce_hex"],
        ], check=True)
        print(case["name"], "OK")
