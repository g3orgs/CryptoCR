# CQR2 QR transport and padding

[Deutsch](QR-FORMAT-v2.md) · **English**

This versioned test specification still needs validation with a range of printers and cameras. It uses the [CQR1 QR structure](QR-FORMAT-v1.en.md), including QR version 20 Q, 694 alphanumeric ASCII characters, 432 raw bytes per block, groups of up to six data blocks, zero to two GF(256) spares, and the same offsets for the archive identifier, CRC-32, Base45 and `END`.

1. The four-character magic at positions 0–3 is `CQR2`. A CQR2 frame may carry only a CQR2 archive. A collector must keep CQR1 and CQR2 frames separate.
2. Right-pad the final partial **data block** to 432 bytes with fresh random bytes before Base45, CRC and parity calculations. Reconstruct the blocks and retain exactly the archive length in `L`. Discard any padding. A full final block needs none.

Random padding avoids the repeated QR pattern produced by a zero-filled final block. It carries no user data. AES-GCM protects contents and filename. CRC and parity serve the paper transport. CQR1 retains its specified zero padding.

A CQR2 printout shows the format identifier and [cryptographic parameters](KRYPTOFORMAT-v2.en.md). The filename stays encrypted.
