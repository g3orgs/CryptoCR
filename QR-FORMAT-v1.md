# CryptoQR CQR1: QR-Transportschicht (Entwurf)

**Deutsch** · [English](QR-FORMAT-v1.en.md)

Status: genauer **Entwurf mit Android-Testimplementierung**, noch nicht mit verschlüsselten Ausdrucken und mehreren Kamera-Apps validiert. Diese Schicht transportiert die unveränderten Archivbytes aus [KRYPTOFORMAT-v1.md](KRYPTOFORMAT-v1.md). QR-Texte und Reserve sind keine zusätzliche Verschlüsselung.

## Kapazitätsentscheidung

Ein QR-Code der Version 20 mit Fehlerkorrektur **Q** hat 97 × 97 Module und fasst höchstens **702 Zeichen im QR-Alphanumerik-Modus**. Die CQR1-Transportschicht verwendet ausschließlich dessen Alphabet und keine ECI-Erweiterung. Ein Code enthält **432 Archiv- oder Reservebytes**. Daraus werden nach RFC 9285 genau 648 Base45-Zeichen; hinzu kommen 43 Zeichen Kopf und `END` mit 3 Zeichen. **Gesamt: 694 Zeichen**. Acht Zeichen Abstand zur normativen Obergrenze bleiben. Ein Erzeuger muss den Alphanumerik-Modus tatsächlich erzwingen und eine Überschreitung ablehnen.

Die Nutzlastgröße von 432 Byte ist für CQR1 fest. QR-Version 20 Q und die Druckgröße sind ein **Startprofil**; ob 6, 8, 10 oder 12 solcher Codes auf A4 zuverlässig gescannt werden können, muss mit realen Druckern und Handys geprüft werden. Eine höhere QR-Version kann mehr Daten speichern, produziert bei gleicher Druckfläche aber kleinere Module. Mehr Codes pro Blatt ändern die QR-Nutzlast pro Code nicht, sondern nur deren Druckgröße.

## Text pro QR-Code

Ein Frame besteht aus genau 694 ASCII-Zeichen ohne Zeilenumbruch:

`CQR1` + `ID` + `G` + `I` + `K` + `R` + `L` + `CRC` + `PAYLOAD` + `END`

| Zeichenposition | Länge | Feld | Darstellung |
| ---: | ---: | --- | --- |
| 0–3 | 4 | Magic | `CQR1` |
| 4–19 | 16 | `ID` | Erste 8 Bytes von SHA-256 über **alle Archivbytes**, als Großbuchstaben-Hex |
| 20–23 | 4 | `G` | Gruppenindex ab 0, Großbuchstaben-Hex |
| 24 | 1 | `I` | Blockindex in der Gruppe ab 0, Hex |
| 25 | 1 | `K` | Anzahl Datenblöcke der Gruppe, Hex (`1` bis `6`) |
| 26 | 1 | `R` | Anzahl Reserveblöcke der Gruppe, Hex (`0`, `1` oder `2`) |
| 27–34 | 8 | `L` | Länge des vollständigen CQR1-Archivs in Bytes, Hex (`00000048` bis `FFFFFFFF`) |
| 35–42 | 8 | `CRC` | CRC-32/ISO-HDLC über ASCII-Zeichen 0–34 **gefolgt von den 432 rohen Blockbytes**, Hex |
| 43–690 | 648 | `PAYLOAD` | RFC-9285-Base45 der 432 Blockbytes |
| 691–693 | 3 | Ende | `END` |

Alle Hexziffern sind großgeschrieben. Die `ID` ist eine kurze **Zuordnungskennung**, kein Echtheitsnachweis; nach dem Zusammensetzen wird sie neu berechnet. Das feste Layout braucht keine Trennzeichen. Der Parser sucht `CQR1`, liest genau 694 Zeichen und prüft feste Felder, Base45, `END` und CRC. Zwischen kopierten Frames sind Zeilenumbrüche erlaubt, **innerhalb** eines Frames dürfen Zeichen einschließlich Base45-Leerzeichen nicht verändert werden. Ob gewöhnliche QR-Apps die Base45-Leerzeichen beim Kopieren zuverlässig erhalten, ist ein eigener Praxistest; bei Problemen braucht CQR1 vor der Freigabe ein anderes, ebenso dichtes Alphabet.

Der CRC-Wert verwendet das übliche CRC-32/ISO-HDLC-Profil (Polynom `0x04C11DB7`, reflektierte Verarbeitung, Initialwert und finaler XOR-Wert jeweils `0xFFFFFFFF`). Er dient ausschließlich dazu, Scan- oder Kopierfehler früh zu erkennen. Ein Angreifer kann ihn neu berechnen; die kryptografische Prüfung erfolgt erst durch AES-GCM.

## Aufteilung und Reserve

Sei `L` die Archivlänge und `D = ceil(L / 432)` die Anzahl der Datenblöcke. Die Archivbytes werden ohne Lücken in 432-Byte-Blöcke geteilt. Nur der **letzte** Datenblock wird rechts mit Nullbytes aufgefüllt. Beim Wiederherstellen werden nach dem Zusammensetzen exakt `L` Bytes behalten. `L` muss mindestens 72 sein. Maximal 65.536 Gruppen sind darstellbar; größere Archive werden in dieser Version abgewiesen.

Je bis zu **sechs aufeinanderfolgende Datenblöcke** bilden eine Gruppe. `G` beginnt bei 0; `K` ist in jeder Gruppe außer der letzten 6 und in der letzten 1 bis 6. Für ein Archiv gilt ein einheitliches Reserveprofil:

| Bedienoption | `R` pro Gruppe | Wiederherstellung |
| --- | ---: | --- |
| Keine | 0 | Kein vollständig fehlender Code ersetzbar |
| 1 je Gruppe | 1 | Ein beliebiger Code je Gruppe darf fehlen |
| 2 je Gruppe | 2 | Zwei beliebige Codes je Gruppe dürfen fehlen |

Die Datenblöcke haben Indizes `I=0` bis `K−1`. Reserveblock `P0` hat `I=K`; bei `R=2` hat `P1` den Index `K+1`. Für jede Byteposition `j` gelten über `GF(256)`:

`P0[j] = D0[j] XOR D1[j] XOR ... XOR D(K−1)[j]`

`P1[j] = (1·D0[j]) XOR (2·D1[j]) XOR ... XOR (K·D(K−1)[j])`

Im Feld ist Addition XOR und Multiplikation Restbildung modulo `x^8+x^4+x^3+x^2+1` (`0x11D`). Die Faktoren `1` bis `K` bezeichnen verschiedene, von null verschiedene Feldelemente. Dadurch lassen sich aus beliebigen `K` der `K+R` Blöcke einer Gruppe alle Datenblöcke rekonstruieren, solange `R≤2`. Bei `K=1` sind Reserveblöcke faktisch Kopien.

Frame-Metadaten müssen zum aus `L` berechneten Gruppenindex und zu `K` passen. Innerhalb eines Archivs müssen alle Frames dieselben `ID`, `L` und `R` haben. Gleiche Frames dürfen mehrfach erscheinen und werden ignoriert. Dieselbe Gruppe und derselbe Index mit unterschiedlichem Inhalt sind ein Konflikt. Nach Rekonstruktion müssen SHA-256-Kurzkennung und schließlich der AES-GCM-Tag stimmen.

## Druckseitenzahl und Layout

Vor der Kennworteingabe ist die tatsächliche zlib-Länge bekannt. Die CQR1-Archivlänge ist genau `72 + zlib-Länge`; Salt und Nonce ändern nur die Inhalte, nicht die Länge. Damit lassen sich `D`, Gruppengrößen, Reserveblöcke und `ceil(Anzahl aller Codes / Codes pro Seite)` **ohne Schätzung** berechnen. Die Druckvorschau zeigt die Seitenzahl. Bei einem zu großen Ergebnis muss die Anwendung vor dem PDF-Export warnen.

Für eine Seite mit acht Codes ergeben sich als grobe Obergrenzen **3.456 Archivbytes ohne Reserve** oder **2.592 Archivbytes bei sechs Daten- und zwei Reservecodes**. Davon gehen 72 Byte für den Kryptokern ab; wie viele ursprüngliche Textzeichen passen, hängt von UTF-8 und Kompression ab. Für Nutzer ist „grob 2.000 bis 3.000 Zeichen normalen, schlecht komprimierbaren Texts pro Seite“ eine verständliche Orientierung, keine garantierte Zeichenzahl. Die angezeigte Seitenzahl nach dem Laden ist maßgeblich.

Codes können auf Druckseiten beliebig platziert werden; Gruppen sind keine Seiten. Bei mehreren Seiten sollten zusammengehörige Daten- und Reserveblöcke verteilt werden, damit ein lokaler Papierschaden nicht gleich mehrere Codes derselben Gruppe trifft. Ein komplett verlorenes Blatt kann trotzdem zu viele Codes einer Gruppe entfernen; eine zweite getrennt aufbewahrte Kopie schützt dagegen besser.

## Noch zu verifizieren

- Echte QR-Erzeugung im **Alphanumerik-Modus**, Version 20 Q, mit 694 Zeichen einschließlich möglicher Base45-Leerzeichen.
- Kopieren des vollständigen Textes mit mehreren üblichen Kamera-Apps, ohne Zeichenänderung oder Kürzung.
- Druck- und Scantest mit 6, 8, 10 und 12 Codes je A4-Seite, verschiedenen Druckern und mindestens zwei Handys.
- Öffentliche Testvektoren für Base45, Frame-CRC, `P0`/`P1`, fehlende Codes, ungeordnete Frames und Konflikte.

## Quellen

- [DENSO WAVE: QR-Versionen und Nutzlast](https://www.qrcode.com/en/about/versionPage/versionPage11_20.html)
- [DENSO WAVE: Druckgröße der Module](https://www.qrcode.com/en/howto/cell.html)
- [RFC 9285: Base45](https://www.rfc-editor.org/rfc/rfc9285.html)
