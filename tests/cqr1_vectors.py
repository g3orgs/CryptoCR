"""Deterministic CQR1 interoperability vectors. Never use fixed salt/nonce in production."""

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
FIXTURE = ROOT / "vectors" / "cqr1-v1.json"
MAGIC = b"CQR1"
PARAMS = (65536, 3, 4)

CASES = [
    {
        "name": "empty",
        "description": "Leere Eingabedatei; minimales gültiges zlib-Archiv.",
        "password": "CQR1 TEST ONLY",
        "input": b"",
        "salt": bytes.fromhex("000102030405060708090a0b0c0d0e0f"),
        "nonce": bytes.fromhex("101112131415161718191a1b"),
    },
    {
        "name": "crlf_and_bom",
        "description": "UTF-8-BOM und CRLF müssen bytegenau erhalten bleiben.",
        "password": "TEST Pass 123",
        "input": b"\xef\xbb\xbfservice,user,password\r\nmail,alice,horse-battery-42\r\n",
        "salt": bytes.fromhex("202122232425262728292a2b2c2d2e2f"),
        "nonce": bytes.fromhex("303132333435363738393a3b"),
    },
    {
        "name": "unicode_nfc",
        "description": "Zerlegtes Kennwort wird NFC-normalisiert; Eingabebytes bleiben unverändert.",
        "password": "Cafe\u0301 Test \U0001f512",
        "input": "Dienst;Benutzer;Kennwort\nBüro;jörg;pässwörd\n".encode("utf-8"),
        "salt": bytes.fromhex("404142434445464748494a4b4c4d4e4f"),
        "nonce": bytes.fromhex("505152535455565758595a5b"),
    },
]


def password_bytes(password: str) -> bytes:
    return unicodedata.normalize("NFC", password).encode("utf-8")


def derive(password: str, salt: bytes) -> bytes:
    return Argon2id(
        salt=salt,
        length=32,
        iterations=3,
        lanes=4,
        memory_cost=65536,
    ).derive(password_bytes(password))


def encode(case: dict) -> dict:
    source = case["input"]
    compressed = zlib.compress(source)
    clear = struct.pack(">Q", len(source)) + compressed
    header = MAGIC + bytes((1, 1, 1, 1)) + struct.pack(">III", *PARAMS) + case["salt"] + case["nonce"]
    assert len(header) == 48
    key = derive(case["password"], case["salt"])
    encrypted = AESGCM(key).encrypt(case["nonce"], clear, header)
    archive = header + encrypted
    return {
        "name": case["name"],
        "description": case["description"],
        "test_password": case["password"],
        "normalized_password_utf8_hex": password_bytes(case["password"]).hex(),
        "input_hex": source.hex(),
        "compressed_zlib_hex": compressed.hex(),
        "plaintext_before_aead_hex": clear.hex(),
        "salt_hex": case["salt"].hex(),
        "nonce_hex": case["nonce"].hex(),
        "derived_key_hex": key.hex(),
        "header_hex": header.hex(),
        "ciphertext_hex": encrypted[:-16].hex(),
        "tag_hex": encrypted[-16:].hex(),
        "archive_hex": archive.hex(),
        "archive_length": len(archive),
    }


def decode(archive: bytes, password: str) -> bytes:
    if len(archive) < 72:
        raise ValueError("archive too short")
    header = archive[:48]
    if header[:8] != MAGIC + bytes((1, 1, 1, 1)) or struct.unpack(">III", header[8:20]) != PARAMS:
        raise ValueError("unsupported CQR1 header")
    clear = AESGCM(derive(password, header[20:36])).decrypt(header[36:48], archive[48:], header)
    if len(clear) < 8:
        raise ValueError("plaintext too short")
    declared_length = struct.unpack(">Q", clear[:8])[0]
    inflater = zlib.decompressobj()
    source = inflater.decompress(clear[8:]) + inflater.flush()
    if not inflater.eof or inflater.unused_data or inflater.unconsumed_tail or len(source) != declared_length:
        raise ValueError("invalid compressed payload")
    return source


def expect_error(action, expected_exception):
    try:
        action()
    except expected_exception:
        return
    raise AssertionError(f"expected {expected_exception.__name__}")


def check_vectors(vectors: list[dict]) -> None:
    if len(vectors) != len(CASES):
        raise AssertionError("case count changed")
    for case, frozen in zip(CASES, vectors, strict=True):
        actual = encode(case)
        if actual != frozen:
            raise AssertionError(f"frozen vector changed: {case['name']}")
        archive = bytes.fromhex(frozen["archive_hex"])
        assert decode(archive, case["password"]) == case["input"]

        expect_error(lambda: decode(archive, case["password"] + "!"), InvalidTag)
        corrupt_ciphertext = bytearray(archive)
        corrupt_ciphertext[48] ^= 1
        expect_error(lambda: decode(bytes(corrupt_ciphertext), case["password"]), InvalidTag)
        corrupt_tag = bytearray(archive)
        corrupt_tag[-1] ^= 1
        expect_error(lambda: decode(bytes(corrupt_tag), case["password"]), InvalidTag)
        corrupt_salt = bytearray(archive)
        corrupt_salt[20] ^= 1
        expect_error(lambda: decode(bytes(corrupt_salt), case["password"]), InvalidTag)
        corrupt_nonce = bytearray(archive)
        corrupt_nonce[36] ^= 1
        expect_error(lambda: decode(bytes(corrupt_nonce), case["password"]), InvalidTag)
        expect_error(lambda: decode(archive[:-1], case["password"]), InvalidTag)
        corrupt_params = bytearray(archive)
        corrupt_params[11] ^= 1
        expect_error(lambda: decode(bytes(corrupt_params), case["password"]), ValueError)

    # These two Unicode spellings must produce the same key and open the same archive.
    unicode_archive = bytes.fromhex(vectors[2]["archive_hex"])
    assert decode(unicode_archive, "Café Test \U0001f512") == CASES[2]["input"]


def main() -> None:
    if len(sys.argv) != 2 or sys.argv[1] not in {"generate", "check"}:
        raise SystemExit("usage: python3 tests/cqr1_vectors.py generate|check")
    if sys.argv[1] == "generate":
        FIXTURE.parent.mkdir(parents=True, exist_ok=True)
        fixture = {
            "warning": "PUBLIC TEST DATA ONLY. Fixed salt/nonce and passwords must never be used for real archives.",
            "format": "CQR1",
            "argon2id": {"version": "0x13", "memory_kib": 65536, "iterations": 3, "lanes": 4, "key_bytes": 32},
            "aes_gcm": {"key_bits": 256, "nonce_bytes": 12, "tag_bytes": 16, "aad": "exact 48-byte header"},
            "cases": [encode(case) for case in CASES],
        }
        FIXTURE.write_text(json.dumps(fixture, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
    check_vectors(fixture["cases"])
    print(f"CQR1: {len(fixture['cases'])} frozen vectors and negative checks OK")


if __name__ == "__main__":
    main()
