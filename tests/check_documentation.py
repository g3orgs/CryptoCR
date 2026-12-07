"""Check language pairs, relative links and release versions in the maintained guides."""

import argparse
import json
import re
import subprocess
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
GUIDES = [
    ("README.md", "README.en.md"),
    ("android/README.md", "android/README.en.md"),
    ("Doku/Kryptografie.md", "Doku/Cryptography.en.md"),
]
LICENSE_GUIDES = ("Doku/Lizenzen.md", "Doku/Licenses.en.md")
PAIRS = GUIDES + [LICENSE_GUIDES, ("linux/README.md", "linux/README.en.md")] + [
    (f"{stem}.md", f"{stem}.en.md")
    for stem in (
        "KRYPTOFORMAT-v1", "KRYPTOFORMAT-v2", "QR-FORMAT-v1", "QR-FORMAT-v2",
        "FORMAT-ENTWURF", "DESIGN-ANDROID-ENTWURF", "DEMO-CQD1", "design/CryptoQR-Logo",
    )
]


def check(base):
    errors = []
    version = re.search(r"versionName '([^']+)'", (ROOT / "android/app/build.gradle").read_text())[1]
    changed = None
    if base:
        changes = subprocess.check_output(
            ["git", "diff", "--name-only", "-z", base, "--"], cwd=ROOT
        ).decode().split("\0")
        changed = set(changes)
    for pair in PAIRS:
        if changed is not None and len(changed.intersection(pair)) == 1:
            errors.append(f"Update both languages together: {pair}")
        for src, other in (pair, pair[::-1]):
            path = ROOT / src
            if not path.is_file():
                errors.append(f"Missing document: {src}")
                continue
            body = path.read_text()
            if f"]({Path(other).name})" not in body:
                errors.append(f"Missing language switch in {src}")
            if pair in GUIDES and version not in body:
                errors.append(f"Missing app version {version} in {src}")
            targets = re.findall(r'\]\(([^\s)]+)\)|<img\b[^>]*\bsrc="([^"]+)"', body)
            for link, image in targets:
                uri = urlsplit(link or image)
                if not uri.scheme and uri.path and not (path.parent / unquote(uri.path)).exists():
                    errors.append(f"Broken relative link in {src}: {uri.path}")
    license_dir = ROOT / "android/app/src/main/assets/licenses"
    if (license_dir / "Apache-2.0.txt").read_bytes() != (ROOT / "LICENSE").read_bytes():
        errors.append("The app and repository must show the same project license.")
    components = json.loads((license_dir / "index.json").read_text())
    for guide in LICENSE_GUIDES:
        path = ROOT / guide
        if not path.is_file():
            continue
        lines = path.read_text().splitlines()
        for item in components:
            row = f"| [{item['name']}]({item['source']}) | {item['version']} | {item['license']} |"
            match = next((line for line in lines if line.startswith(row)), "")
            if not match or any(f"/{name})" not in match for name in item["files"]):
                errors.append(f"Update {guide} for {item['name']} {item['version']}")
    return errors


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", help="Git revision used to check for one-sided edits")
    failures = check(parser.parse_args().base)
    if failures:
        raise SystemExit("\n".join(failures))
    print(f"{len(PAIRS)} German/English documentation pairs verified.")
