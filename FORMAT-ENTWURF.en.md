# CryptoQR open paper archive (draft 0.1)

[Deutsch](FORMAT-ENTWURF.md) · **English**

This is an architectural draft. Security approval is pending. The format, cryptographic libraries and implementation need review before use with real credentials.

The CQR1 cryptographic format specifies the archive bytes and takes precedence if this draft differs. This document also describes QR transport and the user workflow. [CQR1 archive format](KRYPTOFORMAT-v1.en.md)

The QR transport specification defines how to split the archive, the text in each code and the recovery blocks. Its definitions take precedence for the transport layer. [CQR1 QR format](QR-FORMAT-v1.en.md)

## Purpose and threat model

The goal is to encrypt any text file locally, print the archive as QR codes and recover it later offline. Users can scan codes in any order or copy the text from an ordinary QR reader into a file. The published format and a freely available decoder should allow recovery even when the original app is unavailable.

Assume an attacker has all the codes, this specification and as many offline password guesses as they can afford. Security therefore depends heavily on a sufficiently strong, randomly generated master password. Locking the app after failed attempts cannot stop offline guesses. A compromised device, someone observing the password and a misconfigured printer are separate risks that file encryption alone cannot address.

## Export

1. Read the input file as bytes. The app may show a text preview and must preserve line endings, character encoding and any byte order mark. Restricting input to text files is a user-interface rule. It has no effect on the archive bytes.
2. Compress the bytes locally with the specified lossless method. **Compression precedes encryption.** Store the method identifier and format version in the archive header.
3. Calculate the page count from the actual compressed length, fixed cryptographic overhead, selected QR payload size and number of recovery blocks. The main view shows only this count and recalculates it when the print settings change. This step requires no password.
4. After the user enters the master password, generate a fresh random 16-byte salt for this archive. Normalize the password using the specified Unicode normalization and encode it as UTF-8. Use Argon2id version 0x13 to derive a 32-byte key. The RFC 9106 starting profile for systems with limited memory uses `m=65536 KiB`, `t=3` and `p=4`. Store those values in the archive and test them on target devices before release.
5. Generate a fresh random 12-byte nonce. Encrypt the compressed contents **once, as a whole** using AES-256-GCM with a 16-byte authentication tag. Include the entire archive header as additional authenticated data (AAD). The salt, nonce, key derivation parameters and algorithm identifiers are public. The password and plaintext are secret.
6. Split the completed encrypted archive into equal-sized data blocks. When requested, generate additional recovery blocks using the documented erasure code. Encode each block separately as Base45 text and turn it into a QR code. Encryption covers the original file in a single operation before any splitting takes place.
7. Include the codes, visible block and page numbers, brief recovery instructions, and the format and cryptographic algorithms in the PDF. **Never print the master password.**

## QR text block

Each QR code contains exactly one fixed-length ASCII text block. The QR transport specification defines the character positions, archive identifier, group, block number, CRC and Base45 payload. Print the block number and archive identifier as human-readable text below the code. The CRC detects scanning and copying errors. The complete archive's GCM tag verifies authenticity. [CQR1 QR format](QR-FORMAT-v1.en.md)

## Redundancy and print density

QR error correction helps when part of an individual code is damaged. Extra recovery blocks can compensate for the complete loss of one or two codes per group. The QR specification defines the two-parity-block scheme. Groups and printed pages have different boundaries. Where possible, spread data and recovery blocks from the same group across pages. [CQR1 QR format](QR-FORMAT-v1.en.md)

The draft offers 6, 8, 10 or 12 codes per A4 page and three redundancy settings, `none`, `normal` and `high`. The starting profile uses QR version 20, internal error correction level Q and 432 archive bytes per code. Test the physical print size in practice. Higher density must preserve readability. A second copy stored separately offers better protection against the loss of an entire page or printout.

## Recovery

1. Read codes with the camera or import a text file containing copied QR text blocks. An open reference decoder accepts the same file. The proposed Linux reference decoder also accepts images and scanned PDF pages, detects multiple QR codes on a page and collects their blocks without a connected camera.
2. Locate blocks using the format identifier and unambiguous delimiters. Check each block's checksum, discard identical duplicates and keep different archive IDs separate. Reject conflicting contents for the same archive ID and block number.
3. Check the available block numbers in each group. Reconstruct missing data blocks when the available recovery blocks permit it. Assemble the encrypted archive in its original order, removing only the padding defined by the format.
4. Ask for the master password. Derive the key using the Argon2id parameters **stored in the archive** and decrypt with AES-256-GCM. If the GCM tag fails verification, release no plaintext. Report that the password was wrong **or** the archive was damaged.
5. After successful authentication, decompress the file and write the original bytes. The app may display the contents as text before saving.

## Information on the printout

At minimum, print `CryptoQR Format CQR1`, the archive ID, a creation date for reference, the page count, the methods used (Base45, the exact erasure code specification, Argon2id, AES-256-GCM and the compression method), and an address or printed reference to the **open format specification**. Include the recovery sequence “collect texts → sort and reconstruct → enter the master password → decrypt”. The archive contains all parameters needed for decryption in machine-readable form. Keep secret values out of the printed explanation. For long-term offline use, it must be possible to store a reference decoder and its source code separately.

## Decisions and checks before implementation

- Set limits on input file size and the number of printed pages.
- Check print size and readability of the initial QR profile on real devices.
- Test whether ordinary QR apps preserve spaces in Base45 text when copying.
- Publish transport test vectors covering the frame CRC, a missing block, reordered frames and mixed archive IDs.
- Specify the placement of codes on A4 paper and the consequences of losing a whole page.

## References

- [RFC 9106 — Argon2](https://www.rfc-editor.org/rfc/rfc9106.html)
- [NIST SP 800-38D — AES-GCM](https://csrc.nist.gov/pubs/sp/800/38/d/final)
- [RFC 9285 — Base45](https://www.rfc-editor.org/rfc/rfc9285.html)
- [DENSO WAVE — QR error correction](https://www.qrcode.com/en/about/error_correction.html)
