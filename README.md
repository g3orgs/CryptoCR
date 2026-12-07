# CryptoQR 0.10.0

**Anleitung auf Deutsch** · [Read the guide in English](README.en.md)

Mit CryptoQR kannst du einen Text oder eine kleine Datei auf Papier sichern. Die App verschlüsselt den Inhalt mit deinem Kennwort und erstellt ein A4-PDF mit QR-Codes. Zur Wiederherstellung scannst du die Codes oder öffnest das PDF in der App. Das funktioniert offline.

[Android](#android) · [Linux](#linux) · [Releases und Prüfsummen](https://github.com/g3orgs/CryptoCR/releases)

## Android

Auf dem Handy kannst du ein QR-PDF erstellen und ausgedruckte Codes mit der Kamera wieder einlesen. Die signierte APK läuft ab Android 8.0. [APK für Android herunterladen](https://github.com/g3orgs/CryptoCR/releases/download/v0.10.0/CryptoQR-Android-0.10.0.apk)

<p>
  <img src="Doku/screenshots/android-home-en.png" width="270" alt="Englische Android-Startseite mit Encrypt und Decrypt">
  <img src="Doku/screenshots/android-encrypt-en.png" width="270" alt="Englische Android-Ansicht zum Verschlüsseln mit A4-Druckvorschau">
</p>

<details>
<summary>Android-Anleitung für die erste Sicherung, Sprache und Speicherort</summary>

### In zwei Minuten ausprobieren

1. Öffne **Verschlüsseln → demo.txt erzeugen**. Wähle beim ersten Mal einen Speicherordner. Die App legt die Beispieldatei dort ab und wählt sie für dich aus. Für eine eigene Datei nimmst du **Datei auswählen**.
2. Tippe auf die **A4-Druckvorschau**, um die Seiten anzusehen. Für den ersten Versuch kannst du die Voreinstellungen übernehmen.
3. Tippe auf **Verschlüsseltes QR-PDF erstellen**, gib ein Kennwort ein und bestätige es. Mit dem Auge am Kennwortfeld kannst du deine Eingabe prüfen. Bei mehreren Sonderzeichen oder Leerzeichen am Rand erinnert dich ein Hinweis daran. Nach dem Speichern zeigt ein grüner Punkt unter der Schaltfläche den Erfolg an. Daneben stehen Ordner und tatsächlicher Dateiname, zum Beispiel `CryptoQR-CQR2.pdf`. Bewahre das Kennwort getrennt auf. Ohne das Kennwort lässt sich die Datei nicht wiederherstellen.
4. Gehe zurück und öffne **Entschlüsseln → PDF oder Bilder wählen**. Wähle das gerade erzeugte PDF. Sobald genügend Codes vorliegen, fragt CryptoQR nach dem Kennwort.
5. Gib dasselbe Kennwort ein. Im Speicherordner findest du den wiederhergestellten Text. Liegt dort bereits `demo.txt`, erhält die neue Datei einen freien Namen wie `demo (1).txt`. Die Rückmeldung bestätigt den AES-GCM-Prüfwert und nennt den Speicherort. So siehst du, dass das Archiv mit deinem Kennwort die Echtheitsprüfung bestanden hat und die Datei gespeichert wurde. Du kannst beide Dateien zum Vergleich öffnen.

### Sprache und Speicherort

Unter **Einstellungen → Sprache** kannst du Deutsch oder Englisch wählen. Bei **Systemsprache** verwendet CryptoQR die erste unterstützte Sprache deines Geräts. Ist keine dabei, erscheint die App auf Deutsch. Die Auswahl gilt auch für neue PDFs. Dort siehst und änderst du denselben Speicherordner, den du beim ersten Speichern gewählt hast. Hier landen QR-PDFs, wiederhergestellte Dateien, die Demo und exportierte Diagnosen. Ab Android 11 sperrt Android die Freigabe des gesamten Download-Ordners über die Ordnerauswahl. Ein Unterordner wie `Download/CryptoQR` ist dafür geeignet. [Android-Ordnerfreigaben](https://developer.android.com/training/data-storage/shared/documents-files#access-restrictions)

</details>

## Linux

Starte das AppImage auf einem x86_64-Linux im Terminal. Mit **F1** verschlüsselst du Texte oder Dateien. Mit **F2** stellst du sie aus PDFs, Bildern oder per Webcam wieder her. **F3** öffnet die Einstellungen. Android und Linux können die QR-PDFs der jeweils anderen Plattform lesen. [AppImage herunterladen](https://github.com/g3orgs/CryptoCR/releases/download/v0.10.0/CryptoQR-Linux-0.10.0.AppImage) · [Linux-Anleitung](linux/README.md)

<img src="Doku/screenshots/linux-home-en.png" width="800" alt="Englische Terminalansicht des Linux-AppImage mit CryptoQR-Schriftzug, Version 0.10.0 und den Reitern Encrypt, Restore und Settings">

## Demotext direkt vom Bildschirm scannen

Öffne unter **Android** die Ansicht **Entschlüsseln → QR-Codes fortlaufend scannen**. Scanne diesen Code. Die Kennwortabfrage öffnet sich automatisch. Das öffentliche **Demo-Kennwort** lautet `Hallo-CryptoQR`.

<img src="Doku/demo/CryptoQR-Demo.png" width="420" alt="Scanbarer verschlüsselter CryptoQR-Demotext">

Auf demselben Handy kannst du das [Demo-PDF herunterladen](Doku/demo/CryptoQR-Demo.pdf) und über **PDF oder Bilder wählen** öffnen. Unter **Linux** öffnest du das mitgelieferte PDF über **F2 → Beispiel-PDF öffnen**. Mit dem Demo-Kennwort erhältst du diesen Text.

> Hallo von CryptoQR!<br>
> Du hast diesen Text aus einem QR-Code entschlüsselt.

Für eigenen Text öffnest du **Verschlüsseln** und gibst den Text im Editor ein oder fügst ihn aus der Zwischenablage ein. Bei der Wiederherstellung kannst du ihn bearbeiten, kopieren oder als Textdatei exportieren. Eine als Datei gewählte Quelle erhältst du wieder als Datei.

## Auf Papier sichern

Drucke das PDF auf A4 in **tatsächlicher Größe (100 %)**. Für den Rückweg wähle auf Android **Entschlüsseln → QR-Codes fortlaufend scannen** oder unter Linux **F2 → Webcam-Scan starten** und halte die Kamera nacheinander über die Codes. Die Reihenfolge ist egal. In der Fußzeile jeder PDF-Seite steht ein anklickbarer Link zum GitHub-Projekt. Die Adresse bleibt auf Papier lesbar.

- **A4-Raster** bestimmt, wie viele Codes nebeneinander und untereinander Platz haben. Die Vorschau zeigt ihre Größe in Millimetern und die Zahl der Seiten. Bei vier Codes nebeneinander lohnt sich ein Probedruck mit deinem Drucker.
- **Ausfallschutz** fügt Ersatzcodes hinzu. Bei **1 je Gruppe** darf in jeder Gruppe ein beliebiger Code fehlen. Bei **2 je Gruppe** dürfen zwei fehlen. Mit **Keine** brauchst du alle Nutzcodes. Passt die Datei in einen Nutzcode, entsteht ohne Ersatz genau ein QR-Code.

## Was schützt mein Kennwort?

Die QR-Codes enthalten den verschlüsselten Dateiinhalt und bei neu erstellten Archiven auch den verschlüsselten Originalnamen. Das PDF selbst lässt sich ansehen und ausdrucken. Wer eine Kopie besitzt, kann Kennwörter offline ausprobieren. Verwende deshalb ein langes, zufälliges Kennwort und bewahre es getrennt vom Ausdruck auf. Es gibt keine Funktion zum Zurücksetzen.

Wenn die Kennwortprüfung fehlschlägt, bleibt der Fehler unter der Aktion stehen. Ein falsches Kennwort und geänderte verschlüsselte Daten können denselben Prüffehler auslösen. Prüfe mit dem Auge auch Leerzeichen und Sonderzeichen. Falls das Kennwort stimmt, versuche es mit einer weiteren Kopie des PDFs oder Ausdrucks.

Die Quelldatei und die wiederhergestellte Datei liegen weiterhin lesbar in ihrem jeweiligen Ordner. Die App unterstützt Dateien bis 1.000.000 Byte und höchstens 50 Druckseiten. Der Code ist öffentlich einsehbar. Eine unabhängige Sicherheitsprüfung steht aus. Behalte deshalb für wichtige Daten eine weitere Sicherung und probiere die Wiederherstellung aus.

## Dokumentation und Quellcode

| Deutsch | English |
| --- | --- |
| [Verschlüsselung und Wiederherstellung](Doku/Kryptografie.md) | [Encryption and recovery](Doku/Cryptography.en.md) |
| [Lizenzen und Drittkomponenten](Doku/Lizenzen.md) | [Licenses and third-party components](Doku/Licenses.en.md) |
| [Android-App bauen und testen](android/README.md) | [Build and test the Android app](android/README.en.md) |
| [Linux-AppImage starten und bauen](linux/README.md) | [Run and build the Linux AppImage](linux/README.en.md) |

- [Aktuelles Archivformat CQR2](KRYPTOFORMAT-v2.md) und [Aufteilung in QR-Codes](QR-FORMAT-v2.md).
- [Vorgängerformat CQR1](KRYPTOFORMAT-v1.md), [CQR1-QR-Codes](QR-FORMAT-v1.md) und [historischer Klartext-Demotest CQD1](DEMO-CQD1.md).
- [Öffentliche Testvektoren für CQR2](vectors/cqr2-v1.json) und [CQR1](vectors/cqr1-v1.json).
- [Ursprünglicher Gesamtentwurf](FORMAT-ENTWURF.md).

## Lizenz

Der eigene CryptoQR-Programmcode steht unter der **Apache License 2.0**. Sie erlaubt Nutzung, Änderung und Weitergabe, auch kommerziell. Bei der Weitergabe gelten unter anderem die Pflichten zum Erhalt der Lizenz- und Urheberrechtshinweise und zur Kennzeichnung geänderter Dateien. Drittkomponenten behalten ihre jeweiligen Lizenzen. Die Texte und Hinweise kannst du auch ohne Internet unter **Einstellungen → Über CryptoQR → Lizenzen** lesen. [Projektlizenz](LICENSE) · [Drittkomponenten und Lizenztexte](Doku/Lizenzen.md)
