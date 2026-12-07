# CryptoQR für Linux

**Deutsch** · [English](README.en.md)

Starte das x86_64-AppImage aus einem Terminal. Es bringt Java und den Webcam-Helfer mit. Die Verarbeitung läuft offline.

```bash
chmod +x CryptoQR-Linux-0.10.0.AppImage
./CryptoQR-Linux-0.10.0.AppImage
```

Wenn dein System AppImages ohne FUSE ausführen soll, setze `APPIMAGE_EXTRACT_AND_RUN=1` vor den Aufruf. PDFBox verwendet die Schriftbibliotheken des Systems. Auf einer minimalen Debian- oder Ubuntu-Installation entsprechen sie den Paketen `libfontconfig1` und `fonts-liberation`.

Beim Start erscheint der zentrierte ASCII-Schriftzug „CryptoQR“ in der FIGlet-Schrift Big. Bei wenig Platz wechselt er auf eine Zeile. Mit **F1** wechselst du zu Verschlüsseln, mit **F2** zu Wiederherstellen und mit **F3** zu Einstellungen. Bei schmalen Terminals erscheint der Status unter den Aktionen.

- **Verschlüsseln** öffnet den Datei- oder Textworkflow. Mit **Text aus Zwischenablage** übernimmst du auch Tabulatoren und Zeilenumbrüche direkt als Textquelle. Lege A4-Raster und Ausfallschutz fest, prüfe die Druckaufteilung und speichere das verschlüsselte QR-PDF.
- **Wiederherstellen** sammelt QR-Codes aus PDFs, Bildern und einer Linux-Webcam. Für Kamerascans muss dein Benutzer Zugriff auf das gewählte V4L2-Gerät haben. Übliche USB-Webcams mit MJPEG- oder YUYV-Ausgabe werden unterstützt.
- In den **Einstellungen** lassen sich Sprache, Farbschema und Ausgabeordner ändern. Mit Tab und den Pfeiltasten wechselst du zwischen Bedienelementen. F10 beendet die Anwendung. Die Desktop-Zwischenablage benötigt `wl-clipboard` unter Wayland oder `xclip` unter X11.

Die Linux- und Android-Version verwenden gemeinsam die Archivlogik. CQR2-PDFs lassen sich zwischen beiden austauschen. Auch vorhandene CQR1-Archive können eingelesen werden.

## Entwickeln und bauen

Vom Repository-Stamm aus mit JDK 17 und einem C-Compiler für Linux. Der vorhandene Gradle-Wrapper genügt. Die Linux-Aufgaben benötigen kein Android SDK.

```bash
bash android/gradlew -p linux check
bash android/gradlew -p linux installDist
./linux/build/install/cryptoqr/bin/cryptoqr
```

Zum AppImage-Bau auf x86_64 zusätzlich `appimagetool`, `desktop-file-validate` und `mksquashfs` bereitstellen. `APPIMAGETOOL` kann auf die lokale Tool-Datei zeigen. Eine vorhandene AppImage-Runtime kann über `APPIMAGETOOL_RUNTIME_FILE` angegeben werden.

```bash
bash linux/packaging/build-appimage.sh
```

Unter `linux/build/appimage/` liegen AppImage und SHA-256-Prüfsumme. Die mitgelieferten Java-Abhängigkeiten bleiben als einzelne JARs erhalten. Lanterna 3.1.3 steht unter LGPL-3.0. Der AppImage-Inhalt enthält die Lizenztexte und die Lanterna-Quellen unter `usr/share/cryptoqr/sources/`. Nach `--appimage-extract` kann das Lanterna-JAR unter `usr/lib/cryptoqr/` durch eine kompatible Version ersetzt werden. [Lanterna-Quellcode](https://github.com/mabe02/lanterna)

## Releases

Der [Build-Workflow](../.github/workflows/desktop-release.yml) liest die Versionsnummer aus dem Android-Build. Ein Tag `v<versionName>` baut und prüft Android und Linux und veröffentlicht die signierte APK, das AppImage und beide Prüfsummen im selben GitHub-Release. Vor dem Tag müssen die Android-Version und beide Haupt-READMEs zum Release passen.

Zum Signieren verwendet GitHub Actions die Secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` und `ANDROID_KEY_PASSWORD`. Für installierbare Updates muss der Schlüssel zu den bereits veröffentlichten APKs passen.

Für eine lokale Signatur kann ein Release-Branch wie `release/v0.10.0` die signierte APK unter `.release/CryptoQR-Android-0.10.0.apk` enthalten. Der Workflow prüft Paketkennung, Version und Signatur und setzt den Release-Tag auf den zugehörigen Quellstand von `main`.
