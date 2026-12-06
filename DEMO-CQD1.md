# CQD1: unverschlüsselter Druck- und Scantest

**Deutsch** · [English](DEMO-CQD1.en.md)

**CQD1 ist kein Backupformat.** Jeder mit dem Ausdruck oder PDF kann den Text ohne Kennwort lesen. Nur erfundene oder ausdrücklich harmlose Daten verwenden. Die getrennten Archivformate CQR1 und CQR2 verwenden Verschlüsselung. Für einen schnellen Test des aktuellen verschlüsselten Ablaufs gibt es in der App **demo.txt erzeugen**. [Aktuelle Nutzeranleitung](README.md)

Der Test nimmt eine UTF-8-Textdatei, teilt ihre unveränderten Bytes in Blöcke von 432 Byte, erzeugt QR-Codes auf A4 und setzt sie in beliebiger Scan-Reihenfolge wieder zusammen. Nach dem letzten Code prüft die App die ersten acht Bytes des SHA-256-Prüfwerts und zeigt den Originaltext an. Die App speichert den rekonstruierten Text in dieser Version nicht als Datei.

## Frame

Jeder QR-Code enthält genau 694 ASCII-Zeichen im QR-Alphanumerik-Modus (Version 20, Fehlerkorrektur Q):

`CQD1` + `ID` + `G` + `I` + `K` + `0` + `L` + `CRC` + `PAYLOAD` + `END`

Die Feldpositionen und Base45-Kodierung entsprechen [QR-FORMAT-v1.md](QR-FORMAT-v1.md). `ID` sind die ersten acht SHA-256-Bytes der **Originaldatei**, in Hex. `L` ist deren Bytezahl. Es gibt keine Reserveblöcke; bis zu sechs Datenblöcke bilden eine Gruppe. Der letzte Block wird für den QR-Code auf 432 Byte ergänzt. Die Ergänzung ist eine Folge von SHA-256(`Originalbytes || Zähler als 4-Byte-Big-Endian`) mit Zähler 0, 1, …; nach dem Zusammensetzen werden nur die ersten `L` Bytes behalten. Der CRC umfasst die ersten 35 ASCII-Zeichen und die 432 rohen Blockbytes.

Die Demo nutzt QR-Maske 1. Sie vermeidet einen bei diesem Testbild beobachteten Erkennungsfehler der verwendeten QR-Bibliothek. Alle acht Codes des Referenz-PDFs wurden aus einer 300-dpi-Rasterung mit ZXing 3.5.3 dekodiert.

## Testen

Mit den Python-Paketen `reportlab` und `segno` erzeugt dieser Befehl im Projektverzeichnis das Beispiel-PDF und die dazugehörige Textdatei.

```bash
python3 tests/make_demo.py
```

1. Die erzeugte Datei `output/pdf/CryptoQR_Demo_8_Codes_A4.pdf` bei 100 % auf A4 drucken.
2. In der aktuellen App unter **Entschlüsseln** auf **QR-Codes fortlaufend scannen** tippen. In der historischen Version 0.2.0 hieß die Aktion „Demo-QR-Code scannen“.
3. Alle acht Codes in beliebiger Reihenfolge scannen. Doppelte Scans werden ignoriert. Mit **Fertig** zur App zurückkehren.
4. Nach erfolgreicher Prüfsummenprüfung den angezeigten Text mit der erzeugten Datei `output/demo/CryptoQR_Demo_Original.txt` vergleichen.

Ohne Kamera **PDF oder Bilder wählen** antippen und das Demo-PDF direkt öffnen. Auch einzelne QR-Fotos oder eine Textdatei mit kopierten CQD1-Frames sind möglich. Die Verarbeitung bleibt lokal auf dem Gerät. Frühere Versionen boten zusätzlich die Einzelaufnahme mit der Systemkamera und einen Export für unverschlüsselte Demo-PDFs. Die aktuelle Android-App exportiert verschlüsselte QR-PDFs.

Für einen Klartext-Test mit einer eigenen harmlosen UTF-8-Datei folgenden Befehl verwenden. Der Generator unterstützt 6, 8, 10 oder 12 Codes je A4-Seite. Der Demotest ist auf drei Druckseiten begrenzt. Ein echter Druck- und Kameratest erfordert physische Geräte.

```bash
python3 tests/make_demo.py --input meine-testdatei.txt --output mein-demo.pdf --codes-per-page 8
```
