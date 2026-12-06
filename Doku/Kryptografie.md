# Wie CryptoQR eine Datei schützt und wiederherstellt

Stand: Android-App **0.7.0**, Exportformat **CQR2**. Du kannst das PDF ohne Kennwort ansehen und drucken. In den QR-Codes stecken der verschlüsselte Dateiinhalt und der verschlüsselte Originaldateiname. Erst das Kennwort macht die Datei wieder lesbar.

## Verschlüsseln

```mermaid
flowchart TD
    A["Datei und Originaldateiname auswählen"] --> B["Dateiinhalt mit zlib komprimieren"]
    B --> C["Originalgröße, Dateiname und komprimierte Bytes zusammenfügen"]
    P["Kennwort eingeben und bestätigen"] --> N["Unicode-NFC und UTF-8"]
    R["Androids SecureRandom"] --> S["16 zufällige Bytes als Salt"]
    R --> V["12 zufällige Bytes als Nonce"]
    N --> K["Argon2id berechnet den 32-Byte-Schlüssel"]
    S --> K
    S --> H["Öffentlicher Archivkopf mit Format und Parametern"]
    V --> H
    K --> E["AES-256-GCM verschlüsselt und erzeugt einen Prüfwert"]
    C --> E
    V --> E
    H -->|"als Zusatzdaten mitprüfen"| E
    E --> F["Archivkopf, verschlüsselte Bytes und Prüfwert"]
    F --> G["In Datenblöcke teilen und gewählte Ersatzblöcke berechnen"]
    G --> I["Blöcke als QR-Codes im A4-PDF speichern"]
```

### Was das Kennwort und der Salt bewirken

Beim Export zieht die App zwei neue Zufallswerte. Der **Salt** gehört zur Berechnung des Schlüssels. Verschlüsselst du dieselbe Datei zweimal mit demselben Kennwort, erhält Argon2id jedes Mal einen neuen Salt und erzeugt mit sehr hoher Wahrscheinlichkeit einen anderen Schlüssel. Der Salt steht offen im Archiv. So kann auch ein anderes Gerät aus deinem Kennwort später denselben Schlüssel berechnen.

Die **Nonce** ist der zweite Zufallswert. AES-GCM verwendet sie für diesen Verschlüsselungsvorgang. Die App speichert sie ebenfalls offen. Kennwort und abgeleiteter Schlüssel werden nicht ins Archiv geschrieben.

| Schritt | Werte der App |
| --- | --- |
| Kennwort vorbereiten | Unicode-Normalisierung NFC, danach UTF-8. Leerzeichen bleiben erhalten. |
| Schlüssel ableiten | Argon2id v0x13, 65.536 KiB (64 MiB) Gesamtspeicher, 3 Durchläufe, 4 Bahnen, 32 Byte Ausgabe. Die Einstellungen sind für alle Geräte fest. |
| Datei vorbereiten | zlib/DEFLATE auf Stufe 6. Vor den komprimierten Inhalt kommen Originalgröße (8 Byte), Länge des Dateinamens (2 Byte) und der Name in UTF-8. |
| Archiv schützen | AES-256-GCM verschlüsselt diese Daten in einem Vorgang. Der 48-Byte-Archivkopf wird als zusätzliche authentifizierte Information (AAD) einbezogen. Der Prüfwert (GCM-Tag) belegt 16 Byte. |

Die vollständigen Felder und die Berechnung lassen sich im Quellcode vergleichen. [Archivformat](../KRYPTOFORMAT-v2.md) · [Implementierung in CqrArchive.java](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java)

### Wie die Daten aufs Papier kommen

Ein Nutzcode transportiert 432 Archivbytes. Der letzte Block erhält bei Bedarf zufällige Füllbytes. Die App gruppiert bis zu sechs Nutzcodes und ergänzt pro Gruppe je nach **Ausfallschutz** null, einen oder zwei Ersatzcodes. Bei zwei Nutzcodes und einem Ersatzcode reichen beliebige zwei der drei lesbaren Codes dieser Gruppe. Fehlen in einer Gruppe mehr Codes als ihre Reserve ausgleichen kann, helfen übrige Codes anderer Gruppen nicht weiter.

Jeder QR-Code enthält unter anderem Blockposition, Archivlänge und eine gemeinsame Archivkennung aus den ersten acht Bytes des SHA-256-Hashwerts des Archivs. Eine CRC-32-Prüfsumme erkennt Lesefehler im Block. Das **A4-Raster** legt Größe und Position der Codes fest. Es ändert weder den Schlüssel noch die Anzahl der Nutz- oder Ersatzcodes. [QR-Format](../QR-FORMAT-v2.md) · [Blockbildung](../android/app/src/main/java/org/cryptoqr/android/CqrFrames.java) · [PDF-Ausgabe](../android/app/src/main/java/org/cryptoqr/android/DemoPdfWriter.java)

## Entschlüsseln

```mermaid
flowchart TD
    A["QR-Codes scannen oder aus PDF oder Bild lesen"] --> B["Blockdaten dekodieren, CRC und Archivzugehörigkeit prüfen"]
    B --> C{"Genug gültige Codes in jeder Gruppe?"}
    C -->|"Nein"| D["Weitere Codes derselben Gruppe benötigt"]
    C -->|"Ja"| E["Fehlende Blöcke rekonstruieren, Füllbytes entfernen"]
    E --> F["Archivversion und kurze Archivkennung mit den QR-Angaben vergleichen"]
    F --> P["Kennwort eingeben"]
    P --> V["Archivkopf lesen und erlaubte Parameter prüfen"]
    V --> G["Aus Kennwort und gespeichertem Salt denselben Schlüssel ableiten"]
    G --> H{"AES-GCM-Prüfung mit Nonce, Kopf und Tag erfolgreich?"}
    H -->|"Nein"| I["Abbruch vor dem Anlegen der Ausgabedatei"]
    H -->|"Ja"| J["Dateiname prüfen, Inhalt entpacken und Länge prüfen"]
    J -->|"Gültig"| K["Originalbytes im gewählten Ordner speichern"]
    J -->|"Ungültig"| I
```

Die Anzahl erkannter QR-Codes sagt zunächst nur etwas über den Transport. Die App prüft die rekonstruierten Archivbytes mit der kurzen Archivkennung. Anschließend akzeptiert sie nur unterstützte Format- und Kryptoparameter. Der GCM-Tag prüft mit dem abgeleiteten Schlüssel, ob verschlüsselte Daten und Archivkopf zusammenpassen. Bei falschem Kennwort oder gescheiterter Tag-Prüfung lautet die Meldung **„Kennwort falsch oder Archiv beschädigt“**. Eine Person mit Kenntnis des Kennworts kann selbst ein gültiges Archiv erzeugen. Das Format enthält keine digitale Signatur für die Identität des Erstellers.

Nach erfolgreicher Entschlüsselung prüft die App den Dateinamen auf gültiges UTF-8, zulässige Länge und unter anderem Pfadtrennzeichen. Der zlib-Datenstrom muss vollständig sein und genau die angegebene Anzahl Originalbytes ergeben. Erst danach legt die App die Zieldatei an. Ist der Name vergeben, erhält die neue Datei einen Zähler, etwa `demo (1).txt`. Bei alten CQR1-Archiven fehlt der Originaldateiname, deshalb wählt die App einen Ersatznamen. [Rekonstruktion](../android/app/src/main/java/org/cryptoqr/android/CqrCollector.java) · [Entschlüsselung](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java) · [Ausgabeordner](../android/app/src/main/java/org/cryptoqr/android/OutputFolder.java)

## Wer kann was sehen?

| Wer Zugriff hat auf … | Was das bedeutet |
| --- | --- |
| PDF oder Ausdruck | Format, Kryptoparameter, Archivlänge, Codeanzahl und Gruppierung sind sichtbar oder auslesbar. Originalname, genaue ursprüngliche Dateigröße und Dateiinhalt stehen im verschlüsselten Teil. |
| PDF und Zeit für Kennwortversuche | Jeder Versuch kann offline erfolgen. Argon2id kostet pro Versuch Zeit und Speicher. Ein erratbares Kennwort bleibt erratbar. Es gibt keine zentrale Sperre und keine Funktion zum Zurücksetzen des Kennworts. |
| Originaldatei oder Ausgabeordner | Das Anlegen des PDF lässt die Quelldatei bestehen. Die wiederhergestellte Datei liegt im gewählten Ordner im Klartext und kann dort von Berechtigten gelesen werden. |
| Das entsperrte bzw. kompromittierte Gerät | Während der Verarbeitung befinden sich Kennwort, Schlüssel und Klartext zeitweise im Arbeitsspeicher. Die App überschreibt mehrere Arbeitsarrays. Java, Android und die verwendeten Bibliotheken können weitere Kopien anlegen. Eine vollständige Speicherlöschung ist nicht garantiert. |

**Datenwege.** Die App verarbeitet die Datei auf dem Gerät. Die APK 0.7.0 fordert die Kameraberechtigung an und besitzt keine Internetberechtigung. Welche anderen Dienste Zugriff auf Dateien haben, hängt auch vom gewählten Android-Dateianbieter ab. Ein Cloud-Ordner kann beispielsweise die wiederhergestellte Klartextdatei synchronisieren. [Android-Manifest](../android/app/src/main/AndroidManifest.xml)

**Diagnose.** Im privaten App-Speicher liegt ein Protokoll. Bei beschreibbarem Ausgabeordner wird dort eine Textkopie angelegt. Protokolliert werden unter anderem Geräte- und App-Version, Berechtigungen, Arbeitsschritte sowie ursprüngliche und komprimierte Byteanzahl der geprüften Quelle. Gespeicherte Java-Absturzberichte können Fehlermeldungen des Systems oder eines Dateianbieters enthalten. Prüfe einen Bericht, bevor du ihn über „Diagnose teilen“ weitergibst. [Diagnoseprotokoll](../android/app/src/main/java/org/cryptoqr/android/DiagnosticLog.java) · [Absturzberichte](../android/app/src/main/java/org/cryptoqr/android/CrashRecorder.java)

## Was ist überprüfbar?

Die öffentlichen Testvektoren enthalten erfundene Dateien, Kennwörter, feste Salt-/Nonce-Werte und die erwarteten Archivbytes. Fest vorgegebene Zufallswerte machen diese Testfälle wiederholbar. Der normale App-Export erzeugt frische Werte. Die Python-Referenz lässt sich aus dem Projektverzeichnis mit `python3 tests/cqr2_vectors.py check` gegen die festgeschriebenen Ergebnisse prüfen. Sie benötigt das Paket `cryptography` mit Argon2id-Unterstützung. Ein separates Skript vergleicht den Android-Java-Kern mit den Vektoren beider Formatversionen. [Testdaten](../vectors/cqr2-v1.json) · [Python-Referenz](../tests/cqr2_vectors.py) · [Java-Vergleich](../tests/check_android_vectors.py)

Für diese Implementierung liegt keine unabhängige Sicherheitsprüfung vor. Prüfe ein wichtiges Backup mit einer vollständigen Wiederherstellung und behalte eine weitere Kopie.
