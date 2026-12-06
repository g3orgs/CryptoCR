# How CryptoQR protects and restores a file

[Deutsch](Kryptografie.md) · **English**

**CryptoQR 0.9.0** creates archives in the **CQR2** format. Anyone can view or print the PDF. CryptoQR encrypts the content and the distinction between a selected file and text entered in the editor. For files it also encrypts the original name. After you enter the password, a saved text opens in an editor where you can edit, copy or export it.

## Encryption

```mermaid
flowchart TD
    A["Select a file or enter text"] --> B["Compress the contents with zlib"]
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

### Which bytes are passed to each algorithm?

| Operation | Actual inputs and output for CQR1 and CQR2 |
| --- | --- |
| Randomness at export | Two calls to `SecureRandom.nextBytes` fill a 16-byte salt and a 12-byte nonce. The app supplies no seed of its own. Both values are stored verbatim in the header. |
| Argon2id | Password `P` is the NFC-normalized input encoded in UTF-8. Salt `S` is header bytes 20–35. Version `0x13`, total memory `m=65536 KiB`, passes `t=3`, parallelism `p=4`, output 32 bytes. The optional secret and associated-data inputs are empty. The output is used directly as the AES key. |
| AES-256-GCM | Android receives `AES/GCM/NoPadding`, the 32-byte key, the 12-byte nonce from header bytes 36–47 and a 128-bit tag length. `updateAAD` takes the original 48 header bytes, including salt and nonce. The encrypted payload contains the original size and zlib/DEFLATE data compressed at level 6. CQR2 inserts a filename length and, for files, the original filename before the zlib stream. A zero length identifies UTF-8 text entered directly. |
| Output and verification | On export, `doFinal` returns the ciphertext with its 16-byte tag appended. The public header precedes them in the archive. On import, `doFinal` takes the ciphertext **including the tag**. Android returns plaintext only after successful verification. |

The three passes apply to key derivation. The app uses the Argon2id profile for memory-constrained systems in RFC 9106. You can reproduce the inputs from the published examples. In the CQR2 `unicode_text` vector, the salt is `606162636465666768696a6b6c6d6e6f` in hex, the nonce is `707172737475767778797a7b`, and the final 16 archive bytes contain the tag `a979ea3cb78a669dd13955b345f5397a`. These fixed values are for testing only. [RFC 9106, section 4](https://www.rfc-editor.org/rfc/rfc9106.html#section-4) · [Complete test archive](../vectors/cqr2-v1.json) · [Independent Python calculation](../tests/cqr2_vectors.py)

For a byte-by-byte description and the actual algorithms, see the [archive format](../KRYPTOFORMAT-v2.en.md) and [Java implementation](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java).

In the app, **Settings → About CryptoQR → Cryptography** shows the key parameters offline.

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
    J -->|"Valid"| K["Save the file to the chosen folder or display the text"]
    J -->|"Invalid"| I
```

The count of recognised codes says how much was read. CryptoQR first compares the reconstructed bytes with the short archive identifier, then checks the format and crypto parameters. AES-GCM checks the encrypted data and header using the derived key. An authentication failure can mean that the password differs or that the archive has changed, including its salt, nonce or tag. CryptoQR reports both possibilities. An invalid header can be detected earlier. Anyone who knows the password can create a valid archive. There is no digital signature identifying its author. [Android authentication failure](https://developer.android.com/reference/javax/crypto/AEADBadTagException)

After authentication, CryptoQR checks the filename for valid UTF-8, length and forbidden characters such as path separators. The zlib stream must be complete and expand to exactly the original length. For file archives, the app creates the output file after these checks pass. For text entered directly, it validates UTF-8 and displays the text. If a name is taken, it adds a counter, for example `demo (1).txt`. Older CQR1 archives have no original filename, so the app chooses a fallback. [Reconstruction](../android/app/src/main/java/org/cryptoqr/android/CqrCollector.java) · [Decryption](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java) · [Output folder](../android/app/src/main/java/org/cryptoqr/android/OutputFolder.java)

### Which errors can the app distinguish?

| Message | What happened and what to check |
| --- | --- |
| Authentication failed | The GCM tag does not match the key, nonce, header and encrypted data. Check the password, including spaces. If it is correct, try another archive copy. |
| Unsupported archive | The header contains an unknown identifier, version or parameters. Processing stops before key derivation. |
| Damaged or incomplete archive | The length, decrypted filename or compressed stream failed a structural check. Try another copy. |
| AES-GCM unavailable or parameters rejected | Android could not provide the algorithm, or the crypto provider rejected the key or GCM parameters. Another compatible Android installation may help. |
| Storage error | The document provider could not create, write or close the output. Check folder access and free space. |

The app maps the exception type and processing stage to a message. The green confirmation says “AES-GCM authentication tag verified” only after the tag, filename and decompressed content have passed their checks and the output stream has closed successfully. A failed tag check creates no output document. A later write failure reports a storage error. [Error mapping](../android/app/src/main/java/org/cryptoqr/android/CryptoFailure.java) · [Android Cipher](https://developer.android.com/reference/javax/crypto/Cipher)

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

**Data flow.** Processing takes place on the device. The 0.9.0 APK requests camera access and has no internet permission. An Android document provider can have its own access to the files. A cloud folder, for example, can synchronize the restored plaintext. [Android manifest](../android/app/src/main/AndroidManifest.xml)

**Diagnostics.** A private app log is mirrored as text when the output folder is writable. It records app/device versions, permissions, processing steps and original/compressed byte counts. Saved Java crash reports may include system or provider messages. Read a report before using the share action in settings. [Diagnostic log](../android/app/src/main/java/org/cryptoqr/android/DiagnosticLog.java) · [Crash reports](../android/app/src/main/java/org/cryptoqr/android/CrashRecorder.java)

## What can I verify?

Public test vectors use invented files and passwords, fixed salts and nonces, and expected archive bytes. These fixed inputs make tests repeatable. Normal exports generate fresh randomness. From the repository root, `python3 tests/cqr2_vectors.py check` compares the Python reference with the published vectors. It needs the `cryptography` package with Argon2id support. A separate script checks the Android Java core against both format versions. [Test data](../vectors/cqr2-v1.json) · [Python reference](../tests/cqr2_vectors.py) · [Java comparison](../tests/check_android_vectors.py)

### What was checked for tampering?

An archive supplies identifiers and numeric parameters. The importer accepts the two specified header versions and checks compression, KDF, cipher and costs against fixed values before deriving a key. The executable selects `AES/GCM/NoPadding` itself. The archive cannot name a provider or request a weaker cipher. The entire original header is authenticated as AAD. Changing it, even to another valid format version, invalidates the tag for the original ciphertext. CRC-32 and the short SHA-256 identifier can be recalculated by anyone. They help transport and assembly. The keyed GCM check protects the archive data. The PDF layout, printed headings and external links are outside the authenticated archive.

All five published test archives were recovered successfully. For each archive the Java tests also check 20 individual changes to identifier or parameter bytes and seven authentication failures. One case switches to a formally valid header of the other supported version without changing the key, nonce, ciphertext or tag. Rejection of this case verifies that authentication binds the header to the ciphertext. [Tampering tests](../android/app/src/test/java/org/cryptoqr/android/CqrArchiveIntegrityCheck.java)

For the 0.8.1 release, the Bouncy Castle 1.87 JAR used for Argon2id matched the Maven Central download byte for byte. Its detached OpenPGP signature verified with Bouncy Castle’s published key. The JAR SHA-256 was `12d2d3dd82a9ec15e92ec7c7943ee64f6097c6dc12c07e984f1693b77565b9aa`. As a baseline, rebuilding the previously published 0.8.0 Git tag offline with the same toolchain and signing key produced exactly the public APK, with SHA-256 `eb7c397848f0fe42be89449ddceccd84f63033f0cd43a90072214bb47fc7c535`. [Bouncy Castle signing key and downloads](https://www.bouncycastle.org/download/bouncy-castle-java/) · [Published artifact and signature](https://repo.maven.apache.org/maven2/org/bouncycastle/bcprov-jdk18on/1.87/) · [0.8.0 baseline release](https://github.com/g3orgs/CryptoCR/releases/tag/v0.8.0)

These checks cover the identified source, build artifacts and archive behaviour. AES-GCM is supplied by the device’s Android crypto provider. The GCM tag cannot attest to the integrity of the installed app, the operating system or the identity of the archive creator. Anyone who knows the password can create another valid archive. The APK signature and published APK checksum are separate checks for the app download. [Verify APK signatures](https://developer.android.com/tools/apksigner)

The implementation has not received an independent security audit. For important backups, test the full recovery and keep another copy.
