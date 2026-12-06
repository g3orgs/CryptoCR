# CryptoQR CQR2 für Dateien und eingefügten Text

**Deutsch** · [English](KRYPTOFORMAT-v2.en.md)

Status: versionierte **Testformatspezifikation**. CQR2 erweitert CQR1 um den ursprünglichen Dateinamen oder eine Kennung für direkt eingegebenen Text. Es ist noch nicht unabhängig sicherheitsgeprüft.

## Archivbytes

`Archiv = Header[48] || Ciphertext || GCM-Tag[16]`

Der Header hat dieselben Feldoffsets wie [CQR1](KRYPTOFORMAT-v1.md), mit folgenden Werten:

| Offset | Länge | Wert |
| ---: | ---: | --- |
| 0 | 4 | ASCII `CQR2` |
| 4 | 1 | Formatversion `02` |
| 5–7 | 3 | Je `01`: zlib/DEFLATE, Argon2id v0x13, AES-256-GCM |
| 8–19 | 12 | Big endian: 65536 KiB, 3 Durchläufe, 4 Lanes |
| 20–35 | 16 | Frischer zufälliger Salt |
| 36–47 | 12 | Frischer zufälliger GCM-Nonce |

Die unveränderten 48 Headerbytes sind die AES-GCM-AAD. Argon2id leitet aus dem nach NFC normalisierten und UTF-8-kodierten Masterkennwort einen 32-Byte-Schlüssel ab. Der GCM-Tag ist 16 Byte lang. Salt und Nonce werden bei jedem Export neu erzeugt. Wie bei CQR1 wird zuerst komprimiert und dann die **gesamte** Nachricht einmal authentifiziert verschlüsselt.

## Verschlüsselter Klartext

`OriginalLänge[8] || NameLänge[2] || NameUtf8[NameLänge] || zlib-Stream`

Alle Ganzzahlen sind unsigned big endian. `OriginalLänge` bezeichnet ausschließlich die Zahl der unkomprimierten Nutzbytes. Für Dateien liegt `NameLänge` zwischen 1 und 255 und zählt UTF-8-Bytes des Dateinamens. Der Name wird als vom Android-Dateianbieter gemeldeter **reiner Dateiname** gespeichert: keine Pfadtrennzeichen, keine Steuerzeichen, weder `.` noch `..`. Seine Unicode-Schreibweise wird unverändert bewahrt. Der Inhalt wird bytegenau wiederhergestellt, unabhängig davon, ob er Text oder Binärdaten ist.

Bei direkt eingegebenem oder eingefügtem Text ist `NameLänge = 0`. Der zlib-Stream beginnt bei Offset 10 und enthält Text in streng gültigem UTF-8. Zeilenenden und Unicode-Schreibweise bleiben erhalten. Decoder zeigen den Text zum Kopieren an und bieten einen optionalen Export an. Auch eine kleine .txt-Datei bleibt durch ihren gespeicherten Namen als Datei erkennbar.

Ein Decoder muss nach erfolgreicher GCM-Prüfung einen vorhandenen Namen als gültiges UTF-8 lesen, die Namensregeln prüfen und genau einen vollständigen zlib-Stream ohne nachfolgende Bytes dekomprimieren. Die dekomprimierte Länge muss `OriginalLänge` entsprechen. Bei falschem Kennwort oder verändertem Archiv darf weder Name noch Inhalt ausgegeben werden.

Die Archivlänge beträgt `74 + NameLänge + zlib-Länge` Byte. Damit bleibt die Druckseitenzahl nach Dateiauswahl vor der Kennworteingabe berechenbar. Für das aktuelle Android-Testprofil gilt weiterhin ein Limit von 1.000.000 ursprünglichen Dateibytes.

## Kompatibilität und Prüfwerte

CQR1 bleibt unverändert und lesbar; es enthält keinen Dateinamen und wird als Datei wiederhergestellt. Ältere CQR2-Decoder, die ausschließlich Namenslängen von 1 bis 255 erlauben, lehnen das neue Textprofil ab. Die [CQR2-Testvektoren](vectors/cqr2-v1.json) enthalten einen Unicode-Textnamen, einen binären Dateifall und einen eingefügten Text ohne Dateinamen. Feste Salt- und Nonce-Werte darin sind ausschließlich Testdaten. Die Referenzprüfung erfolgt mit `python3 tests/cqr2_vectors.py check`; `tests/check_android_vectors.py` vergleicht die Android-Java-Implementierung mit diesen unabhängig erzeugten Vektoren.
