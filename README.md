# CryptoQR

Offline-Projekt für ein offenes, verschlüsseltes Papierarchiv mit QR-Codes. Dieses Repository enthält derzeit **Spezifikation und öffentliche Testdaten**, noch keine produktiv nutzbare App.

## Spezifikationsstand

- [Gesamtentwurf](FORMAT-ENTWURF.md): Ablauf, Druck und Wiederherstellung.
- [CQR1-Kryptokern](KRYPTOFORMAT-v1.md): bytegenaues Archivformat.
- [QR-Transport](QR-FORMAT-v1.md): Blockformat, Reserve und Seitenzahl.
- [Eingefrorene Testvektoren](vectors/cqr1-v1.json): ausschließlich erfundene Daten mit festen Salt- und Nonce-Werten.

Die Vektoren lassen sich mit `python3 tests/cqr1_vectors.py check` prüfen. Dafür ist Python 3 mit `cryptography` und Argon2id-Unterstützung nötig. `generate` überschreibt die eingefrorenen Vektoren und ist nur bei einer bewussten Formatänderung vorgesehen.

Die Reservegleichungen des QR-Entwurfs lassen sich mit `python3 tests/qr_parity_check.py` für alle Verlustmuster mit bis zu zwei fehlenden Codes je Gruppe prüfen. Der Druck- und Scanversuch steht noch aus.

Drei A4-Testseiten mit 8, 10 und 12 dicht gefüllten, **synthetischen** QR-Codes lassen sich mit `tests/make_print_tests.py` und ReportLab erzeugen. Die fertigen PDFs liegen unter `output/pdf/` und sind bewusst nicht Teil des Git-Repositories. Sie sind reine Druck- und Scanproben, **keine gültigen verschlüsselten Backups**.

Der geplante Linux-Referenzdecoder soll neben kopierten QR-Texten auch Bilddateien und gescannte PDF-Seiten direkt auswerten. Dafür ist keine Webcam nötig.

Nach dem Referenzdecoder ist Android die nächste App-Plattform und kann lokal getestet werden. iOS ist auf Wunsch des Nutzers vorerst zurückgestellt, weil kein eigener Mac für Build und Signierung vorhanden ist. Das offene Format bleibt später auch für iOS nutzbar.

**Keine echten Zugangsdaten, Kennwörter oder unverschlüsselten Exporte in dieses Repository aufnehmen.** Der Entwurf ist nicht sicherheitsgeprüft und darf noch nicht als einziges Notfall-Backup verwendet werden.

Git-Tags `spec-v0.1.0` (Kryptokern) und `spec-v0.2.0` (QR-Transportentwurf) markieren versionierte **Entwürfe**, keine Sicherheitsfreigaben. Ein Remote ist nicht eingerichtet.
