# CQD1: unverschlüsselter Druck- und Scantest

**CQD1 ist kein Backupformat.** Jeder mit dem Ausdruck oder PDF kann den Text ohne Kennwort lesen. Nur erfundene oder ausdrücklich harmlose Daten verwenden. Das getrennte CQR1-Archivformat bleibt verschlüsselt.

Der Test nimmt eine UTF-8-Textdatei, teilt ihre unveränderten Bytes in Blöcke von 432 Byte, erzeugt QR-Codes auf A4 und setzt sie in beliebiger Scan-Reihenfolge wieder zusammen. Nach dem letzten Code prüft die App SHA-256 und zeigt den Originaltext an. Die App speichert den rekonstruierten Text in dieser Version nicht als Datei.

## Frame

Jeder QR-Code enthält genau 694 ASCII-Zeichen im QR-Alphanumerik-Modus (Version 20, Fehlerkorrektur Q):

`CQD1` + `ID` + `G` + `I` + `K` + `0` + `L` + `CRC` + `PAYLOAD` + `END`

Die Feldpositionen und Base45-Kodierung entsprechen [QR-FORMAT-v1.md](QR-FORMAT-v1.md). `ID` sind die ersten acht SHA-256-Bytes der **Originaldatei**, in Hex. `L` ist deren Bytezahl. Es gibt keine Reserveblöcke; bis zu sechs Datenblöcke bilden eine Gruppe. Der letzte Block wird für den QR-Code auf 432 Byte ergänzt. Die Ergänzung ist eine Folge von SHA-256(`Originalbytes || Zähler als 4-Byte-Big-Endian`) mit Zähler 0, 1, …; nach dem Zusammensetzen werden nur die ersten `L` Bytes behalten. Der CRC umfasst die ersten 35 ASCII-Zeichen und die 432 rohen Blockbytes.

Die Demo nutzt QR-Maske 1. Sie vermeidet einen bei diesem Testbild beobachteten Erkennungsfehler der verwendeten QR-Bibliothek. Alle acht Codes des ausgelieferten PDFs wurden aus einer 300-dpi-Rasterung mit ZXing 3.5.3 dekodiert.

## Testen

1. [Demo-PDF](output/pdf/CryptoQR_Demo_8_Codes_A4.pdf) bei 100 % auf A4 drucken.
2. Android-App 0.2.0 installieren und „Demo-QR-Code scannen“ antippen.
3. Alle acht Codes scannen; Reihenfolge und doppelte Scans sind egal.
4. Die App zeigt „Vollständig“ und den Text aus [Demo-Original](output/demo/CryptoQR_Demo_Original.txt).

Ohne Kamera: In der App „QR-Bild, PDF oder Textdatei importieren“ wählen und das Demo-PDF direkt öffnen. Auch einzelne QR-Fotos oder eine Textdatei mit kopierten CQD1-Frames sind möglich. Alternativ kann „QR-Code mit Systemkamera fotografieren“ jeden Code einzeln aufnehmen. Die Verarbeitung bleibt lokal auf dem Gerät.

Eigene UTF-8-Textdateien lassen sich in der App wählen und über „Demo-PDF aus gewählter Datei erstellen“ als PDF speichern. Die App zeigt die dafür nötige Seitenzahl getrennt von der CQR1-Vorschau. Der Demotest ist auf drei Druckseiten begrenzt. Alternativ unter Linux:

```bash
python3 tests/make_demo.py --input meine-testdatei.txt --output mein-demo.pdf --codes-per-page 8
```

Für diesen Python-Weg werden `reportlab` und `segno` benötigt. Die echte Papier- und Kamerarunde bleibt ein Gerätetest; ein Android-Gerät steht in der Build-Umgebung nicht zur Verfügung.
