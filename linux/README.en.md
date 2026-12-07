# CryptoQR for Linux

[Deutsch](README.md) · **English**

Start the x86_64 AppImage in a terminal. It includes Java and the webcam helper. Processing takes place offline.

```bash
chmod +x CryptoQR-Linux-0.10.0.AppImage
./CryptoQR-Linux-0.10.0.AppImage
```

To run the AppImage without FUSE, prefix the command with `APPIMAGE_EXTRACT_AND_RUN=1`. PDFBox uses the system font libraries. On a minimal Debian or Ubuntu installation, install `libfontconfig1` and `fonts-liberation`.

The home screen shows a centered “CryptoQR” wordmark in the FIGlet Big font. It switches to a single line when space is limited. Press **F1** for Encrypt, **F2** for Restore, or **F3** for Settings. In narrow terminals, status appears below the actions.

- **Encrypt** opens the file or text workflow. **Use clipboard text** imports text including tabs and line breaks. Set the A4 grid and redundancy, check the print layout, and export the encrypted QR PDF.
- **Restore** collects QR codes from PDFs, images, and a Linux webcam. Camera scanning requires access to the selected V4L2 device. Common USB webcams with MJPEG or YUYV output are supported.
- In **Settings**, choose the language, color theme, and output folder. Use Tab and the arrow keys to navigate the controls. Press F10 to quit. The desktop clipboard requires `wl-clipboard` on Wayland or `xclip` on X11.

The Linux and Android apps share the archive implementation. They can open each other's CQR2 PDFs and read existing CQR1 archives.

## Develop and build

From the repository root, use JDK 17 and a C compiler for Linux. The existing Gradle wrapper is sufficient. The Linux tasks do not require the Android SDK.

```bash
bash android/gradlew -p linux check
bash android/gradlew -p linux installDist
./linux/build/install/cryptoqr/bin/cryptoqr
```

To package on x86_64, also provide `appimagetool`, `desktop-file-validate`, and `mksquashfs`. Set `APPIMAGETOOL` to use a local copy of the tool. Set `APPIMAGETOOL_RUNTIME_FILE` to use an existing AppImage runtime.

```bash
bash linux/packaging/build-appimage.sh
```

The AppImage and its SHA-256 checksum are in `linux/build/appimage/`. Java dependencies are shipped as separate JARs. Lanterna 3.1.3 is licensed under LGPL-3.0. The AppImage includes license texts and the Lanterna sources in `usr/share/cryptoqr/sources/`. After running `--appimage-extract`, you can replace the Lanterna JAR in `usr/lib/cryptoqr/` with a compatible version. [Lanterna source](https://github.com/mabe02/lanterna)

## Releases

The [build workflow](../.github/workflows/desktop-release.yml) reads the version from the Android build. A `v<versionName>` tag builds and tests Android and Linux, then publishes the signed APK, AppImage, and their checksums in the same GitHub release. Update the Android version and both top-level READMEs before tagging.

GitHub Actions uses the `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` secrets for signing. The signing key must match the one used for existing APKs for users to install updates.

For local signing, a release branch such as `release/v0.10.0` can carry the signed APK at `.release/CryptoQR-Android-0.10.0.apk`. The workflow checks the application ID, version, and signature and tags the corresponding source commit on `main`.
