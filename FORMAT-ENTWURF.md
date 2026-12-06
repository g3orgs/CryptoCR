# CryptoQR: offenes Papierarchiv (Entwurf 0.1)

**Deutsch** · [English](FORMAT-ENTWURF.en.md)

Status: Architekturentwurf, **noch kein freigegebenes Sicherheitsformat**. Vor dem Einsatz mit echten Zugangsdaten müssen Format, Kryptobibliotheken und Implementierung geprüft werden.

Der kryptografische Archivkern ist in [KRYPTOFORMAT-v1.md](KRYPTOFORMAT-v1.md) bytegenau festgelegt. Bei Abweichungen gilt diese separate Beschreibung für die Archivbytes. Dieses Dokument beschreibt darüber hinaus QR-Transport und Bedienablauf.

Die QR-Aufteilung, der Text pro Code und die Reserve sind in [QR-FORMAT-v1.md](QR-FORMAT-v1.md) als genauer Entwurf beschrieben. Bei Abweichungen gilt diese separate Beschreibung für die Transportschicht.

## Zweck und Bedrohungsmodell

Eine beliebige Textdatei soll lokal in ein verschlüsseltes Archiv verwandelt, auf QR-Codes gedruckt und später ohne Internet wiederhergestellt werden. Die Codes dürfen in beliebiger Reihenfolge gescannt oder mit einer gewöhnlichen QR-App als Text in eine Datei kopiert werden. Das Format und ein freier Decoder sollen eine Wiederherstellung ohne die ursprüngliche App ermöglichen.

Angenommen wird ein Angreifer, der alle Codes, diese Spezifikation und beliebig viele Offline-Kennwortversuche zur Verfügung hat. Die Sicherheit hängt deshalb wesentlich von einem zufällig erzeugten, ausreichend starken Masterkennwort ab. Eine Sperre nach Fehlversuchen kann diesen Angreifer nicht aufhalten. Gerätekompromittierung, ein mitgelesenes Kennwort und ein falsch bedienter Drucker sind andere Risiken und werden durch die Dateiverschlüsselung allein nicht behoben.

## Export

1. Die Eingabedatei wird als Bytefolge gelesen. Die Anwendung darf Text anzeigen, verändert aber weder Zeilenenden noch Zeichensatz oder Byte Order Mark. Eine Typprüfung auf Textdateien ist eine Bedienregel, keine Änderung der Archivbytes.
2. Die Bytes werden lokal mit einem festgelegten, verlustfreien Verfahren komprimiert. **Kompression findet vor der Verschlüsselung statt.** Der Verfahrensname und seine Formatversion stehen im Archivkopf.
3. Schon jetzt berechnet die Anwendung aus der tatsächlichen komprimierten Länge, festen Kryptozusätzen, gewählter QR-Nutzlast und Reserve die Druckseitenzahl. Auf der Hauptansicht erscheint nur diese Seitenzahl. Sie wird bei Änderungen der Druckeinstellungen neu berechnet. Es wird noch kein Masterkennwort benötigt.
4. Nach Eingabe des Masterkennworts wird für dieses Archiv ein frischer zufälliger Salt (16 Byte) erzeugt. Das Kennwort wird nach eindeutig festgelegter Unicode-Normalisierung als UTF-8 kodiert. Argon2id (Version 0x13) leitet daraus einen 32-Byte-Schlüssel ab. Der RFC-9106-Startwert für speicherbegrenzte Geräte ist `m=65536 KiB`, `t=3`, `p=4`; diese Werte sind im Archiv gespeichert und vor der Freigabe auf Zielgeräten zu testen.
5. Ein frischer zufälliger 12-Byte-Nonce wird erzeugt. Die komprimierten Bytes werden **einmal als Ganzes** mit AES-256-GCM und 16-Byte-Tag verschlüsselt. Der vollständige Archivkopf wird als authentifizierte Zusatzinformation (AAD) einbezogen. Salt, Nonce, KDF-Parameter und Algorithmuskennungen sind öffentlich; das Kennwort und die Klartextbytes nicht.
6. Erst der fertige, verschlüsselte Archivdatensatz wird in gleich große Datenblöcke geteilt. Bei Bedarf werden zusätzliche Wiederherstellungsblöcke mit einem dokumentierten Erasure-Code erzeugt. Jeder Block wird separat in Base45-Text kodiert und zu einem QR-Code gemacht. Die Klartextdatei wird nicht in einzelne unabhängig verschlüsselte Einträge zerlegt.
7. Das PDF enthält die Codes, sichtbare Block- und Seitenzahlen, eine kurze Wiederherstellungsanleitung und die verwendeten Format- und Kryptoverfahren. Der Ausdruck enthält **niemals** das Masterkennwort.

## QR-Textblock

Jeder QR-Code enthält genau einen ASCII-Textblock mit fester Länge. [QR-FORMAT-v1.md](QR-FORMAT-v1.md) definiert die Zeichenpositionen, Archivkennung, Gruppe, Blocknummer, CRC und Base45-Nutzdaten. Die Blocknummer und Archivkennung stehen auch menschenlesbar unter dem QR-Code. Die CRC erkennt Scan- und Kopierfehler, während erst der GCM-Tag des vollständigen Archivs dessen Echtheit prüft.

## Reserve und Druckdichte

Die QR-Fehlerkorrektur hilft bei Schäden *innerhalb* eines Codes. Zusätzliche Reserveblöcke gleichen den vollständigen Verlust von einem oder zwei Codes je Gruppe aus. Der genaue Zweiparitäts-Code ist in [QR-FORMAT-v1.md](QR-FORMAT-v1.md) definiert. Gruppen und Druckseiten sind getrennte Begriffe; die Platzierung soll zusammengehörige Daten- und Reserveblöcke möglichst über Seiten verteilen.

Bedienoptionen: 6, 8, 10 oder 12 Codes pro A4-Seite sowie Reserve `keine`, `normal` oder `hoch`. Der Startwert ist QR-Version 20 mit interner Fehlerkorrektur Q und 432 Archivbytes je Code. Die physische Druckgröße muss im Praxistest bestätigt werden. Höhere Dichte darf nicht stillschweigend die Lesbarkeit unterschreiten. Eine zweite, getrennt gelagerte Kopie schützt besser gegen den Verlust einer ganzen Seite oder des gesamten Ausdrucks.

## Wiederherstellung

1. Die Anwendung liest QR-Codes mit der Kamera **oder** eine Textdatei mit kopierten QR-Textblöcken. Ein offener Referenzdecoder akzeptiert dieselbe Textdatei.
   Der Linux-Referenzdecoder akzeptiert zusätzlich Bilddateien und gescannte PDF-Seiten, erkennt darin mehrere QR-Codes und sammelt deren Blöcke ohne angeschlossene Kamera.
2. Sie sucht Blöcke anhand der Formatkennung und eindeutigen Begrenzungen, prüft die Block-Prüfsummen, verwirft identische Duplikate und trennt verschiedene Archiv-IDs. Unterschiedliche Inhalte mit gleicher Archiv-ID und Blocknummer sind ein Fehler.
3. Sie prüft pro Gruppe die vorhandenen Blocknummern und rekonstruiert fehlende Datenblöcke, soweit die Reserve reicht. Danach setzt sie den verschlüsselten Archivdatensatz in seiner ursprünglichen Reihenfolge zusammen und entfernt nur die im Format definierte Auffüllung.
4. Erst dann fragt sie nach dem Masterkennwort. Sie leitet mit den **im Archiv gespeicherten** Argon2id-Parametern den Schlüssel ab und entschlüsselt mit AES-256-GCM. Ein fehlgeschlagener GCM-Tag liefert keinerlei Klartext und wird als falsches Kennwort **oder** beschädigtes Archiv gemeldet.
5. Nach erfolgreicher Authentifizierung wird dekomprimiert und die ursprüngliche Bytefolge als Datei ausgegeben. Vor dem Speichern kann sie als Text angezeigt werden.

## Angaben auf dem Ausdruck

Mindestens: `CryptoQR Format CQR1`, Archiv-ID, Erstellungsdatum als Orientierung, Seitenzahl, verwendete Verfahren (`Base45`, Erasure-Code mit exakter Spezifikation, `Argon2id`, `AES-256-GCM`, Kompression), eine Adresse oder ein mitgedruckter Hinweis auf die **offene Formatspezifikation** sowie der Ablauf „Texte sammeln → sortieren/rekonstruieren → Masterkennwort eingeben → entschlüsseln“. Die vollständigen zur Entschlüsselung nötigen Parameter stehen maschinenlesbar im Archiv; die gedruckte Erklärung darf keine geheimen Werte enthalten. Für langfristige Offline-Nutzbarkeit muss ein Referenzdecoder samt Quellcode separat aufbewahrbar sein.

## Vor der Implementierung festzulegen

- Grenzwerte für Eingabedatei und Druckseitenzahl in der Anwendung.
- Druckgröße und Scanbarkeit des QR-Startprofils mit realen Geräten.
- Tests, ob gewöhnliche QR-Apps Base45-Leerzeichen unverändert kopieren.
- Offen veröffentlichte Transport-Testvektoren: Frame-CRC, fehlender Block, vertauschte Reihenfolge, gemischte Archiv-IDs.
- Konkrete Platzierung der Codes auf A4 und Verhalten bei einer verlorenen ganzen Seite.

## Grundlagen

- [RFC 9106: Argon2](https://www.rfc-editor.org/rfc/rfc9106.html)
- [NIST SP 800-38D: AES-GCM](https://csrc.nist.gov/pubs/sp/800/38/d/final)
- [RFC 9285: Base45](https://www.rfc-editor.org/rfc/rfc9285.html)
- [DENSO WAVE: QR-Fehlerkorrektur](https://www.qrcode.com/en/about/error_correction.html)
