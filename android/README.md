# Android-Prototyp

**Nicht produktiver CQR2-Teststand:** Die App kann eine beliebige Datei bytegenau einschließlich Originaldateiname in ein verschlüsseltes `.cqr`-Archiv oder ein verschlüsseltes QR-PDF exportieren. Beim Import setzt sie CQR2- oder ältere CQR1-Blöcke aus Kamera, PDF, Bildern oder QR-Texten zusammen und bietet die entschlüsselte Originaldatei zum Speichern an. Die Reihenfolge der Codes ist beliebig; pro Gruppe können je nach Reserveprofil null, ein oder zwei Codes fehlen. Der ältere unverschlüsselte CQD1-Demotest bleibt separat. Der PDF-Export und -Import sind auf 50 Seiten begrenzt. **Die Implementierung wurde noch nicht unabhängig sicherheitsgeprüft; keine echten Geheimnisse als einziges Backup damit aufbewahren.**

## Bauen

Benötigt werden JDK 17, Android SDK Platform 36, Build-Tools 36.0.0 und Gradle 9.6.0. Das Projekt verwendet Android Gradle Plugin 9.5.3 und enthält einen Gradle-Wrapper. Auf Dateisystemen ohne ausführbare Dateirechte kann er mit `bash gradlew assembleDebug` gestartet werden. Ein lokales SDK wird über `ANDROID_HOME` gefunden. Die Debug-APK entsteht unter `app/build/outputs/apk/debug/`.

Die Druckseitenberechnung kann ohne Android SDK mit einem JDK geprüft werden:

```bash
javac -d /tmp/cryptoqr-check \
  app/src/main/java/org/cryptoqr/android/PageEstimator.java \
  app/src/test/java/org/cryptoqr/android/PageEstimatorCheck.java
java -cp /tmp/cryptoqr-check org.cryptoqr.android.PageEstimatorCheck
```

Für die CQR1-Vorschau zählt `CompressionSizer` den zlib-Ausgabestrom, ohne komprimierte Klartextdaten auf der Platte abzulegen. Das CQD1-Demo-PDF dagegen enthält den ausgewählten Text **im Klartext**. Die CQR1-Seitenvorschau und die CQD1-Demo-Seitenzahl werden getrennt angezeigt.

Der unabhängige Python-Generator und der Java-Decoder werden mit `DemoRoundTripCheck` anhand derselben Testframes geprüft. Das Beispiel-PDF wurde mit 300 dpi gerendert; alle acht QR-Codes ließen sich daraus mit ZXing 3.5.3 dekodieren. Ein echter Kameratest auf dem Nutzergerät steht noch aus.

Version 0.2.2 reagiert auf den sofortigen Abbruch des alten Live-Scanners unter Android 16. Da kein Java-Absturzbericht entstand, gibt es jetzt zusätzlich „QR-Code mit Systemkamera fotografieren“: Die Systemkamera speichert ein Foto in einen temporären privaten Cache, die App liest dessen QR-Code lokal und löscht das Foto danach. Der Live-Scanner bleibt ausdrücklich ein Test. Der PDF-Import rendert jetzt mit einem erprobten Maßstab; für die festen CQD1-Demoseiten tastet er bei Bedarf zusätzlich die QR-Module direkt ab. Das mit PDFium gerenderte A4-Beispiel wurde damit mit allen acht Codes dekodiert. Ein Gerätetest bleibt nötig.

Version 0.2.3 übernimmt den freigegebenen Oberflächenentwurf: Startseite mit den getrennten Wegen „Verschlüsseln“ und „Entschlüsseln“, eigene Dateivorschau und eigener QR-Import. Die Testversion ist weiterhin unverschlüsselt und weist im Bildschirm ausdrücklich darauf hin. Ein Test der neuen Oberfläche auf dem Nutzergerät steht noch aus.

Version 0.3.0 implementiert den CQR1-Kryptokern mit Bouncy Castle 1.87 (Argon2id) und Androids AES-GCM. Alle drei festgeschriebenen CQR1-Testvektoren werden bytegenau erzeugt und entschlüsselt; manipulierte Archive und falsche Kennwörter werden abgewiesen. Der QR-Transport besteht einen End-to-End-Test mit einem verschlüsselten Archiv sowie allen zwei-Code-Ausfällen der ersten Testgruppe. Der Live-Kamerascanner und das verschlüsselte PDF brauchen noch einen Gerätetest. Die ältere Gradle-Aufgabe `testDebugUnitTest` entdeckt die vorhandenen ausführbaren Java-Prüfklassen nicht; `tests/check_android_vectors.py` und `CqrFramesCheck` werden direkt mit dem JDK ausgeführt.

Version 0.3.1 schlägt beim Speichern wiederhergestellter gültiger UTF-8-Daten eine `.txt`-Datei mit MIME-Typ `text/plain` vor. Für Binärdaten bleibt `.bin`. CQR1 speichert absichtlich nur Originalbytes und keinen ursprünglichen Dateinamen oder Dateityp; der vorgeschlagene Name kann im Android-Speicherdialog geändert werden. Eine frühere `.csv`-Datei wird deshalb ebenfalls als `.txt` vorgeschlagen und muss bei Bedarf auf `.csv` geändert werden.

Version 0.4.0 schreibt neue Archive als CQR2. Der von Androids Dateianbieter gemeldete Originaldateiname wird authentifiziert mitverschlüsselt und beim Speichern wieder vorgeschlagen, auch bei binären Dateien. Fehlt der Name oder enthält er Pfad- oder Steuerzeichen, verweigert die App den Export. Der ungenutzte Rest des letzten CQR2-Datenblocks erhält zufällige Füllbytes, damit der QR-Code kein regelmäßiges Nullmuster zeigt. Vorhandene CQR1-Archive bleiben lesbar und verwenden weiterhin ihren Ersatznamen. Die CQR2-Vektoren prüfen Text- und Binärdaten gegen eine unabhängige Python-Implementierung.

Version 0.4.1 ersetzt den Einzelbild-Live-Scanner durch eine fortlaufende Kamerasitzung. Jeder neue CryptoQR-Code wird einmal gesammelt; eine kurze Einblendung meldet „Erfasst“ oder „Bereits erfasst“, auch für Codes aus einer vorigen Sitzung. „Fertig“ gibt die neuen Codes an den Entschlüsselungsablauf zurück. Pro Sitzung gelten höchstens 400 neue Codes, damit das Android-Aktivitätsergebnis klein bleibt. Die Systemkamera für einzelne Fotos und der PDF-/Bildimport bleiben verfügbar. Der Live-Kameratest auf dem Nutzergerät steht noch aus.

Version 0.4.2 sichert den aktiven Bildschirm und die Dateivorschau über eine Android-Neuerstellung während der System-Dateiauswahl. Der Rückgabepfad stellt die Verschlüsseln-Ansicht bei Bedarf wieder her, bevor er ihre Felder benutzt. Zusätzlich legt die App beim Start auf Android 10+ eine `CryptoQR-Diagnose-*.txt` unter Downloads an und protokolliert Geräte-/Android-/App-Version, angefragte Berechtigungen und Import-Schritte. Bei einem Fehler schreibt sie Fehlertyp und Stackposition; Dateiname, Dateiinhalt und Masterkennwort werden nicht geloggt. „Diagnose teilen“ auf der Startseite gibt den lokalen Text über den Android-Teilen-Dialog aus. Diese Version soll den vom Nutzer gemeldeten Absturz direkt nach der Quelldateiauswahl eingrenzen und die wahrscheinliche Ursache durch fehlenden UI-Zustand beheben.
