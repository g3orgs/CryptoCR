# CryptoQR 0.10.0

[Anleitung auf Deutsch](README.md) · **English guide**

CryptoQR backs up text or a small file on paper. It encrypts the content with your password and creates an A4 PDF of QR codes. To recover it, open the PDF or scan the codes in the app. Both steps work offline.

**[Published releases](https://github.com/g3orgs/CryptoCR/releases)** · Android requires version 8.0 or later. Starting with CryptoQR 0.10.0, each release includes the signed Android APK and the x86_64 Linux AppImage with their SHA-256 checksums.

CryptoQR can also be built as a full-screen Linux terminal app. The [Linux guide](linux/README.en.md) covers controls, AppImage packaging, and shared releases.

## Scan a demo message from your screen

In **CryptoQR 0.9.0 or later**, open **Decrypt → Scan QR codes with the camera**. Scan this code. The password prompt opens automatically. The public **demo password** is `Hallo-CryptoQR`.

<img src="Doku/demo/CryptoQR-Demo.png" width="420" alt="Scannable encrypted CryptoQR demo message">

If you are reading on the same phone, [download the demo PDF](Doku/demo/CryptoQR-Demo.pdf) and open it with **Choose a PDF or images**. Enter the password to see this German message in the editor:

> Hallo von CryptoQR!<br>
> Du hast diesen Text aus einem QR-Code entschlüsselt.

To encrypt your own message, open **Encrypt** and type or paste the text in the editor. After decryption you can edit, copy or export the result as a text file. If you select a file as the source, CryptoQR restores it as a file.

<img src="design/CryptoQR-Home-Dark.en.png" width="300" alt="CryptoQR 0.8.1 in dark mode, with Encrypt, Decrypt, theme and settings controls">

## Try it in two minutes

1. Open **Encrypt → Create demo.txt**. The first time, choose an output folder. CryptoQR saves the sample there and selects it for you. To use your own file, tap **Select file**.
2. Tap the **A4 print preview** to see how the pages will look. You can keep the default settings for this trial.
3. Tap **Create encrypted QR PDF**, enter a password and confirm it. Tap the eye to check what you typed. A hint reminds you when the password contains several symbols or spaces at either end. Once the PDF has been saved, a green dot below the button marks success. The message shows the folder and actual filename, such as `CryptoQR-CQR2.pdf`. Keep your password separately. You need it to recover the file.
4. Go back, open **Decrypt → Choose a PDF or images** and select the PDF you just made. CryptoQR asks for the password when it has enough codes.
5. Enter the same password. The result confirms AES-GCM authentication and shows the save location. This tells you the archive passed the check with your password and the file was saved. If `demo.txt` already exists, the restored file gets a free name such as `demo (1).txt`. You can open both to compare them.

## Language and output folder

Open **Settings → Language** to choose German or English. With **System default**, CryptoQR uses the first supported language in your device preferences. If none matches, it uses German. The language also applies to newly generated PDFs. Settings shows the same output folder you chose on first use. QR PDFs, restored files, the demo and exported diagnostic logs all use this folder. From Android 11, Android restricts granting access to the entire Downloads directory through the folder picker. You can choose a subfolder such as `Download/CryptoQR`. [Android directory access restrictions](https://developer.android.com/training/data-storage/shared/documents-files#access-restrictions)

## Make a paper backup

Print on A4 at **actual size (100%)**. To restore, open **Decrypt → Scan QR codes with the camera** and point the camera at each code. You can scan them in any order. Each PDF page includes a clickable GitHub link with an address you can read on paper.

- **A4 grid** sets the number of columns and rows. The preview shows the printed QR size in millimetres and the number of pages. If using four columns, try a print on your own printer first.
- **Redundancy** adds spare codes. With **1 per group**, any one code in that group can be lost. With **2 per group**, two can be lost. Choose **None** if you want to print only data codes and can keep all of them. A file that fits in one data code produces a single QR code when spares are off.

## What does my password protect?

The QR codes contain the encrypted file contents. New archives also encrypt the original filename. Anyone can view and print the PDF. Anyone who has a copy can try passwords offline. Use a long, random password, kept separately from the printout. There is no password reset.

If authentication fails, the error stays below the action. An incorrect password and altered encrypted data can produce the same error. Use the eye to check special characters and spaces. If the password is correct, try another copy of the PDF or printout.

The source and restored files are readable in their respective folders. CryptoQR supports up to 1,000,000 input bytes and 50 print pages. The source code is public and the app has not had an independent security audit. For important files, keep another backup and test that you can restore it.

## Documentation and source

| Deutsch | English |
| --- | --- |
| [Verschlüsselung und Wiederherstellung](Doku/Kryptografie.md) | [Encryption and recovery](Doku/Cryptography.en.md) |
| [Lizenzen und Drittkomponenten](Doku/Lizenzen.md) | [Licenses and third-party components](Doku/Licenses.en.md) |
| [App bauen und testen](android/README.md) | [Build and test the app](android/README.en.md) |

- [Current CQR2 archive format](KRYPTOFORMAT-v2.en.md) and [QR transport](QR-FORMAT-v2.en.md).
- [Earlier CQR1 archive format](KRYPTOFORMAT-v1.en.md), [CQR1 QR codes](QR-FORMAT-v1.en.md) and the [historical CQD1 plaintext demo](DEMO-CQD1.en.md).
- [Public CQR2 test vectors](vectors/cqr2-v1.json) and [CQR1 vectors](vectors/cqr1-v1.json).
- [Original architecture proposal](FORMAT-ENTWURF.en.md).

## License

The project's own CryptoQR code is licensed under the **Apache License 2.0**. It permits use, modification and redistribution, including commercial use. Redistribution conditions include retaining license and copyright notices and marking changed files. Third-party components retain their respective licenses. You can read the texts and notices offline under **Settings → About CryptoQR → Licenses**. [Project license](LICENSE) · [Third-party components and license texts](Doku/Licenses.en.md)
