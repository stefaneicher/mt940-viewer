# MT940 Viewer – IntelliJ-Plugin

Macht SWIFT-MT940-Kontoauszüge (`.sta`, `.mt940`, `.940`) in IntelliJ IDEA und allen anderen JetBrains-IDEs lesbar.

![Geteilter Editor: Rohtext mit Highlighting und Inlay-Hints links, Buchungstabelle mit Details rechts](docs/screenshots/table.png)

*Links der Rohtext mit Syntax-Highlighting und decodierten Werten am Zeilenende, rechts Kennzahlen, Buchungstabelle mit laufendem Saldo und Details. Die gewählte Buchung ist im Text markiert.*

| Diagramm | Quick-Dokumentation (Ctrl+Q) | Saldoprüfung mit Quick-Fix |
|---|---|---|
| ![Saldoverlauf und Umsätze pro Tag](docs/screenshots/chart.png) | ![Zerlegte :61:-Zeile](docs/screenshots/doc.png) | ![Fehler im Schlusssaldo mit Korrekturvorschlag](docs/screenshots/error.png) |

## Funktionen

| Bereich | Was es macht |
|---|---|
| **Syntax-Highlighting** | Feld-Tags, Datum, Soll/Haben (D rot, C grün), Beträge, Währungen, Buchungsschlüssel, Referenzen und `?NN`-Subfelder in eigenen Farben. Anpassbar unter *Settings › Editor › Color Scheme › MT940*. |
| **Geteilter Editor** | Rohtext links, Auszugsansicht rechts: Kennzahlen (Anfangssaldo, Gutschriften, Belastungen, Schlusssaldo), filterbare und sortierbare Buchungstabelle mit laufendem Saldo, Detailbereich. Umschalten über die Editor-Symbolleiste (nur Text / geteilt / nur Ansicht). |
| **Synchronisierung** | Klick auf eine Buchung markiert die `:61:`/`:86:`-Zeilen im Text; Cursor im Text wählt die Buchung in der Tabelle. |
| **Diagramm** | Tab „Diagramm“: Saldoverlauf als Stufenlinie und Gutschriften/Belastungen pro Tag, mit Tooltip. |
| **Saldoprüfung** | Fehler, wenn Anfangssaldo + Buchungen ≠ Schlusssaldo, mit Quick-Fix (Alt+Enter) zum Korrigieren. Dazu Warnungen für fehlende Pflichtfelder, ungültige Zeilen und Währungsabweichungen. |
| **Quick-Dokumentation** | Ctrl+Q / Hover auf ein Feld zeigt Name, Format und die zerlegten Teilfelder (z. B. `:61:` in Valuta, Buchungsdatum, Soll/Haben, Betrag, Schlüssel, Referenzen; `:86:` in `?20…?33`). |
| **Inlay-Hints** | Am Zeilenende: „18.11. · +12'600.00 · Überweisung“, Salden und IBAN-Prüfung. |
| **Strukturansicht** | Auszüge und Felder im Structure-Tool-Window (Alt+7). |
| **CSV-Export** | Buchungen eines Auszugs als CSV (Semikolon-getrennt). |

Unterstützt werden Dateien mit und ohne SWIFT-Umschlag (`{1:…}{2:…}{4:` … `-}`), mehrere Auszüge pro Datei, Storno-Kennzeichen (`RC`/`RD`), der optionale Kapitalcode und strukturierte deutsche `:86:`-Felder.

## Installieren

1. ZIP vom [neuesten Release](https://github.com/stefaneicher/mt940-viewer/releases/latest) herunterladen (oder selbst bauen: `./gradlew buildPlugin`).
2. In der IDE: *Settings › Plugins › ⚙ › Install Plugin from Disk…* und das ZIP wählen.

Benötigt IntelliJ-Plattform 2025.2 oder neuer.

## Mit Docker bauen

```bash
docker build --target dist --output out .
```

Legt `out/mt940-viewer-<version>.zip` und die Testberichte in `out/reports/` ab. Der GitHub-Actions-Workflow baut genau so, das ZIP gibt es dort als Artefakt *mt940-viewer-plugin*.

## Release

Ein Tag `vX.Y.Z` oder ein manueller Start (*Actions › Release › Run workflow*, Version eingeben) startet den Workflow *Release*: Er baut das Plugin in Docker mit dieser Version und veröffentlicht es als GitHub-Release mit dem ZIP.

```bash
git tag v0.2.0 && git push origin v0.2.0
```

## Dev Container

`.devcontainer/` enthält ein Setup für JetBrains Gateway, VS Code und GitHub Codespaces (JDK 21, Gradle-Cache als Volume). Details in [`.devcontainer/README.md`](.devcontainer/README.md).

## Entwickeln

```bash
./gradlew test        # Parser- und Plugin-Tests
./gradlew runIde      # IDE-Sandbox mit installiertem Plugin starten
```

Beispieldateien liegen in [`samples/`](samples): ein Schweizer Auszug, ein deutscher Auszug mit strukturiertem `:86:` und eine Datei mit absichtlichem Zahlendreher im Schlusssaldo.

### Aufbau

- `model/` – Parser und Datenmodell ohne IDE-Abhängigkeiten (`Mt940Parser`, `Statement`, `Transaction`, Saldoprüfung)
- `lang/` – Sprache, Dateityp, Lexer, Highlighting, PSI
- `ide/` – Annotator mit Quick-Fix, Dokumentation, Inlay-Hints, Strukturansicht
- `editor/` – geteilter Editor, Buchungstabelle, Diagramm
