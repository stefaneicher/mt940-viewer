# Dev Container

Öffnet das Projekt in einem Container mit JDK 21 und Gradle-Cache-Volume.

- **IntelliJ / JetBrains Gateway:** *File › Remote Development › Dev Containers* → Repository wählen.
- **VS Code:** *Dev Containers: Reopen in Container*.
- **GitHub Codespaces:** *Code › Codespaces › Create codespace*.

Beim ersten Start lädt `postCreateCommand` das IntelliJ-SDK (~1 GB) in das Volume `mt940-viewer-gradle`; danach geht es schnell.

```bash
./gradlew test          # Tests
./gradlew buildPlugin   # build/distributions/mt940-viewer-<version>.zip
```

`./gradlew runIde` braucht eine grafische Oberfläche und läuft deshalb nicht im Container. Zum Ausprobieren das ZIP in der lokalen IDE installieren (*Settings › Plugins › ⚙ › Install Plugin from Disk…*).
