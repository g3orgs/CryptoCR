# Android-Prototyp

Erster, **nicht produktiver** Stand: Datei wählen, Kompressionslänge lokal bestimmen und anhand der CQR1-Regeln die Druckseitenzahl anzeigen. Die Oberfläche zeigt dafür nur die Seitenzahl; es werden keine Zugangsdaten gespeichert oder übertragen. Verschlüsselung, QR-Erzeugung, Scannen und Wiederherstellung sind noch nicht implementiert.

## Bauen

Benötigt werden JDK 17, Android SDK Platform 36, Build-Tools 36.0.0 und Gradle 9.6.0. Das Projekt verwendet Android Gradle Plugin 9.5.3 und enthält einen Gradle-Wrapper. Auf Dateisystemen ohne ausführbare Dateirechte kann er mit `bash gradlew assembleDebug` gestartet werden. Ein lokales SDK wird über `ANDROID_HOME` gefunden. Die Debug-APK entsteht unter `app/build/outputs/apk/debug/`.

Die Druckseitenberechnung kann ohne Android SDK mit einem JDK geprüft werden:

```bash
javac -d /tmp/cryptoqr-check \
  app/src/main/java/org/cryptoqr/android/PageEstimator.java \
  app/src/test/java/org/cryptoqr/android/PageEstimatorCheck.java
java -cp /tmp/cryptoqr-check org.cryptoqr.android.PageEstimatorCheck
```

Die Datei wird nur gelesen. Für die Vorschau zählt `CompressionSizer` den zlib-Ausgabestrom, ohne komprimierte Klartextdaten auf der Platte abzulegen. Weil noch kein Export existiert, ist die angezeigte Seitenzahl ein Test der Berechnung, **kein fertiges Backup**.
