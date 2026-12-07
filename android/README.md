# CryptoQR bauen und testen

**Deutsch** · [English](README.en.md)

**Nicht produktiver CQR2-Teststand:** Die App kann eine beliebige Datei bytegenau einschließlich Originaldateiname in ein verschlüsseltes QR-PDF exportieren. Beim Import setzt sie CQR2- oder ältere CQR1-Blöcke aus Kamera, PDF, Bildern oder QR-Texten zusammen und speichert die entschlüsselte Originaldatei im gewählten Ordner. Direkt eingegebener oder eingefügter Text öffnet sich beim Entschlüsseln in einem Textfenster. Dort kannst du ihn bearbeiten, kopieren oder als Textdatei exportieren. Die Reihenfolge der Codes ist beliebig; pro Gruppe können je nach Reserveprofil null, ein oder zwei Codes fehlen. Der ältere unverschlüsselte CQD1-Demotest bleibt separat. Der PDF-Export und -Import sind auf 50 Seiten begrenzt. **Die Implementierung wurde noch nicht unabhängig sicherheitsgeprüft; keine echten Geheimnisse als einziges Backup damit aufbewahren.**

## Bauen

Benötigt werden JDK 17, Android SDK Platform 36, Build-Tools 36.0.0 und Gradle 9.6.0. Das Projekt verwendet Android Gradle Plugin 9.5.3 und enthält einen Gradle-Wrapper. Auf Dateisystemen ohne ausführbare Dateirechte kann er mit `bash gradlew assembleDebug` gestartet werden. Ein lokales SDK wird über `ANDROID_HOME` gefunden. Die Debug-APK entsteht unter `app/build/outputs/apk/debug/`.

Die Druckseitenberechnung aus dem gemeinsamen Modul `core` kann im Verzeichnis `android` mit einem JDK geprüft werden.

```bash
javac -d /tmp/cryptoqr-check \
  ../core/src/main/java/org/cryptoqr/core/PrintGrid.java \
  ../core/src/main/java/org/cryptoqr/core/PageEstimator.java \
  ../core/src/check/java/org/cryptoqr/core/PageEstimatorCheck.java
java -cp /tmp/cryptoqr-check org.cryptoqr.core.PageEstimatorCheck
```

## Frühere Teststände

Die folgenden Einträge beschreiben die Entwicklung der App. Die [Nutzeranleitung für CryptoQR 0.10.0](../README.md) beschreibt den aktuellen Funktionsumfang.

Für die frühere CQR1-Vorschau zählte `CompressionSizer` den zlib-Ausgabestrom, ohne komprimierte Klartextdaten auf der Platte abzulegen. Das damalige CQD1-Demo-PDF enthielt den ausgewählten Text **im Klartext**.

Der unabhängige Python-Generator und der Java-Decoder werden mit `DemoRoundTripCheck` anhand derselben Testframes geprüft. Das Beispiel-PDF wurde mit 300 dpi gerendert; alle acht QR-Codes ließen sich daraus mit ZXing 3.5.3 dekodieren. Ein echter Kameratest auf dem Nutzergerät steht noch aus.

Version 0.2.2 reagiert auf den sofortigen Abbruch des alten Live-Scanners unter Android 16. Da kein Java-Absturzbericht entstand, gibt es jetzt zusätzlich „QR-Code mit Systemkamera fotografieren“: Die Systemkamera speichert ein Foto in einen temporären privaten Cache, die App liest dessen QR-Code lokal und löscht das Foto danach. Der Live-Scanner bleibt ausdrücklich ein Test. Der PDF-Import rendert jetzt mit einem erprobten Maßstab; für die festen CQD1-Demoseiten tastet er bei Bedarf zusätzlich die QR-Module direkt ab. Das mit PDFium gerenderte A4-Beispiel wurde damit mit allen acht Codes dekodiert. Ein Gerätetest bleibt nötig.

Version 0.2.3 übernimmt den freigegebenen Oberflächenentwurf: Startseite mit den getrennten Wegen „Verschlüsseln“ und „Entschlüsseln“, eigene Dateivorschau und eigener QR-Import. Die Testversion ist weiterhin unverschlüsselt und weist im Bildschirm ausdrücklich darauf hin. Ein Test der neuen Oberfläche auf dem Nutzergerät steht noch aus.

Version 0.3.0 implementiert den CQR1-Kryptokern mit Bouncy Castle 1.87 (Argon2id) und Androids AES-GCM. Alle drei festgeschriebenen CQR1-Testvektoren werden bytegenau erzeugt und entschlüsselt; manipulierte Archive und falsche Kennwörter werden abgewiesen. Der QR-Transport besteht einen End-to-End-Test mit einem verschlüsselten Archiv sowie allen zwei-Code-Ausfällen der ersten Testgruppe. Der Live-Kamerascanner und das verschlüsselte PDF brauchen noch einen Gerätetest. Die ältere Gradle-Aufgabe `testDebugUnitTest` entdeckt die vorhandenen ausführbaren Java-Prüfklassen nicht; `tests/check_android_vectors.py` und `CqrFramesCheck` werden direkt mit dem JDK ausgeführt.

Version 0.3.1 schlägt beim Speichern wiederhergestellter gültiger UTF-8-Daten eine `.txt`-Datei mit MIME-Typ `text/plain` vor. Für Binärdaten bleibt `.bin`. CQR1 speichert absichtlich nur Originalbytes und keinen ursprünglichen Dateinamen oder Dateityp; der vorgeschlagene Name kann im Android-Speicherdialog geändert werden. Eine frühere `.csv`-Datei wird deshalb ebenfalls als `.txt` vorgeschlagen und muss bei Bedarf auf `.csv` geändert werden.

Version 0.4.0 schreibt neue Archive als CQR2. Der von Androids Dateianbieter gemeldete Originaldateiname wird authentifiziert mitverschlüsselt und beim Speichern wieder vorgeschlagen, auch bei binären Dateien. Fehlt der Name oder enthält er Pfad- oder Steuerzeichen, verweigert die App den Export. Der ungenutzte Rest des letzten CQR2-Datenblocks erhält zufällige Füllbytes, damit der QR-Code kein regelmäßiges Nullmuster zeigt. Vorhandene CQR1-Archive bleiben lesbar und verwenden weiterhin ihren Ersatznamen. Die CQR2-Vektoren prüfen Text- und Binärdaten gegen eine unabhängige Python-Implementierung.

Version 0.4.1 ersetzt den Einzelbild-Live-Scanner durch eine fortlaufende Kamerasitzung. Jeder neue CryptoQR-Code wird einmal gesammelt; eine kurze Einblendung meldet „Erfasst“ oder „Bereits erfasst“, auch für Codes aus einer vorigen Sitzung. „Fertig“ gibt die neuen Codes an den Entschlüsselungsablauf zurück. Pro Sitzung gelten höchstens 400 neue Codes, damit das Android-Aktivitätsergebnis klein bleibt. Die Systemkamera für einzelne Fotos und der PDF-/Bildimport bleiben verfügbar. Der Live-Kameratest auf dem Nutzergerät steht noch aus.

Version 0.4.2 sichert den aktiven Bildschirm und die Dateivorschau über eine Android-Neuerstellung während der System-Dateiauswahl. Der Rückgabepfad stellt die Verschlüsseln-Ansicht bei Bedarf wieder her, bevor er ihre Felder benutzt. Zusätzlich legt die App beim Start auf Android 10+ eine `CryptoQR-Diagnose-*.txt` unter Downloads an und protokolliert Geräte-/Android-/App-Version, angefragte Berechtigungen und Import-Schritte. Bei einem Fehler schreibt sie Fehlertyp und Stackposition; Dateiname, Dateiinhalt und Masterkennwort werden nicht geloggt. „Diagnose teilen“ auf der Startseite gibt den lokalen Text über den Android-Teilen-Dialog aus. Diese Version soll den vom Nutzer gemeldeten Absturz direkt nach der Quelldateiauswahl eingrenzen und die wahrscheinliche Ursache durch fehlenden UI-Zustand beheben.

Version 0.4.3 sichert entschlüsselte Dateidaten vor dem Android-Speicherdialog verschlüsselt im privaten App-Speicher. Bei einer Neuerstellung der Activity liest die App die Daten nach der Zielauswahl erneut ein, schreibt sie in die Zieldatei und entfernt die Zwischendatei. Scheitert das Einlesen oder Schreiben, zeigt die App einen Fehler an und protokolliert ihn, statt eine leere Datei stillschweigend als Erfolg zu behandeln. Die QR-Sammelliste selbst wird nach einer Activity-Neuerstellung noch nicht wiederhergestellt.

Version 0.4.4 übernimmt den zuletzt gespeicherten vollständigen Java-Absturzbericht beim nächsten Start einmalig in die Diagnose-Datei unter Downloads. Das gilt auch für einen bereits von einer älteren Testversion gespeicherten Bericht. Oben auf jedem Bildschirm steht klein die aktuell installierte App-Version.

Version 0.4.5 lässt Android Keystore den zufälligen AES-GCM-IV für die verschlüsselte Zwischendatei selbst erzeugen. Das behebt die auf dem Pixel 6 Pro beobachtete Meldung „Caller-provided IV not permitted“ nach Eingabe des richtigen Kennworts. Ein Fehler vor dem Speicherdialog bleibt nun zusätzlich in einem Dialog sichtbar.

Version 0.4.6 ordnet Startseite, Verschlüsseln und Entschlüsseln kompakt ohne Scrollbereich an und entfernt den CQR2-Hinweis auf der Startseite. Die Absturzdiagnose ist dort bei den übrigen Diagnosefunktionen. Der fortlaufende Scanner kehrt zurück, sobald er genügend gültige verschlüsselte QR-Blöcke für das Archiv gelesen hat; danach öffnet sich unmittelbar die Kennworteingabe. Nach Abbruch der Kennworteingabe bleibt der manuelle Öffnen-Knopf verfügbar.

Version 0.5.0 verwendet einen über Androids Ordnerauswahl dauerhaft freigegebenen Speicherordner für verschlüsselte QR-PDFs, wiederhergestellte Dateien und Diagnoseprotokolle. Beim Auswählen wird die echte Diagnose-Datei im Ordner angelegt und beschrieben; bei fehlendem Zugriff bleibt das private App-Protokoll erhalten und die Oberfläche zeigt den Fehler. Gleichnamige Ausgaben erhalten einen Zähler statt bestehende Dateien zu überschreiben. Die `.cqr`-Erstellung, das unverschlüsselte Test-PDF und die einzelne Systemkamera-Aufnahme sind aus der Oberfläche entfernt; `.cqr`-Import und der fortlaufende Scanner bleiben. Die erzeugten PDFs sind derzeit normale PDFs und beanspruchen keine PDF/A-Konformität; eine PDF/A-Version muss separat erzeugt und mit einem Validator geprüft werden.

Version 0.5.1 beginnt jeden PDF-/Bildimport mit einer neuen QR-Sammelliste. Ein zuvor vollständig gescanntes Archiv kann dadurch die neu erkannten Codes nicht mehr stillschweigend übergehen. Die Kennworteingabe startet erst nach dem Einlesen der importierten Codes. Der separate `.cqr`-Import wurde aus der Oberfläche entfernt. Diese Änderung wurde ohne Hardwaregerät geprüft.

## Sprachen und Dokumentation pflegen

Für eine weitere Sprache den Eintrag in `app/src/main/res/xml/locale_config.xml` und die übersetzten Texte, Pluralformen und Listen in `values-<Sprache>` ergänzen. App und Android-Sprachauswahl lesen dieselbe Liste. Bei neuen Schriftsystemen die PDF-Beschriftung mit der eingebetteten Schrift prüfen. Bei Änderungen an Abläufen, Formaten oder Releases beide Anleitungen gemeinsam aktualisieren. Für den Release-Titel und die Überschriften der beiden Haupt-READMEs gilt `CryptoQR <Version>`. Der Downloadlink einer angegebenen Version führt zum zugehörigen Release-Tag. Bei einer geänderten Startseite beide Screenshots erneuern. Der GitHub-Dokumentationstest prüft Sprachverweise, lokale Links und die Releaseversion. Lokal im Projektverzeichnis mit `python3 tests/check_documentation.py` ausführen.

Mit `bash gradlew :app:testDebugUnitTest` im Android-Verzeichnis laufen die JUnit- und Robolectric-Tests auf dem Entwicklungsrechner. Der separate Formatvergleich startet im Projektverzeichnis mit `python3 tests/check_android_vectors.py /pfad/zu/bcprov.jar /pfad/zum/jdk`.

Die GitHub-Prüfung **Archive integrity** lädt das in Gradle angegebene Bouncy-Castle-JAR, vergleicht seine SHA-256-Prüfsumme mit dem gegen die Herstellersignatur geprüften Wert und führt die CQR1-/CQR2-Vektoren samt Manipulationsfällen aus. Bei einem Bibliothekswechsel auch die Herstellersignatur der neuen Version prüfen und die Prüfsumme sowie die mitgelieferten Lizenztexte aktualisieren. [Workflow](../.github/workflows/archive-integrity.yml)

Der im Repository mitgelieferte Gradle Wrapper 9.6.0 dient zum Bauen und steht unter Apache 2.0. Das Startskript enthält seinen Urheberrechtshinweis, das Wrapper-JAR den Lizenztext unter `META-INF/LICENSE`. JUnit und Robolectric werden über `testImplementation` nur für Tests eingebunden. Die beim Nutzer installierten Komponenten sind gesondert im [APK-Lizenzverzeichnis](../Doku/Lizenzen.md) dokumentiert.
