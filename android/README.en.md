# Build and test CryptoQR

[Deutsch](README.md) · **English**

This prototype exports one file, including its original name, to a password-protected CQR2 archive carried by QR codes in a PDF. It can import encrypted CQR2 and CQR1 codes from the camera, PDFs, images and text files containing QR frames. Text entered or pasted in the app opens in a text window after decryption. You can edit it, copy it or export it to a text file. You can scan the codes in any order. Depending on the selected redundancy, each group can be recovered with zero, one or two codes missing. Old CQD1 plaintext test frames use a separate decoder. Both PDF export and import are limited to 50 pages. The [CryptoQR 0.10.0 user guide](../README.en.md) describes the current app. No independent audit has been completed.

## Build

Use JDK 17 or a compatible newer JDK, Android SDK Platform 36 and Build Tools 36.0.0. The project includes the Gradle 9.6.0 wrapper and uses Android Gradle Plugin 9.5.3. Set `ANDROID_HOME` to your SDK. Run these commands from the `android` directory.

```bash
bash gradlew assembleDebug
bash gradlew :app:testDebugUnitTest
```

The APK is written to `app/build/outputs/apk/debug/`. The JUnit/Robolectric tests run on the build machine. The executable Java format-vector checks are separate. From the repository root, run `python3 tests/check_android_vectors.py /path/to/bcprov.jar /path/to/jdk`.

To check the shared core's page estimates with a JDK, run the following from the Android directory.

```bash
javac -d /tmp/cryptoqr-check \
  ../core/src/main/java/org/cryptoqr/core/PrintGrid.java \
  ../core/src/main/java/org/cryptoqr/core/PageEstimator.java \
  ../core/src/check/java/org/cryptoqr/core/PageEstimatorCheck.java
java -cp /tmp/cryptoqr-check org.cryptoqr.core.PageEstimatorCheck
```

## Historical builds

These milestones describe earlier builds. The current controls and storage behaviour are in the [user guide](../README.en.md).

| Version | Change |
| --- | --- |
| Early preview | CompressionSizer counted compressed bytes without saving compressed plaintext. The old CQD1 demo PDF carried plaintext. Python and Java shared eight example frames that also decoded from a 300 dpi rendering with ZXing 3.5.3. |
| 0.2.2–0.2.3 | Camera fallback and PDF sampling addressed early Android 16 scanner exits. Home, file preparation and import got separate screens. |
| 0.3.0–0.3.1 | CQR1 added Argon2id with Bouncy Castle 1.87 and Android AES-GCM. Three reference archives matched byte for byte. Text and binary recovery used fallback extensions because CQR1 did not store filenames. |
| 0.4.0–0.4.1 | CQR2 added the authenticated original filename and random padding in the final QR block. Continuous scanning deduplicated codes within and across sessions. |
| 0.4.2–0.4.4 | File-picker state survived activity recreation. Diagnostics recorded versions and processing steps, and later included saved Java crash reports. A temporary encrypted recovery file supported the old output picker. |
| 0.4.5–0.4.6 | Android Keystore generated its own IV for the temporary file, fixing a Pixel provider error. Compact screens and an automatic password prompt followed. |
| 0.5.0–0.5.1 | One user-granted document-tree folder became the destination for exports, recovered files and diagnostics. Duplicate names gained counters. Plaintext PDF creation and the still-camera option were removed. PDF import started with an empty collection, and the standalone CQR file picker was removed. Generated PDFs are ordinary PDFs without a PDF/A conformance claim. |

## Maintain languages and documentation

Add a locale to `app/src/main/res/xml/locale_config.xml` and supply the translated strings, plurals and arrays in `values-<language>`. The app and Android’s language settings use the same list. Check the print labels with the embedded font when adding a script. Keep the German and English guides in the same change when a workflow, format or release changes. Use `CryptoQR <version>` for the release title and both README headings. Link each versioned download to its matching release tag. Update both screenshots when the home screen changes. The GitHub documentation check validates language links, local references and release versions. From the repository root, run `python3 tests/check_documentation.py`.

The **Archive integrity** GitHub check downloads the Bouncy Castle JAR declared in Gradle, verifies its SHA-256 against the value checked against the publisher’s signature, and runs the CQR1/CQR2 vectors and tampering cases. When updating this library, verify the new publisher signature and update the digest and bundled license notices. [Workflow](../.github/workflows/archive-integrity.yml)

The repository includes Gradle Wrapper 9.6.0 for building the app. It is licensed under Apache 2.0. The launch script contains its copyright notice, and the wrapper JAR contains its license in `META-INF/LICENSE`. JUnit and Robolectric are included for tests through `testImplementation`. The [APK license inventory](../Doku/Licenses.en.md) lists the components shipped to users.
