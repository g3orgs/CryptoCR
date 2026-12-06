# CryptoQR CQR1: kryptografischer Archivkern

**Deutsch** · [English](KRYPTOFORMAT-v1.en.md)

Status: **präziser Formatvorschlag mit Android-Testimplementierung**, noch nicht unabhängig sicherheitsgeprüft. Diese Datei beschreibt ausschließlich die verschlüsselten Archivbytes. QR-Text, Blocknummern, Reserve und PDF gehören zur Transportschicht und dürfen die hier beschriebenen Bytes nicht verändern.

## Grundsätze

- Eingabe ist die unveränderte Bytefolge einer Datei. Textkodierung, Zeilenenden und Dateiname werden nicht interpretiert oder mitverschlüsselt. Der Wiederhersteller gibt dieselben Bytes zurück.
- Ein Archiv enthält **eine** mit AES-256-GCM authentifiziert verschlüsselte Nachricht. Alle QR-Codes zusammen transportieren diese eine Nachricht. Ein QR-Code ist kein eigenständiges Verschlüsselungsziel.
- Alle Ganzzahlen im CryptoQR-Header und im verschlüsselten Klartext sind **unsigned, big endian**. Argon2id verwendet intern selbstverständlich die Byte-Reihenfolge seiner eigenen Spezifikation.
- Ein CQR1-Decoder weist unbekannte Versions- oder Algorithmuskennungen zurück. Es gibt keinen stillen Rückfall auf schwächere Verfahren.

## Vorverarbeitung und Kennwort

Die Eingabebytes werden als **zlib-Stream nach RFC 1950 mit DEFLATE nach RFC 1951** komprimiert. Der Erzeuger darf Kompressionsstufe und DEFLATE-Strategie wählen; jeder standardkonforme zlib-Stream ist gültig. Diese Wahl ändert die Datenmenge, nicht die Entschlüsselung.

Das vom Nutzer eingegebene Masterkennwort wird nach **Unicode NFC** normalisiert und anschließend als UTF-8-Bytefolge kodiert. Groß-/Kleinschreibung und Leerzeichen bleiben erhalten; insbesondere werden führende oder folgende Leerzeichen nicht entfernt. Ein leeres Kennwort wird vom Erzeuger abgewiesen. Die Kennwortbytes werden direkt als `P` an Argon2id übergeben. Argon2id erhält außer `P` und dem Salt **keine** optionalen Secret- oder Associated-Data-Bytes.

## Binärlayout

`Archiv = Header[48] || Ciphertext[variable] || GCM-Tag[16]`

| Offset | Länge | Feld | CQR1-Wert / Bedeutung |
| ---: | ---: | --- | --- |
| 0 | 4 | Magic | ASCII `CQR1` (`43 51 52 31`) |
| 4 | 1 | Formatversion | `01` |
| 5 | 1 | Kompression | `01` = zlib/DEFLATE |
| 6 | 1 | KDF | `01` = Argon2id Version `0x13` |
| 7 | 1 | AEAD | `01` = AES-256-GCM mit 16-Byte-Tag |
| 8 | 4 | Argon2-Speicher | `65536` KiB (`00 01 00 00`) |
| 12 | 4 | Argon2-Durchläufe | `3` (`00 00 00 03`) |
| 16 | 4 | Argon2-Lanes | `4` (`00 00 00 04`) |
| 20 | 16 | Salt | 16 unabhängige Zufallsbytes pro Archiv |
| 36 | 12 | GCM-Nonce | 12 unabhängige Zufallsbytes pro Archiv |
| 48 | variabel | Ciphertext | AES-GCM-Verschlüsselung des unten definierten Klartexts |
| Ende − 16 | 16 | GCM-Tag | Authentifizierungs-Tag |

Die Gesamtgröße beträgt `72 + Länge(zlib-Stream)` Byte: 48 Byte Header, 8 Byte verschlüsselte Längenangabe, komprimierte Daten und 16 Byte Tag. Der Ciphertext ist so lang wie der Klartext. Das Archiv enthält weder Base45 noch QR-spezifische Felder. Seine Länge ist aus der rekonstruierten Bytefolge bekannt; ein separates Ciphertext-Längenfeld ist unnötig.

Der **Klartext vor AES-GCM** lautet:

`OriginalLänge[8] || zlib-Stream`

`OriginalLänge` ist die Länge der Eingabedatei in Byte als unsigned 64-bit big endian. Sie ist verschlüsselt, damit der Header nicht zusätzlich zur unvermeidbaren Archivlänge die ursprüngliche Dateigröße preisgibt.

## Verschlüsselung

1. Salt und Nonce für **jedes** neue Archiv mit einem kryptografisch sicheren Zufallszahlengenerator neu erzeugen. Sie dürfen weder aus dem Kennwort noch aus der Datei abgeleitet werden. Der Nonce darf für denselben AES-Schlüssel nie wiederverwendet werden.
2. `Schlüssel = Argon2id(P, Salt, m=65536 KiB, t=3, p=4, Version=0x13, Ausgabelänge=32 Byte)`.
3. Die 48 **unveränderten** Headerbytes sind die AES-GCM-`AAD` (authentifizierte Zusatzdaten).
4. `AES-256-GCM(Schlüssel, Nonce, Klartext, AAD=Header)` liefert Ciphertext und 16-Byte-Tag. Die Serialisierung hängt den Tag direkt hinter den Ciphertext.

Die CQR1-Werte für `m`, `t` und `p` sind fest. Sie stehen dennoch im Header, damit die Ableitung aus einem Ausdruck eindeutig nachvollziehbar ist. Abweichende Werte erfordern eine neue Formatversion; ein CQR1-Decoder muss sie ablehnen.

## Entschlüsselung und Fehlerverhalten

1. Transportblöcke vollständig rekonstruieren und Base45 dekodieren. Erst dann liegt die Archiv-Bytefolge vor.
2. Mindestens 72 Bytes verlangen. Magic, Version, Algorithmuskennungen und **exakte** CQR1-Parameter prüfen. Unbekannte Werte ablehnen. Der Ciphertext ist alles zwischen Byte 48 und den letzten 16 Bytes.
3. Nach Eingabe des Kennworts denselben NFC/UTF-8-Schritt und Argon2id ausführen. Den **originalen 48-Byte-Header** als AAD übergeben.
4. AES-GCM-Tag prüfen, **bevor** Klartext, Längenfeld oder dekomprimierte Daten herausgegeben werden. Bei Tagfehler nur „Kennwort falsch oder Archiv beschädigt“ melden. Es gibt keine teilweise Ausgabe.
5. Die ersten 8 entschlüsselten Bytes als `OriginalLänge` lesen. Den verbleibenden Teil als genau einen vollständigen zlib-Stream dekomprimieren. Abgeschnittene Streams, nachfolgende Fremdbytes und ein Ergebnis mit anderer Länge ablehnen. Implementierungen dürfen vor der Dekompression eine lokale Ausgabegrößengrenze durchsetzen und müssen eine Überschreitung sauber melden.

Argon2id erschwert Offline-Kennwortsuche, verhindert sie aber nicht. Die Anwendung soll zum Erzeugen eines starken Masterkennworts raten und schwache Eingaben nicht als „sicher“ bewerten. CQR1 enthält keinen Kennwort-Hinweis und keine zweite, billigere Prüfmöglichkeit. Ein Block-Prüfwert der QR-Transportschicht prüft nur Übertragungsfehler; der GCM-Tag ist der Echtheitsnachweis des Archivs.

## Druckhinweis und unabhängige Implementierung

Auf dem Ausdruck stehen mindestens: `CryptoQR CQR1`, `zlib/DEFLATE`, `Argon2id v0x13, 64 MiB, 3 Durchläufe, 4 Lanes, NFC/UTF-8, 32-Byte-Schlüssel`, `AES-256-GCM, 12-Byte-Nonce, 16-Byte-Tag, AAD = 48-Byte-Header` sowie ein Verweis auf die vollständige offene Spezifikation und einen frei verfügbaren Referenzdecoder. Salt, Nonce und weitere zur Entschlüsselung nötige Werte sind bereits im Archiv; **das Masterkennwort steht nie auf dem Blatt**.

Die [CQR1-Testvektoren](vectors/cqr1-v1.json) enthalten für drei erfundene Eingaben Originalbytes, normalisierte Kennwortbytes, zlib-Stream, abgeleiteten Schlüssel, Header, Ciphertext, Tag und vollständiges Archiv. Sie verwenden feste Salt-/Nonce-Werte **ausschließlich für reproduzierbare Tests**. Mit `python3 tests/cqr1_vectors.py check` werden die eingefrorenen Werte, die Rückgewinnung der Originalbytes und Fehlerfälle geprüft. Das Skript benötigt Python 3 und `cryptography` mit Argon2id-Unterstützung; es ist **noch kein unabhängiger Zweitdecoder**.

Vor einer Sicherheitsfreigabe sind außerdem mindestens ein unabhängig geschriebener Decoder, Grenzfalltests und eine externe Prüfung der Implementierung nötig. Produktionsarchive verwenden stets frische Zufallswerte.

## Normative Grundlagen

- [RFC 9106: Argon2](https://www.rfc-editor.org/rfc/rfc9106.html)
- [NIST SP 800-38D: GCM](https://csrc.nist.gov/pubs/sp/800/38/d/final)
- [RFC 1950: zlib](https://www.rfc-editor.org/rfc/rfc1950.html) und [RFC 1951: DEFLATE](https://www.rfc-editor.org/rfc/rfc1951.html)
- [Unicode Normalization Forms](https://www.unicode.org/reports/tr15/)
