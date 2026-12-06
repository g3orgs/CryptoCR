# CQR2 archives for files and pasted text

[Deutsch](KRYPTOFORMAT-v2.md) · **English**

This versioned test specification extends CQR1 to preserve the original filename or identify text entered directly. It has not been independently security-audited.

## Archive bytes

`archive = header[48] || ciphertext || GCM tag[16]`

The header uses the same offsets as [CQR1](KRYPTOFORMAT-v1.en.md).

| Offset | Length | Value |
| ---: | ---: | --- |
| 0 | 4 | ASCII `CQR2` |
| 4 | 1 | Format version `02` |
| 5–7 | 3 | Each is `01` for zlib/DEFLATE, Argon2id v0x13 and AES-256-GCM respectively |
| 8–19 | 12 | Big-endian 65,536 KiB, 3 passes and 4 lanes |
| 20–35 | 16 | Fresh random salt |
| 36–47 | 12 | Fresh random GCM nonce |

Supply all 48 original header bytes to AES-GCM as AAD. Argon2id derives a 32-byte key from the NFC-normalized, UTF-8 encoded password. The tag is 16 bytes. Generate a fresh salt and nonce on every export. Compress first, then authenticate and encrypt the entire message in one operation.

## Encrypted plaintext

`originalLength[8] || nameLength[2] || nameUtf8[nameLength] || zlibStream`

Integers are unsigned and big-endian. The original length counts uncompressed payload bytes. For a file, the filename length is 1–255 UTF-8 bytes. Preserve the document provider’s basename and Unicode spelling. Reject path separators, control characters, `.` and `..`. Restore the contents byte for byte for both text and binary files.

For typed or pasted text, `nameLength = 0`. The zlib stream begins at offset 10 and contains strict UTF-8 text. Preserve line endings and Unicode spelling. Decoders display the text for copying and offer an optional export. A selected .txt file retains its name and is always restored as a file.

After successful GCM verification, decode any nonempty name as strict UTF-8, enforce the filename rules and decompress exactly one complete zlib stream with no trailing bytes. The decompressed length must equal the recorded original length. Authentication failure must produce neither a filename nor contents.

Archive length is `74 + nameLength + len(zlibStream)`, so the page count can be calculated before prompting for a password. The Android test profile limits input to 1,000,000 bytes.

## Compatibility and vectors

CQR1 has no filename and is restored as a file. Older CQR2 decoders that require a positive filename length reject archives created with the new text profile. The public vectors include a Unicode filename, a binary file and pasted text without a filename. Their fixed salts and nonces are test data only. Run `python3 tests/cqr2_vectors.py check` to validate the reference or `tests/check_android_vectors.py` to compare the Java implementation to the independently generated vectors. [CQR2 vectors](vectors/cqr2-v1.json)
