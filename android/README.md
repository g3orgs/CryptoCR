# Android-Prototyp

Zweiter, **nicht produktiver** Stand: Datei wählen, Kompressionslänge lokal bestimmen und anhand der CQR1-Regeln die Druckseitenzahl anzeigen. Zusätzlich kann die App aus einer UTF-8-Datei ein unverschlüsseltes CQD1-Demo-PDF erzeugen, dessen Codes mit der Kamera oder aus lokalen PDF-, Bild- und QR-Textdateien lesen und den Originaltext nach Prüfsummenvergleich anzeigen. Mehrere Bilder lassen sich zusammen wählen; die Scan-Reihenfolge ist beliebig. Der PDF-Demotest ist auf drei A4-Seiten begrenzt. **Keine echten Geheimnisse für den Demotest verwenden.** Die CQR1-Verschlüsselung und der echte Backup-Export sind noch nicht implementiert.

## Bauen

Benötigt werden JDK 17, Android SDK Platform 36, Build-Tools 36.0.0 und Gradle 9.6.0. Das Projekt verwendet Android Gradle Plugin 9.5.3 und enthält einen Gradle-Wrapper. Auf Dateisystemen ohne ausführbare Dateirechte kann er mit `bash gradlew assembleDebug` gestartet werden. Ein lokales SDK wird über `ANDROID_HOME` gefunden. Die Debug-APK entsteht unter `app/build/outputs/apk/debug/`.

Die Druckseitenberechnung kann ohne Android SDK mit einem JDK geprüft werden:

```bash
javac -d /tmp/cryptoqr-check \
  app/src/main/java/org/cryptoqr/android/PageEstimator.java \
  app/src/test/java/org/cryptoqr/android/PageEstimatorCheck.java
java -cp /tmp/cryptoqr-check org.cryptoqr.android.PageEstimatorCheck
```

Für die CQR1-Vorschau zählt `CompressionSizer` den zlib-Ausgabestrom, ohne komprimierte Klartextdaten auf der Platte abzulegen. Das CQD1-Demo-PDF dagegen enthält den ausgewählten Text **im Klartext**. Die CQR1-Seitenvorschau und die CQD1-Demo-Seitenzahl werden getrennt angezeigt. Die App hat noch kein fertiges Backupverfahren.

Der unabhängige Python-Generator und der Java-Decoder werden mit `DemoRoundTripCheck` anhand derselben Testframes geprüft. Das Beispiel-PDF wurde mit 300 dpi gerendert; alle acht QR-Codes ließen sich daraus mit ZXing 3.5.3 dekodieren. Ein echter Kameratest auf dem Nutzergerät steht noch aus.

Version 0.2.2 reagiert auf den sofortigen Abbruch des alten Live-Scanners unter Android 16. Da kein Java-Absturzbericht entstand, gibt es jetzt zusätzlich „QR-Code mit Systemkamera fotografieren“: Die Systemkamera speichert ein Foto in einen temporären privaten Cache, die App liest dessen QR-Code lokal und löscht das Foto danach. Der Live-Scanner bleibt ausdrücklich ein Test. Der PDF-Import rendert jetzt mit einem erprobten Maßstab; für die festen CQD1-Demoseiten tastet er bei Bedarf zusätzlich die QR-Module direkt ab. Das mit PDFium gerenderte A4-Beispiel wurde damit mit allen acht Codes dekodiert. Ein Gerätetest bleibt nötig.

Version 0.2.3 übernimmt den freigegebenen Oberflächenentwurf: Startseite mit den getrennten Wegen „Verschlüsseln“ und „Entschlüsseln“, eigene Dateivorschau und eigener QR-Import. Die Testversion ist weiterhin unverschlüsselt und weist im Bildschirm ausdrücklich darauf hin. Ein Test der neuen Oberfläche auf dem Nutzergerät steht noch aus.
