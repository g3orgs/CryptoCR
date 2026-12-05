# CryptoQR

Offline-Projekt für ein offenes, verschlüsseltes Papierarchiv mit QR-Codes. Dieses Repository enthält derzeit **Spezifikation und öffentliche Testdaten**, noch keine produktiv nutzbare App.

## Spezifikationsstand

- [Gesamtentwurf](FORMAT-ENTWURF.md): Ablauf, Druck und Wiederherstellung.
- [CQR1-Kryptokern](KRYPTOFORMAT-v1.md): bytegenaues Archivformat.
- [Eingefrorene Testvektoren](vectors/cqr1-v1.json): ausschließlich erfundene Daten mit festen Salt- und Nonce-Werten.

Die Vektoren lassen sich mit `python3 tests/cqr1_vectors.py check` prüfen. Dafür ist Python 3 mit `cryptography` und Argon2id-Unterstützung nötig. `generate` überschreibt die eingefrorenen Vektoren und ist nur bei einer bewussten Formatänderung vorgesehen.

**Keine echten Zugangsdaten, Kennwörter oder unverschlüsselten Exporte in dieses Repository aufnehmen.** Der Entwurf ist nicht sicherheitsgeprüft und darf noch nicht als einziges Notfall-Backup verwendet werden.

Der erste Git-Tag `spec-v0.1.0` bezeichnet den versionierten **Entwurf**, keine Sicherheitsfreigabe. Ein Remote ist nicht eingerichtet.
