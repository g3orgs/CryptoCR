# How CryptoQR protects and restores a file

[Deutsch](Kryptografie.md) · **English**

Android app **0.8.0** exports **CQR2**. Anyone can view or print the PDF. The QR codes carry the encrypted contents and original filename. You need the password to recover the file.

## Encryption

```mermaid
flowchart TD
    A["Select file and original filename"] --> B["Compress the file contents with zlib"]
    B --> C["Combine original size, filename and compressed bytes"]
    P["Enter and confirm password"] --> N["Unicode NFC, then UTF-8"]
    R["Android SecureRandom"] --> S["16 random bytes for the salt"]
    R --> V["12 random bytes for the nonce"]
    N --> K["Argon2id derives a 32-byte key"]
    S --> K
    S --> H["Public archive header with format and parameters"]
    V --> H
    K --> E["AES-256-GCM encrypts the data and produces a tag"]
    C --> E
    V --> E
    H -->|"authenticate as associated data"| E
    E --> F["Header, encrypted bytes and tag"]
    F --> G["Split into data blocks and calculate the chosen spares"]
    G --> I["Write blocks as vector QR codes in the A4 PDF"]
```

### What the password and salt do

Every export draws two fresh random values. The **salt** goes into the key calculation. Encrypt the same file with the same password twice and Argon2id will almost certainly derive different keys because the salts differ. The salt is public. Storing it in the archive lets another device derive the right key when you supply the password.

The second value, the **nonce**, is used by AES-GCM for this encryption. It is also public. Neither the password nor the derived key is written into the archive.

| Step | What the app uses |
| --- | --- |
| Prepare password | Unicode NFC normalization followed by UTF-8 encoding. Spaces are preserved. |
| Derive key | Argon2id v0x13, 65,536 KiB (64 MiB) total memory, 3 passes, 4 lanes, 32 output bytes. These settings are fixed across devices. |
| Prepare file | zlib/DEFLATE at level 6. The original size (8 bytes), filename length (2 bytes) and UTF-8 filename precede the compressed contents. |
| Protect archive | AES-256-GCM encrypts the complete payload in one operation. All 48 header bytes are authenticated as associated data (AAD). The authentication tag is 16 bytes long. |

For a byte-by-byte description and the actual algorithms, see the [archive format](../KRYPTOFORMAT-v2.en.md) and [Java implementation](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java).

### From archive to paper

Each data code carries 432 archive bytes. Fresh random bytes fill any unused space in the last block. CryptoQR groups up to six data codes and adds zero, one or two spares per group. With two data codes and one spare, any two readable codes in that group are enough. Extra codes from another group cannot cover a shortfall.

A code includes its block position, archive length and a shared identifier made from the first eight bytes of the archive’s SHA-256 hash. CRC-32 detects reading errors in a block. Each PDF page carries a clickable GitHub address without a password or archive identifier. The A4 grid controls the physical size and position of the codes. It has no effect on the key or the number of data and spare codes. [QR format](../QR-FORMAT-v2.en.md) · [Block generation](../android/app/src/main/java/org/cryptoqr/android/CqrFrames.java) · [PDF export](../android/app/src/main/java/org/cryptoqr/android/DemoPdfWriter.java)

## Decryption

```mermaid
flowchart TD
    A["Scan codes or open the PDF or an image"] --> B["Decode blocks, check CRC and archive membership"]
    B --> C{"Enough valid codes in every group?"}
    C -->|"No"| D["Read more codes from that group"]
    C -->|"Yes"| E["Reconstruct missing blocks and discard padding"]
    E --> F["Check archive version and short identifier against QR metadata"]
    F --> P["Enter password"]
    P --> V["Read header and check allowed parameters"]
    V --> G["Derive the key using the password and stored salt"]
    G --> H{"Does AES-GCM authenticate nonce, header and payload against the tag?"}
    H -->|"No"| I["Stop before creating an output file"]
    H -->|"Yes"| J["Validate filename, decompress and check length"]
    J -->|"Valid"| K["Save original bytes to the chosen folder"]
    J -->|"Invalid"| I
```

The count of recognised codes says how much was read. CryptoQR first compares the reconstructed bytes with the short archive identifier, then checks the format and crypto parameters. AES-GCM checks the encrypted data and header using the derived key. An authentication failure can mean that the password differs or that the archive has changed, including its salt, nonce or tag. CryptoQR reports both possibilities. An invalid header can be detected earlier. Anyone who knows the password can create a valid archive. There is no digital signature identifying its author. [Android authentication failure](https://developer.android.com/reference/javax/crypto/AEADBadTagException)

After authentication, CryptoQR checks the filename for valid UTF-8, length and forbidden characters such as path separators. The zlib stream must be complete and expand to exactly the original length. The app creates the output file only after these checks pass. If a name is taken, it adds a counter, for example `demo (1).txt`. Older CQR1 archives have no original filename, so the app chooses a fallback. [Reconstruction](../android/app/src/main/java/org/cryptoqr/android/CqrCollector.java) · [Decryption](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java) · [Output folder](../android/app/src/main/java/org/cryptoqr/android/OutputFolder.java)

### Which errors can the app distinguish?

| Message | What happened and what to check |
| --- | --- |
| Authentication failed | The GCM tag does not match the key, nonce, header and encrypted data. Check the password, including spaces. If it is correct, try another archive copy. |
| Unsupported archive | The header contains an unknown identifier, version or parameters. Processing stops before key derivation. |
| Damaged or incomplete archive | The length, decrypted filename or compressed stream failed a structural check. Try another copy. |
| AES-GCM unavailable or parameters rejected | Android could not provide the algorithm, or the crypto provider rejected the key or GCM parameters. Another compatible Android installation may help. |
| Storage error | The document provider could not create, write or close the output. Check folder access and free space. |

The app maps the exception type and processing stage to a message. The green confirmation appears only after the output stream closes successfully. [Error mapping](../android/app/src/main/java/org/cryptoqr/android/CryptoFailure.java) · [Android Cipher](https://developer.android.com/reference/javax/crypto/Cipher)

## What happens to the password I enter?

Each password field has its own eye button. A hint points out the eye when a field contains three or more punctuation marks or symbols (including € and 🔒), or begins or ends with whitespace. You can submit immediately. Every space you enter is preserved. On submission, the app normalizes the password using Android’s Unicode library (NFC), encodes it in UTF-8 and clears both fields. Cancelling, going back or moving the app to the background also clears an open password field. The app never writes the password to a file or log.

CryptoQR overwrites the UTF-8 password buffer after deriving the key, on cancellation and on errors. This includes jobs still waiting to run. It also clears the AES key buffer it owns and the buffers holding the decrypted archive payload and restored file after use. The keyboard, Android runtime, Unicode processing and cryptographic libraries can create additional copies internally. Erasure of every copy from device memory cannot be guaranteed. [Password dialog](../android/app/src/main/java/org/cryptoqr/android/PasswordPrompt.java) · [Key derivation](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java)

## Who can see what?

| Access to | What it reveals |
| --- | --- |
| PDF or printout | Format, cryptographic parameters, archive length, code count and groups. The original filename, exact original byte count and file contents are encrypted. |
| PDF and time to guess | Password guesses can be made offline. Argon2id costs time and memory per guess. There is no central lockout or password reset. |
| Source file or output folder | The source file stays where it was. The restored file is readable by anyone who can access that folder. |
| Unlocked or compromised device | Password, key and plaintext exist in memory during processing. The app clears its working arrays. Android, Java and library internals can retain copies. |

**Data flow.** Processing takes place on the device. The 0.8.0 APK requests camera access and has no internet permission. An Android document provider can have its own access to the files. A cloud folder, for example, can synchronize the restored plaintext. [Android manifest](../android/app/src/main/AndroidManifest.xml)

**Diagnostics.** A private app log is mirrored as text when the output folder is writable. It records app/device versions, permissions, processing steps and original/compressed byte counts. Saved Java crash reports may include system or provider messages. Read a report before using the share action in settings. [Diagnostic log](../android/app/src/main/java/org/cryptoqr/android/DiagnosticLog.java) · [Crash reports](../android/app/src/main/java/org/cryptoqr/android/CrashRecorder.java)

## What can I verify?

Public test vectors use invented files and passwords, fixed salts and nonces, and expected archive bytes. These fixed inputs make tests repeatable. Normal exports generate fresh randomness. From the repository root, `python3 tests/cqr2_vectors.py check` compares the Python reference with the published vectors. It needs the `cryptography` package with Argon2id support. A separate script checks the Android Java core against both format versions. [Test data](../vectors/cqr2-v1.json) · [Python reference](../tests/cqr2_vectors.py) · [Java comparison](../tests/check_android_vectors.py)

The implementation has not received an independent security audit. For important backups, test the full recovery and keep another copy.
