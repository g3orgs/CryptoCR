# CryptoQR CQR2: QR-Transport und Füllbytes

**Deutsch** · [English](QR-FORMAT-v2.en.md)

Status: versionierte **Testformatspezifikation**, noch nicht mit verschiedenen Druckern und Kameras vollständig validiert.

CQR2 verwendet die [CQR1-QR-Struktur](QR-FORMAT-v1.md) unverändert: QR-Version 20 Q, 694 alphanumerische ASCII-Zeichen, 432 rohe Bytes pro Block, Gruppen zu höchstens sechs Datenblöcken, null bis zwei Reserveblöcke über GF(256), Archivkennung, CRC-32, Base45 und `END` an denselben Zeichenpositionen. Die einzigen Änderungen sind:

1. Das vierstellige Frame-Magic an Position 0–3 lautet `CQR2`. Das Frame darf nur ein CQR2-Archiv transportieren. Ein Sammler mischt CQR1- und CQR2-Frames nicht.
2. Der letzte, teilweise gefüllte **Datenblock** wird rechts mit frischen Zufallsbytes bis auf 432 Bytes ergänzt. Die Füllbytes werden vor Base45, CRC und Reserveberechnung eingefügt. Sie verändern die Archivbytes nicht: Der Decoder setzt die Blöcke zusammen und behält exakt die im Frame-Feld `L` angegebene Archivlänge. Die überzähligen Füllbytes werden verworfen. Ist der letzte Block vollständig, gibt es keine Füllbytes.

Die Zufallsfüllung ersetzt das auffällige wiederholte Zeichenmuster eines nullgefüllten letzten QR-Codes. Sie ist **keine zusätzliche Verschlüsselung** und trägt keine Nutzdaten. Der Archivinhalt einschließlich Dateiname bleibt durch AES-GCM geschützt; CRC und Reserve dienen nur der Papierübertragung. Alte CQR1-Frames behalten ihre vorgeschriebene Nullfüllung und werden unverändert dekodiert.

Auf einem CQR2-Ausdruck stehen die Kryptoparameter aus [KRYPTOFORMAT-v2.md](KRYPTOFORMAT-v2.md) und die Formatkennung. Die eigentliche Dateibezeichnung bleibt verschlüsselt und erscheint nicht als Klartext auf dem Blatt.
