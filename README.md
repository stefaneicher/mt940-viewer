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

## Build-Pipeline und Sicherheit

| Stufe | Werkzeug | Wann |
|---|---|---|
| Build und Tests | Docker (gepinntes JDK-Image, ohne root), Gradle | jeder Push / PR |
| Testabdeckung | Kover, mindestens 70 % Zeilen der Plugin-Logik | jeder Push / PR |
| Statische Analyse | detekt → GitHub Code Scanning | jeder Push / PR |
| Kompatibilität | IntelliJ Plugin Verifier gegen 2025.2 und die neueste IDE | jeder Push / PR |
| SAST | CodeQL (Kotlin und GitHub-Actions-Workflows) | jeder Push / PR, wöchentlich |
| Abhängigkeiten | Dependency Review (blockiert PRs ab Schweregrad „moderate“), Dependency Graph → Dependabot-Alerts, Renovate | PR / main / wöchentlich |
| Workflow-Sicherheit | zizmor, Actions auf Commit-SHAs gepinnt, minimale Token-Rechte | jeder Push / PR |
| Projekt-Hygiene | OpenSSF Scorecard | main, wöchentlich |
| Secrets | GitHub Secret Scanning mit Push-Schutz | immer |
| Release | nur nach grünem CI-Gate, ohne Caches, mit SBOM, `SHA256SUMS` und SLSA-Provenance | Tag / manuell |

Details und Meldeweg für Sicherheitslücken: [SECURITY.md](SECURITY.md).

```bash
./gradlew detekt test koverVerify verifyPlugin   # dieselben Prüfungen lokal
```

## Mit Docker bauen

```bash
docker build --target dist --output out .
```

Legt `out/mt940-viewer-<version>.zip` und die Testberichte in `out/reports/` ab. Der GitHub-Actions-Workflow baut genau so, das ZIP gibt es dort als Artefakt *mt940-viewer-plugin*.

## Release

Ein Tag `vX.Y.Z` oder ein manueller Start auf `main` (*Actions › Release › Run workflow*, Version eingeben) startet den Workflow *Release*: Er führt die komplette CI-Prüfung aus, baut das Plugin in Docker mit dieser Version und veröffentlicht ZIP, SBOM und Prüfsummen als GitHub-Release mit Herkunftsnachweis.

```bash
git tag v0.2.0 && git push origin v0.2.0
```

## JetBrains Marketplace

Plugin-ID `io.github.stefaneicher.mt940`. Ist das Secret `JETBRAINS_MARKETPLACE_TOKEN` im Environment `release` hinterlegt, lädt der Release-Workflow jede neue Version automatisch in den Marketplace (danach prüft JetBrains sie). Was neu ist, steht in [CHANGELOG.md](CHANGELOG.md); der oberste Abschnitt erscheint im Marketplace als „What's New“.

Die erste Version muss einmal von Hand auf plugins.jetbrains.com hochgeladen werden; bis dahin überspringt der Workflow den Upload mit einer Warnung.

### Signierung

Der Release-Job signiert die getestete ZIP und prüft die Signatur, sobald diese Secrets im Environment `release` liegen: `CERTIFICATE_CHAIN`, `PRIVATE_KEY`, `PRIVATE_KEY_PASSWORD`. Schlüssel lokal erzeugen und eintragen:

```bash
openssl genpkey -aes-256-cbc -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out private.pem
openssl req -key private.pem -new -x509 -days 3650 -subj "/CN=MT940 Viewer" -out chain.crt
gh secret set CERTIFICATE_CHAIN --env release < chain.crt
gh secret set PRIVATE_KEY --env release < private.pem
gh secret set PRIVATE_KEY_PASSWORD --env release
```

## Lizenz

[Apache 2.0](LICENSE)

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
