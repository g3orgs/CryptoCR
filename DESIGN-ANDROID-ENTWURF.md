# CryptoQR: Android-Designentwurf

**Deutsch** · [English](DESIGN-ANDROID-ENTWURF.en.md)

Status: Mockup freigegeben. Startansicht und getrennte Abläufe sind in Android umgesetzt. Version 0.4.0 enthält einen CQR2-Testablauf; Dunkelmodus, dynamische Farben und eine Sicherheitsfreigabe folgen später.

## Grundlage

Der Entwurf orientiert sich an [Material Design 3 für Android](https://developer.android.com/develop/ui/compose/designsystems/material3): klare typografische Hierarchie, tonale Flächen, helle und dunkle Darstellung sowie dynamische Farben ab Android 12 mit einer festen Ersatzpalette. Die Ansicht soll [bis an die Systemleisten zeichnen](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge), während Text und Schaltflächen innerhalb der sicheren Bereiche bleiben. Interaktive Elemente erhalten mindestens [48 dp Berührungsfläche](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility).

## Navigation und Inhalte

```text
Start
├─ Verschlüsseln → Datei wählen → Seitenzahl → Masterkennwort → Druck-PDF
└─ Entschlüsseln → Kamera oder PDF/Bilder → Vollständigkeit → Masterkennwort → Originaltext/Datei
```

- Start: zwei gleichwertige, deutlich beschriftete Aktionen. Kein Technikformular auf der Startseite.
- Verschlüsseln: eigene Ansicht mit Zurück-Pfeil und Titel. Zuerst Datei wählen; die Seitenzahl erscheint sofort und groß. Druckdichte und Reserve folgen als Einstellungen, nachdem die Datei gewählt wurde.
- Entschlüsseln: eigene Ansicht mit Zurück-Pfeil und Titel. Kamera und Dateiimport sind gleich gut erreichbar. Die App zeigt `x von y Codes`; erst nach vollständiger Prüfung folgt das Masterkennwort.
- Diagnosen und Fehlermeldungen gehören in den jeweiligen Ablauf. Demo und Produktivmodus müssen eindeutig unterscheidbar bleiben; die unverschlüsselte Demo erhält keine Gestaltung, die ein geschütztes Archiv suggeriert.

## Visuelle Regeln

| Element | Entwurf |
| --- | --- |
| Grundfläche | Warmes, fast weißes Grau `#F8F7FD`; dunkles Gegenstück `#101117` |
| Primärfarbe | Gedämpftes Violett `#5A4AA8`; im Dunkelmodus helleres `#C8B9FF` |
| Verschlüsseln | Tonale violette Fläche `#EAE4FA` |
| Entschlüsseln | Tonale grüne Fläche `#E2F2EC` |
| Text | Dunkel `#211E29`, sekundär `#676473`; im Dunkelmodus entsprechend helle Rollen |
| Formen | Große Aktionsflächen mit rund 28 dp, Knöpfe mit rund 18 dp |
| Abstand | 20–24 dp Seitenrand; 12–16 dp zwischen zusammengehörigen Elementen |
| Typografie | Große prägnante Überschrift, 14–16 sp Fließtext, mindestens 12 sp Nebeninformation; Systemskalierung respektieren |

Farben sind eine Ersatzpalette für Geräte ohne dynamische Farbgebung. Die endgültige Android-Oberfläche soll die Material-3-Farbrollen verwenden, statt feste Hexwerte in jede Komponente einzutragen. Die Formen und Abstände sind Entwurfswerte, die auf dem Gerät mit großer Schrift und Querformat geprüft werden.

## Text und Interaktion

- Aktionstitel heißen durchgehend **Verschlüsseln** und **Entschlüsseln**.
- Auf der Startseite stehen Folgen der Aktion in Alltagssprache: „Textdatei als geschützte QR-Seiten ausgeben“ und „QR-Codes scannen oder eine Datei laden“.
- Die Seite zeigt nach Dateiauswahl primär die Zahl der Druckseiten, wie bereits vereinbart.
- Keine pauschale Zusage wie „absolut sicher“. Kryptografische Details und Formatversion stehen im exportierten Archiv und in der Dokumentation.
- Fortschritt, Fehler und erfolgreiche Wiederherstellung werden nicht allein durch Farbe vermittelt.

## Umsetzungsstand

Die bisherige Einseiten-Oberfläche ist in Startansicht und zwei getrennte Abläufe aufgeteilt. Die bestehende Demo-Funktion bleibt bis zur vollständigen CQR1-Implementierung sichtbar als **unverschlüsselter Test** gekennzeichnet.
