"""Independent Python CQR2 vectors. Fixed randomness is for tests only."""

import json
import struct
import sys
import unicodedata
import zlib
from pathlib import Path

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.argon2 import Argon2id


ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "vectors/cqr2-v1.json"
CASES = [
    dict(name="unicode_text", file_name="Zugänge 🔑.txt",
         data="Dienst;Benutzer;Kennwort\nBüro;jörg;pässwörd\n".encode(),
         password="Cafe\u0301 Test 🔒",
         salt=bytes.fromhex("606162636465666768696a6b6c6d6e6f"),
         nonce=bytes.fromhex("707172737475767778797a7b")),
    dict(name="binary", file_name="notfall-backup.bin",
         data=bytes.fromhex("00ff808100") + bytes(range(256)),
         password="CQR2 BINARY TEST ONLY",
         salt=bytes.fromhex("808182838485868788898a8b8c8d8e8f"),
         nonce=bytes.fromhex("909192939495969798999a9b")),
    dict(name="pasted_text", file_name="",
         data="Grüße 🔒\r\nCafe\u0301\n".encode(), password="CQR2 TEXT TEST ONLY",
         salt=bytes.fromhex("a0a1a2a3a4a5a6a7a8a9aaabacadaeaf"),
         nonce=bytes.fromhex("b0b1b2b3b4b5b6b7b8b9babb")),
]


def key(password, salt):
    normalized = unicodedata.normalize("NFC", password).encode("utf-8")
    return Argon2id(salt=salt, length=32, iterations=3, lanes=4,
                    memory_cost=65536).derive(normalized)


def encode(case):
    name = case["file_name"].encode("utf-8")
    assert len(name) <= 255
    if not name:
        case["data"].decode("utf-8", errors="strict")
    compressed = zlib.compress(case["data"])
    clear = struct.pack(">QH", len(case["data"]), len(name)) + name + compressed
    header = (b"CQR2" + bytes((2, 1, 1, 1)) + struct.pack(">III", 65536, 3, 4)
              + case["salt"] + case["nonce"])
    assert len(header) == 48
    archive = header + AESGCM(key(case["password"], case["salt"])).encrypt(
        case["nonce"], clear, header)
    return dict(name=case["name"], file_name=case["file_name"],
                input_hex=case["data"].hex(), test_password=case["password"],
                salt_hex=case["salt"].hex(), nonce_hex=case["nonce"].hex(),
                archive_hex=archive.hex(), archive_length=len(archive))


def decode(archive, password):
    header = archive[:48]
    assert header[:8] == b"CQR2\x02\x01\x01\x01"
    assert struct.unpack(">III", header[8:20]) == (65536, 3, 4)
    clear = AESGCM(key(password, header[20:36])).decrypt(
        header[36:48], archive[48:], header)
    source_length, name_length = struct.unpack(">QH", clear[:10])
    assert name_length <= 255
    file_name = clear[10:10 + name_length].decode("utf-8", errors="strict")
    inflater = zlib.decompressobj()
    data = inflater.decompress(clear[10 + name_length:]) + inflater.flush()
    assert inflater.eof and not inflater.unused_data and not inflater.unconsumed_tail
    assert len(data) == source_length
    if not file_name:
        data.decode("utf-8", errors="strict")
    return file_name, data


def main():
    if len(sys.argv) != 2 or sys.argv[1] not in {"generate", "check"}:
        raise SystemExit("usage: cqr2_vectors.py generate|check")
    cases = [encode(case) for case in CASES]
    if sys.argv[1] == "generate":
        FIXTURE.write_text(json.dumps({"warning": "PUBLIC TEST DATA ONLY", "cases": cases},
                                      ensure_ascii=False, indent=2) + "\n")
        return
    frozen = json.loads(FIXTURE.read_text())["cases"]
    assert cases == frozen
    for case in frozen:
        archive = bytes.fromhex(case["archive_hex"])
        assert decode(archive, case["test_password"]) == (
            case["file_name"], bytes.fromhex(case["input_hex"]))
        try:
            decode(archive, case["test_password"] + "!")
            raise AssertionError("wrong password accepted")
        except InvalidTag:
            pass
    print("CQR2 vectors:", len(cases), "cases OK")


if __name__ == "__main__":
    main()
