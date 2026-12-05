# CryptoQR

Offline-Projekt für ein offenes, verschlüsseltes Papierarchiv mit QR-Codes. Dieses Repository enthält **Spezifikation, öffentliche Testdaten und eine Android-Testimplementierung**. Es gibt noch keine sicherheitsgeprüfte Produktiv-App.

## Spezifikationsstand

- [Gesamtentwurf](FORMAT-ENTWURF.md): Ablauf, Druck und Wiederherstellung.
- [CQR1-Kryptokern](KRYPTOFORMAT-v1.md): bytegenaues Archivformat.
- [QR-Transport](QR-FORMAT-v1.md): Blockformat, Reserve und Seitenzahl.
- [Eingefrorene Testvektoren](vectors/cqr1-v1.json): ausschließlich erfundene Daten mit festen Salt- und Nonce-Werten.

Die Vektoren lassen sich mit `python3 tests/cqr1_vectors.py check` prüfen. Dafür ist Python 3 mit `cryptography` und Argon2id-Unterstützung nötig. `generate` überschreibt die eingefrorenen Vektoren und ist nur bei einer bewussten Formatänderung vorgesehen.

Die Reservegleichungen des QR-Entwurfs lassen sich mit `python3 tests/qr_parity_check.py` für alle Verlustmuster mit bis zu zwei fehlenden Codes je Gruppe prüfen. Die Druckdichteproben mit 8, 10 und 12 Codes wurden auf Papier gescannt; der verschlüsselte Druck- und Scanweg muss noch auf dem Nutzergerät geprüft werden.

Drei A4-Testseiten mit 8, 10 und 12 dicht gefüllten, **synthetischen** QR-Codes lassen sich mit `tests/make_print_tests.py` und ReportLab erzeugen. Die fertigen PDFs liegen unter `output/pdf/` und sind bewusst nicht Teil des Git-Repositories. Sie sind reine Druck- und Scanproben, **keine gültigen verschlüsselten Backups**.

Der [CQD1-Demotest](DEMO-CQD1.md) erzeugt aus einer UTF-8-Textdatei ein **unverschlüsseltes** PDF und stellt den Text in der Android-App aus ungeordneten Scans wieder her. Ein mitgeliefertes Beispiel enthält acht Codes auf einer A4-Seite. Für eigene Test-PDFs benötigt das Python-Skript `reportlab` und `segno`.

Der geplante Linux-Referenzdecoder soll neben kopierten QR-Texten auch Bilddateien und gescannte PDF-Seiten direkt auswerten. Dafür ist keine Webcam nötig.

Android wurde bereits als erste App-Plattform begonnen; der Linux-Referenzdecoder bleibt für die unabhängige Formatprüfung vorgesehen. iOS ist auf Wunsch des Nutzers vorerst zurückgestellt, weil kein eigener Mac für Build und Signierung vorhanden ist. Das offene Format bleibt später auch für iOS nutzbar.

## Android-Prototyp

Der [Android-Quellcode](android/README.md) enthält jetzt CQR1-Verschlüsselung und -Entschlüsselung für `.cqr`-Dateien und QR-PDFs. Die App nutzt Argon2id und AES-256-GCM, gibt CQR1-QR-Blöcke mit wählbarer Reserve aus und kann sie aus Kamera, Bildern, PDFs oder kopiertem Text wieder zusammensetzen. CQD1 bleibt als ausdrücklich unverschlüsselter Demotest erhalten. Die Debug-APK wird unter `output/apk/` abgelegt und ist bewusst nicht Teil des Git-Repositories.

**Keine echten Zugangsdaten, Kennwörter oder unverschlüsselten Exporte in dieses Repository aufnehmen.** Die neue Implementierung ist nicht unabhängig sicherheitsgeprüft und darf noch nicht als einziges Notfall-Backup verwendet werden.

Git-Tags `spec-v0.1.0` (Kryptokern) und `spec-v0.2.0` (QR-Transportentwurf) markieren versionierte **Entwürfe**, keine Sicherheitsfreigaben. Ein Remote ist nicht eingerichtet.
