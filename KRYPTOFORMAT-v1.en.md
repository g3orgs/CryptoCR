# CQR1 cryptographic archive format

[Deutsch](KRYPTOFORMAT-v1.md) · **English**

This proposed format has an Android test implementation and has not undergone independent security review. It specifies the encrypted archive bytes. QR encoding, block numbering, redundancy and PDF layout must preserve those bytes.

## Inputs and preprocessing

CQR1 stores the exact byte sequence of one file. It leaves text encoding and line endings intact. It does not carry a filename. All QR codes together carry one authenticated AES-256-GCM message. Integers in the header and plaintext are unsigned and big-endian. Reject unknown versions, algorithms or parameters.

Compress the file as one RFC 1950 zlib stream using RFC 1951 DEFLATE. Encoders may choose any conforming compression level and strategy. Normalize the password to Unicode NFC, then encode as UTF-8. Preserve case and all spaces, including trailing and leading spaces. Reject an empty password when creating an archive. Pass these bytes directly as Argon2id input `P`. Supply no optional Argon2 secret or associated data.

## Binary layout

`archive = header[48] || ciphertext || GCM tag[16]`

| Byte offset | Length | Field | Value |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `CQR1` (hex `43 51 52 31`) |
| 4 | 1 | Format version | `01` |
| 5 | 1 | Compression | `01` for zlib/DEFLATE |
| 6 | 1 | KDF | `01` for Argon2id version `0x13` |
| 7 | 1 | AEAD | `01` for AES-256-GCM with a 16-byte tag |
| 8 | 4 | Argon2 memory | 65,536 KiB (`00 01 00 00`) |
| 12 | 4 | Passes | 3 (`00 00 00 03`) |
| 16 | 4 | Lanes | 4 (`00 00 00 04`) |
| 20 | 16 | Salt | Fresh random bytes for each archive |
| 36 | 12 | GCM nonce | Fresh random bytes for each archive |
| 48 | Variable | Ciphertext | Encrypted plaintext defined below |
| End − 16 | 16 | GCM tag | Authentication tag |

The plaintext is `originalLength[8] || zlibStream`. The length denotes the original file size in bytes and is encrypted. The archive is therefore `72 + len(zlibStream)` bytes. Its reconstructed length already determines the length of the ciphertext. Base45 and QR fields belong to the transport format.

## Encryption

1. Draw a new 16-byte salt and a new 12-byte nonce with a cryptographically secure random generator for every archive. Never derive them from the file or password. A nonce must never be reused with the same AES key.
2. Compute `Argon2id(P, salt, m=65536 KiB, t=3, p=4, version=0x13, output=32 bytes)`.
3. Supply the original 48 header bytes without modification as authenticated associated data (AAD).
4. Encrypt the whole plaintext with AES-256-GCM using the key, nonce and AAD. Append the 16-byte tag directly to the ciphertext.

The derivation parameters are fixed in CQR1. They are present in the header for independent decoding. A decoder must reject other values.

## Decryption and errors

1. Decode Base45 blocks and reconstruct the exact archive.
2. Require at least 72 bytes. Validate the magic, version, algorithms and exact CQR1 parameters. Bytes between the header and final tag are the ciphertext.
3. Apply the same password normalization and Argon2id steps. Supply the original unmodified header as AAD.
4. Authenticate the tag before disclosing the length, plaintext or decompressed bytes. An authentication failure can mean a wrong password or damaged archive. Never emit partial output.
5. Read the first eight decrypted bytes as the original length. Decompress exactly one complete zlib stream. Reject truncated input, trailing bytes and length mismatches. An implementation may impose an explicit output limit before decompression.

Argon2id increases the cost of offline password guesses. The format has no password hint or cheaper password verifier. A QR block checksum detects copying errors and can be recomputed by anyone. The keyed GCM tag authenticates the archive.

## Paper and verification

The printout should identify CQR1, zlib/DEFLATE, Argon2id v0x13 with 64 MiB/3 passes/4 lanes, NFC/UTF-8, the 32-byte key length, AES-256-GCM with 12-byte nonce/16-byte tag/48-byte header as AAD, and a public specification and decoder. The archive includes the necessary salt and nonce. Never print the password.

Three public vectors supply invented inputs, normalized password bytes, compressed stream, derived key, header, ciphertext, tag and complete archive. Fixed salts and nonces are for repeatable tests only. Run `python3 tests/cqr1_vectors.py check` with Python 3 and a version of `cryptography` supporting Argon2id. This reference and the Android implementation need further independent review and decoder testing before a security release. [Vectors](vectors/cqr1-v1.json)

The underlying specifications are [RFC 9106](https://www.rfc-editor.org/rfc/rfc9106.html), [NIST SP 800-38D](https://csrc.nist.gov/pubs/sp/800/38/d/final), [RFC 1950](https://www.rfc-editor.org/rfc/rfc1950.html), [RFC 1951](https://www.rfc-editor.org/rfc/rfc1951.html) and [Unicode normalization](https://www.unicode.org/reports/tr15/).
