# CQD1 plaintext print and scan test

[Deutsch](DEMO-CQD1.md) · **English**

**Anyone with the printout or PDF can read the original text without a password.** Use invented or deliberately public data for this historical test. The separate CQR1 and CQR2 archive formats use encryption. For a quick test of the current encrypted workflow, create a sample file in the app with **Create demo.txt**. [Current user guide](README.en.md)

CQD1 splits the unmodified bytes of a UTF-8 text file into 432-byte blocks and prints them as QR codes on A4. The app accepts them in any order. When all blocks are present, it checks the first eight bytes of the SHA-256 digest and displays the original text on screen.

## Frame

Each QR code contains exactly 694 ASCII characters in QR alphanumeric mode, version 20, error correction level Q.

`CQD1` + `ID` + `G` + `I` + `K` + `0` + `L` + `CRC` + `PAYLOAD` + `END`

The field positions and Base45 encoding follow the CQR1 QR transport format. Here, `ID` is the first eight SHA-256 bytes of the **original file**, expressed in hex. `L` is the original byte count. Each group contains up to six data blocks and zero parity blocks. If the last block is short, append bytes of successive SHA-256 digests of `original bytes || counter` until it reaches 432 bytes. The counter is a four-byte big-endian integer starting at zero. Keep only the first `L` bytes after reassembly. The CRC covers the first 35 ASCII characters followed by the 432 raw block bytes. [CQR1 QR transport](QR-FORMAT-v1.en.md)

The demo uses QR mask 1 to avoid a recognition problem observed with the test image and decoder. ZXing 3.5.3 decoded all eight QR codes from a 300 dpi rasterization of the reference PDF.

## Reproduce the test

Install the Python packages `reportlab` and `segno`, then run this command from the repository root.

```bash
python3 tests/make_demo.py
```

1. Print the generated `output/pdf/CryptoQR_Demo_8_Codes_A4.pdf` on A4 at 100% scale.
2. In the current Android app, open **Decrypt** and select **Scan QR codes with the camera**. In the historical 0.2.0 build the action was labeled “Demo-QR-Code scannen”.
3. Scan all eight codes in any order. Duplicate scans are ignored. Tap **Done** to return the codes to the app.
4. When the checksum matches, compare the displayed text with the generated `output/demo/CryptoQR_Demo_Original.txt`.

To test without a camera, choose **Choose a PDF or images** and open the demo PDF. Individual QR photos and text files containing copied CQD1 frames also work. Processing takes place on the device. Earlier builds also offered single-code capture through the system camera and a separate action to export plaintext demo PDFs. The current Android app exports encrypted QR PDFs.

To generate a plaintext demo from your own harmless UTF-8 file, run the following command. The generator supports 6, 8, 10 or 12 codes per A4 page and limits the demo to three pages. A real print and camera test still requires physical equipment.

```bash
python3 tests/make_demo.py --input my-test-file.txt --output my-demo.pdf --codes-per-page 8
```
