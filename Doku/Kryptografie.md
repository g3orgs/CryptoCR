# Wie CryptoQR eine Datei schützt und wiederherstellt

**Deutsch** · [English](Cryptography.en.md)

**CryptoQR 0.9.0** erstellt Archive im Format **CQR2**. Du kannst das PDF ohne Kennwort ansehen und drucken. CryptoQR verschlüsselt sowohl den Inhalt als auch die Angabe, ob du eine Datei ausgewählt oder Text in den Editor eingegeben hast. Bei Dateien schützt es zusätzlich den Originalnamen. Nach Eingabe des Kennworts öffnet sich ein gesicherter Text in einem Editor zum Bearbeiten, Kopieren oder Exportieren.

## Verschlüsseln

```mermaid
flowchart TD
    A["Datei auswählen oder Text eingeben"] --> B["Inhalt mit zlib komprimieren"]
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

### Welche Bytes bekommen die Algorithmen?

| Aufruf | Tatsächliche Eingaben und Ausgabe bei CQR1 und CQR2 |
| --- | --- |
| Zufall beim Export | Zwei Aufrufe von `SecureRandom.nextBytes` füllen 16 Byte Salt und 12 Byte Nonce. Die App setzt keinen eigenen Startwert. Beide Werte werden unverändert im Kopf gespeichert. |
| Argon2id | Passwort `P` = UTF-8 der NFC-normalisierten Eingabe. Salt `S` = Kopfbytes 20–35. Version `0x13`, Speicher `m=65536 KiB` insgesamt, Durchläufe `t=3`, Parallelität `p=4`, Ausgabelänge 32 Byte. Optionale Eingaben „Secret“ und „Associated Data“ bleiben leer. Die Ausgabe ist direkt der AES-Schlüssel. |
| AES-256-GCM | Android erhält `AES/GCM/NoPadding`, den 32-Byte-Schlüssel, die 12-Byte-Nonce aus Kopfbytes 36–47 und eine Taglänge von 128 Bit. `updateAAD` erhält die originalen 48 Kopfbytes einschließlich Salt und Nonce. Verschlüsselt werden Originalgröße und die mit zlib/DEFLATE auf Stufe 6 komprimierten Daten. CQR2 fügt vor den zlib-Daten die Namenslänge und bei Dateien den Originalnamen ein. Die Namenslänge null kennzeichnet direkt eingegebenen UTF-8-Text. |
| Ausgabe und Prüfung | Beim Export liefert `doFinal` den Geheimtext mit angehängtem 16-Byte-Tag. Im Archiv steht davor der öffentliche Kopf. Beim Import bekommt `doFinal` den Geheimtext **einschließlich Tag**. Android gibt den Klartext erst bei erfolgreicher Prüfung zurück. |

Die drei Durchläufe betreffen die Schlüsselableitung. Die App verwendet das Argon2id-Profil für speicherbegrenzte Systeme aus RFC 9106. An den veröffentlichten Beispielen kannst du die Ableitung und die Verschlüsselung bytegenau nachrechnen. Im CQR2-Testfall `unicode_text` hat der Salt den Hexwert `606162636465666768696a6b6c6d6e6f`, die Nonce den Wert `707172737475767778797a7b`. Die letzten 16 Archivbytes enthalten den Tag `a979ea3cb78a669dd13955b345f5397a`. Diese festen Werte dienen ausschließlich den Tests. [RFC 9106, Abschnitt 4](https://www.rfc-editor.org/rfc/rfc9106.html#section-4) · [Testvektor mit allen Archivbytes](../vectors/cqr2-v1.json) · [Unabhängige Berechnung in Python](../tests/cqr2_vectors.py)

Die vollständigen Felder und die Berechnung lassen sich im Quellcode vergleichen. [Archivformat](../KRYPTOFORMAT-v2.md) · [Implementierung in CqrArchive.java](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java)

In der App zeigt **Einstellungen → Über CryptoQR → Kryptografie** die wichtigsten Parameter auch offline an.

### Wie die Daten aufs Papier kommen

Ein Nutzcode transportiert 432 Archivbytes. Der letzte Block erhält bei Bedarf zufällige Füllbytes. Die App gruppiert bis zu sechs Nutzcodes und ergänzt pro Gruppe je nach **Ausfallschutz** null, einen oder zwei Ersatzcodes. Bei zwei Nutzcodes und einem Ersatzcode reichen beliebige zwei der drei lesbaren Codes dieser Gruppe. Fehlen in einer Gruppe mehr Codes als ihre Reserve ausgleichen kann, helfen übrige Codes anderer Gruppen nicht weiter.

Jeder QR-Code enthält unter anderem Blockposition, Archivlänge und eine gemeinsame Archivkennung aus den ersten acht Bytes des SHA-256-Hashwerts des Archivs. Eine CRC-32-Prüfsumme erkennt Lesefehler im Block. Auf jeder Seite steht ein anklickbarer GitHub-Link zur öffentlichen Dokumentation. Er enthält weder Kennwort noch Archivkennung. Das **A4-Raster** legt Größe und Position der Codes fest. Es ändert weder den Schlüssel noch die Anzahl der Nutz- oder Ersatzcodes. [QR-Format](../QR-FORMAT-v2.md) · [Blockbildung](../android/app/src/main/java/org/cryptoqr/android/CqrFrames.java) · [PDF-Ausgabe](../android/app/src/main/java/org/cryptoqr/android/DemoPdfWriter.java)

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
    J -->|"Gültig"| K["Datei im gewählten Ordner speichern oder Text anzeigen"]
    J -->|"Ungültig"| I
```

Die Anzahl erkannter QR-Codes sagt zunächst nur etwas über den Transport. Die App prüft die rekonstruierten Archivbytes mit der kurzen Archivkennung. Anschließend akzeptiert sie nur unterstützte Format- und Kryptoparameter. Der GCM-Tag prüft mit dem abgeleiteten Schlüssel, ob verschlüsselte Daten und Archivkopf zusammenpassen. Schlägt die Tag-Prüfung fehl, kann CryptoQR die Ursache nicht unterscheiden. Möglich sind ein anderes Kennwort oder veränderte Archivbytes, einschließlich Salt, Nonce oder Tag. Die Fehlermeldung im Entschlüsselungsbildschirm nennt beide Möglichkeiten. Ein bereits erkennbar ungültiger Archivkopf wird früher abgelehnt. [Android zu AEADBadTagException](https://developer.android.com/reference/javax/crypto/AEADBadTagException) Eine Person mit Kenntnis des Kennworts kann selbst ein gültiges Archiv erzeugen. Das Format enthält keine digitale Signatur für die Identität des Erstellers.

Nach erfolgreicher Entschlüsselung prüft die App den Dateinamen auf gültiges UTF-8, zulässige Länge und unter anderem Pfadtrennzeichen. Der zlib-Datenstrom muss vollständig sein und genau die angegebene Anzahl Originalbytes ergeben. Für Dateiarchive legt die App danach die Zieldatei an. Bei direkt eingegebenem Text prüft sie UTF-8 und zeigt den Text an. Ist der Name vergeben, erhält die neue Datei einen Zähler, etwa `demo (1).txt`. Bei alten CQR1-Archiven fehlt der Originaldateiname, deshalb wählt die App einen Ersatznamen. [Rekonstruktion](../android/app/src/main/java/org/cryptoqr/android/CqrCollector.java) · [Entschlüsselung](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java) · [Ausgabeordner](../android/app/src/main/java/org/cryptoqr/android/OutputFolder.java)

### Welche Fehler kann die App unterscheiden?

| Meldung | Auslöser und nächster Schritt |
| --- | --- |
| Echtheitsprüfung fehlgeschlagen | Der GCM-Tag passt nicht zu Schlüssel, Nonce, Kopf und verschlüsselten Daten. Kennwort einschließlich Leerzeichen prüfen. Bei richtigem Kennwort eine weitere Archivkopie versuchen. |
| Archiv nicht unterstützt | Kennung, Version oder Parameter im Archivkopf liegen außerhalb der Spezifikation. Die App beendet den Vorgang vor der Schlüsselableitung. |
| Archiv beschädigt oder unvollständig | Archivlänge, entschlüsselter Dateiname oder komprimierter Inhalt haben die Strukturprüfung verfehlt. Eine weitere Kopie einlesen. |
| AES-GCM nicht verfügbar oder Parameter abgelehnt | Android konnte den Algorithmus nicht bereitstellen oder sein Kryptografieanbieter hat Schlüssel bzw. GCM-Parameter abgelehnt. Ein anderer kompatibler Android-Stand kann helfen. |
| Speicherfehler | Der Dateianbieter konnte die Ausgabedatei nicht anlegen, schreiben oder schließen. Ordnerfreigabe und freien Speicherplatz prüfen. |

Die Zuordnung verwendet Fehlertyp und Arbeitsschritt. Die grüne Meldung „AES-GCM-Prüfwert bestätigt“ erscheint erst, wenn Tag, Dateiname und entpackter Inhalt geprüft sind und die Ausgabedatei erfolgreich geschlossen wurde. Bei einem ungültigen Tag wird keine Zieldatei angelegt. Scheitert später das Schreiben, erscheint ein Speicherfehler. [Fehlerzuordnung im Code](../android/app/src/main/java/org/cryptoqr/android/CryptoFailure.java) · [Android Cipher](https://developer.android.com/reference/javax/crypto/Cipher)

## Was passiert mit dem eingegebenen Kennwort?

Beide Kennwortfelder haben ein eigenes Auge. Bei mindestens drei Satz- oder Sonderzeichen (auch Symbolen wie € oder 🔒) oder einem Leerzeichen am Anfang oder Ende erscheint ein Hinweis auf das Auge. Du kannst direkt bestätigen. Alle eingegebenen Leerzeichen bleiben erhalten. Beim Bestätigen normalisiert die App das Kennwort mit Androids Unicode-Bibliothek (NFC), kodiert es in UTF-8 und leert beide Felder. Abbrechen, Zurückgehen und der Wechsel in den Hintergrund leeren offene Felder ebenfalls. Das Kennwort wird weder in einer Datei noch im Protokoll gespeichert.

Die App überschreibt den UTF-8-Kennwortpuffer nach der Schlüsselableitung sowie bei einem Abbruch oder Fehler. Das gilt auch für Aufträge, die noch auf ihre Ausführung warten. Sie überschreibt außerdem den von ihr verwalteten AES-Schlüssel und die Puffer für den entschlüsselten Archivinhalt und die wiederhergestellte Datei nach Gebrauch. Tastatur, Android-Laufzeit, Unicode-Verarbeitung und Kryptobibliotheken können intern weitere Kopien erzeugen. Eine vollständige Löschung aus dem gesamten Gerätespeicher lässt sich nicht nachweisen. [Kennwortdialog](../android/app/src/main/java/org/cryptoqr/android/PasswordPrompt.java) · [Schlüsselableitung](../android/app/src/main/java/org/cryptoqr/android/CqrArchive.java)

## Wer kann was sehen?

| Wer Zugriff hat auf … | Was das bedeutet |
| --- | --- |
| PDF oder Ausdruck | Format, Kryptoparameter, Archivlänge, Codeanzahl und Gruppierung sind sichtbar oder auslesbar. Originalname, genaue ursprüngliche Dateigröße und Dateiinhalt stehen im verschlüsselten Teil. |
| PDF und Zeit für Kennwortversuche | Jeder Versuch kann offline erfolgen. Argon2id kostet pro Versuch Zeit und Speicher. Ein erratbares Kennwort bleibt erratbar. Es gibt keine zentrale Sperre und keine Funktion zum Zurücksetzen des Kennworts. |
| Originaldatei oder Ausgabeordner | Das Anlegen des PDF lässt die Quelldatei bestehen. Die wiederhergestellte Datei liegt im gewählten Ordner im Klartext und kann dort von Berechtigten gelesen werden. |
| Das entsperrte bzw. kompromittierte Gerät | Während der Verarbeitung befinden sich Kennwort, Schlüssel und Klartext zeitweise im Arbeitsspeicher. Die App überschreibt mehrere Arbeitsarrays. Java, Android und die verwendeten Bibliotheken können weitere Kopien anlegen. Eine vollständige Speicherlöschung ist nicht garantiert. |

**Datenwege.** Die App verarbeitet die Datei auf dem Gerät. Die APK 0.9.0 fordert die Kameraberechtigung an und besitzt keine Internetberechtigung. Welche anderen Dienste Zugriff auf Dateien haben, hängt auch vom gewählten Android-Dateianbieter ab. Ein Cloud-Ordner kann beispielsweise die wiederhergestellte Klartextdatei synchronisieren. [Android-Manifest](../android/app/src/main/AndroidManifest.xml)

**Diagnose.** Im privaten App-Speicher liegt ein Protokoll. Bei beschreibbarem Ausgabeordner wird dort eine Textkopie angelegt. Protokolliert werden unter anderem Geräte- und App-Version, Berechtigungen, Arbeitsschritte sowie ursprüngliche und komprimierte Byteanzahl der geprüften Quelle. Gespeicherte Java-Absturzberichte können Fehlermeldungen des Systems oder eines Dateianbieters enthalten. Prüfe einen Bericht, bevor du ihn über „Diagnose teilen“ weitergibst. [Diagnoseprotokoll](../android/app/src/main/java/org/cryptoqr/android/DiagnosticLog.java) · [Absturzberichte](../android/app/src/main/java/org/cryptoqr/android/CrashRecorder.java)

## Was ist überprüfbar?

Die öffentlichen Testvektoren enthalten erfundene Dateien, Kennwörter, feste Salt-/Nonce-Werte und die erwarteten Archivbytes. Fest vorgegebene Zufallswerte machen diese Testfälle wiederholbar. Der normale App-Export erzeugt frische Werte. Die Python-Referenz lässt sich aus dem Projektverzeichnis mit `python3 tests/cqr2_vectors.py check` gegen die festgeschriebenen Ergebnisse prüfen. Sie benötigt das Paket `cryptography` mit Argon2id-Unterstützung. Ein separates Skript vergleicht den Android-Java-Kern mit den Vektoren beider Formatversionen. [Testdaten](../vectors/cqr2-v1.json) · [Python-Referenz](../tests/cqr2_vectors.py) · [Java-Vergleich](../tests/check_android_vectors.py)

### Was wurde auf Manipulation geprüft?

Das Archiv liefert Kennungen und Zahlenwerte. Der Import akzeptiert die beiden vorgesehenen Kopfversionen und vergleicht Kompression, Schlüsselableitung, Verschlüsselung und Rechenaufwand vor der Schlüsselableitung mit festen Werten. Die App selbst wählt `AES/GCM/NoPadding`. Das Archiv kann weder einen Anbieter noch eine schwächere Verschlüsselung anfordern. Die vollständigen ursprünglichen Kopfbytes gehen als AAD in die Prüfung ein. Selbst ein Wechsel auf die andere gültige Formatversion macht den Tag für den ursprünglichen Geheimtext ungültig. CRC-32 und die kurze SHA-256-Kennung kann jeder neu berechnen. Sie helfen beim Einlesen und Zusammensetzen. Den Archivinhalt schützt die GCM-Prüfung mit dem Schlüssel. PDF-Layout, gedruckte Überschriften und externe Links liegen außerhalb des authentifizierten Archivs.

Die fünf veröffentlichten Testarchive ließen sich wiederherstellen. Zusätzlich prüft der Java-Test je Archiv 20 einzelne Änderungen an Kennungen oder Parametern und sieben Fälle mit fehlgeschlagener Authentifizierung. Zu Letzteren gehört ein Wechsel von CQR1 auf einen formal gültigen CQR2-Kopf oder umgekehrt. Dabei bleiben Schlüssel, Nonce, Geheimtext und Tag gleich. Dass auch dieser Fall abgewiesen wird, belegt die Bindung an den Archivkopf. [Manipulationstests](../android/app/src/test/java/org/cryptoqr/android/CqrArchiveIntegrityCheck.java)

Für Version 0.8.1 wurde das verwendete Bouncy-Castle-JAR 1.87 für Argon2id byteweise mit dem Download von Maven Central verglichen. Seine separate OpenPGP-Signatur wurde mit dem von Bouncy Castle veröffentlichten Schlüssel geprüft. Der SHA-256-Wert des JAR war `12d2d3dd82a9ec15e92ec7c7943ee64f6097c6dc12c07e984f1693b77565b9aa`. Als Vergleich für die bereits veröffentlichte App wurde der Git-Tag 0.8.0 mit derselben Werkzeugkette und demselben Signaturschlüssel offline neu gebaut. Die gesamte APK war bytegleich mit dem öffentlichen Download. Ihr SHA-256-Wert war `eb7c397848f0fe42be89449ddceccd84f63033f0cd43a90072214bb47fc7c535`. [Signaturschlüssel und Downloads von Bouncy Castle](https://www.bouncycastle.org/download/bouncy-castle-java/) · [Veröffentlichtes JAR und Signatur](https://repo.maven.apache.org/maven2/org/bouncycastle/bcprov-jdk18on/1.87/) · [Vergleichsrelease 0.8.0](https://github.com/g3orgs/CryptoCR/releases/tag/v0.8.0)

Diese Prüfungen beziehen sich auf den untersuchten Quellstand, die Build-Dateien und das Verhalten des Archivformats. AES-GCM stellt der Kryptografieanbieter des jeweiligen Android-Systems bereit. Der GCM-Tag kann weder die Integrität der installierten App oder des Betriebssystems noch die Identität des Erstellers belegen. Wer das Kennwort kennt, kann ein neues gültiges Archiv erzeugen. Für den App-Download lassen sich APK-Signatur und veröffentlichte APK-Prüfsumme gesondert prüfen. [APK-Signaturen prüfen](https://developer.android.com/tools/apksigner)

Für diese Implementierung liegt keine unabhängige Sicherheitsprüfung vor. Prüfe ein wichtiges Backup mit einer vollständigen Wiederherstellung und behalte eine weitere Kopie.
