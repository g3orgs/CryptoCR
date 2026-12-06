# CryptoQR CQR1 QR transport layer (draft)

[Deutsch](QR-FORMAT-v1.md) · **English**

This draft has an Android test implementation. Validation with encrypted printouts and several camera apps is still pending. The transport layer carries the archive bytes unchanged. The archive specification defines the encryption. [CQR1 archive format](KRYPTOFORMAT-v1.en.md)

## QR capacity

A version 20 QR code with error correction level **Q** has 97 × 97 modules and holds up to **702 characters in QR alphanumeric mode**. CQR1 uses only that alphabet, without ECI. Each code carries **432 bytes** of archive data or parity. RFC 9285 Base45 encodes those bytes as exactly 648 characters. With a 43-character header and the three characters `END`, the total is **694 characters**, eight below the capacity limit. An encoder must use alphanumeric mode and reject input that exceeds the limit.

The 432-byte payload is fixed for CQR1. Version 20 Q and the physical print size form an initial printing profile. Reliable scanning at 6, 8, 10 or 12 codes per A4 sheet requires tests with real printers and phones. A higher QR version holds more data but produces smaller modules at the same print size. Increasing the number of codes per sheet changes their physical size. Each still carries 432 bytes.

## QR text

Each frame is exactly 694 ASCII characters on one line.

`CQR1` + `ID` + `G` + `I` + `K` + `R` + `L` + `CRC` + `PAYLOAD` + `END`

| Character positions | Length | Field | Representation |
| ---: | ---: | --- | --- |
| 0–3 | 4 | Magic | `CQR1` |
| 4–19 | 16 | `ID` | First 8 bytes of SHA-256 over **all archive bytes**, in uppercase hex |
| 20–23 | 4 | `G` | Zero-based group index, in hex |
| 24 | 1 | `I` | Zero-based block index within the group, in hex |
| 25 | 1 | `K` | Number of data blocks in the group, in hex (`1` through `6`) |
| 26 | 1 | `R` | Number of parity blocks in the group, in hex (`0`, `1` or `2`) |
| 27–34 | 8 | `L` | Complete CQR1 archive length in bytes, in hex (`00000048` through `FFFFFFFF` in this field) |
| 35–42 | 8 | `CRC` | CRC-32/ISO-HDLC over ASCII characters 0–34 **followed by the 432 raw block bytes**, in hex |
| 43–690 | 648 | `PAYLOAD` | RFC 9285 Base45 encoding of the 432 block bytes |
| 691–693 | 3 | End | `END` |

All hex digits are uppercase. The short `ID` associates frames with an archive and is recomputed after reconstruction. AES-GCM handles authentication. The fixed layout needs no delimiters. A parser searches for `CQR1`, reads exactly 694 characters and validates the fixed fields, Base45, `END` and CRC. Line breaks may separate copied frames. Every character **within** a frame, including a space in Base45 data, must be preserved. Copying across common camera apps needs testing. If those apps change spaces, the draft calls for another equally compact alphabet before the format is finalized.

The CRC uses the CRC-32/ISO-HDLC profile with polynomial `0x04C11DB7`, reflected processing and `0xFFFFFFFF` for both the initial value and final XOR. It detects scanning and transcription errors early. Anyone can recompute it after modifying a block. AES-GCM checks the authenticity of the reconstructed archive.

## Blocks and parity

Let `L` be the archive length and `D = ceil(L / 432)` the number of data blocks. Split the archive bytes into consecutive 432-byte blocks. If the **last** data block is short, append zero bytes. After reconstruction, retain exactly the first `L` bytes. The minimum `L` is 72. At most 65,536 groups are representable, so this version rejects larger archives.

A group contains up to **six consecutive data blocks**. Group indices `G` start at zero. Every full group has `K=6`. The last has between one and six data blocks. Every group in an archive uses the same parity setting.

| Setting | `R` per group | Recovery |
| --- | ---: | --- |
| None | 0 | All data codes must be present |
| 1 per group | 1 | Any one code in the group may be missing |
| 2 per group | 2 | Any two codes in the group may be missing |

Data blocks have indices `I=0` through `K−1`. Parity block `P0` has `I=K`. When `R=2`, parity block `P1` has index `K+1`. At each byte position `j`, use arithmetic in `GF(256)`.

`P0[j] = D0[j] XOR D1[j] XOR ... XOR D(K−1)[j]`

`P1[j] = (1·D0[j]) XOR (2·D1[j]) XOR ... XOR (K·D(K−1)[j])`

Field addition is XOR. Multiplication is polynomial multiplication reduced modulo `x^8+x^4+x^3+x^2+1` (`0x11D`). The coefficients from `1` to `K` represent distinct, nonzero field elements. Any `K` of the group's `K+R` blocks suffice to reconstruct all data blocks for `R≤2`. When `K=1`, each parity block is a copy of the data block.

Frame metadata must agree with the group indices and group sizes implied by `L`. Frames in one archive must have identical `ID`, `L` and `R`. Identical duplicates can be ignored. Different contents at the same group and block index constitute a conflict. After reconstruction, the truncated SHA-256 identifier and then the AES-GCM tag must verify.

## Printed page count and layout

The actual zlib length is known before password entry. A CQR1 archive occupies exactly `72 + zlib length` bytes. Salt and nonce change its contents while preserving its length. This gives exact values for `D`, group sizes, parity count and `ceil(total codes / codes per page)`. The print preview displays the page count. The app must flag an oversized result before PDF export.

An eight-code page holds up to **3,456 archive bytes without parity**, or **2,592 archive bytes with six data codes and two parity codes**. The CQR1 archive has 72 bytes of overhead. UTF-8 encoding and compression affect how many characters fit. Roughly 2,000 to 3,000 characters of ordinary, poorly compressible text per page can serve as a guide. Use the actual page count shown after selecting the file.

The transport format allows codes in any position on a sheet. A group can span pages. For a multi-page layout, distributing data and parity blocks from one group across different areas can reduce losses from localized damage. Losing a complete sheet can still exceed the parity available to a group. A second copy stored separately helps in that case.

## Validation checklist from the draft

- Generate real version 20 Q symbols in **alphanumeric mode** containing all 694 characters, including Base45 spaces.
- Copy complete QR text using several common camera apps and verify that no characters change or disappear.
- Print and scan 6, 8, 10 and 12 codes per A4 page with different printers and at least two phones.
- Publish test vectors for Base45, frame CRC, `P0` and `P1`, missing codes, out-of-order frames and conflicts.

## References

- [DENSO WAVE QR versions and data capacities](https://www.qrcode.com/en/about/versionPage/versionPage11_20.html)
- [DENSO WAVE guidance on printed module size](https://www.qrcode.com/en/howto/cell.html)
- [RFC 9285 Base45 encoding](https://www.rfc-editor.org/rfc/rfc9285.html)
