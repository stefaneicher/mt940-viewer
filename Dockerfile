# syntax=docker/dockerfile:1
# Reproducible build of the plugin: tests + plugin ZIP.
#   docker build --target dist --output out .
# leaves out/mt940-viewer-<version>.zip and the test reports.

FROM eclipse-temurin:21-jdk AS build
ENV GRADLE_OPTS="-Dorg.gradle.daemon=false" \
    GRADLE_USER_HOME=/gradle
WORKDIR /workspace

# 1) Gradle wrapper, build scripts and the IntelliJ Platform SDK.
#    This layer only changes when the build configuration changes, so the
#    ~1 GB SDK download is cached by Docker (and by GitHub Actions' layer cache).
COPY gradlew gradle.properties settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN ./gradlew --console=plain -q printBundledPlugins > /dev/null

# 2) Sources, tests, plugin. PLUGIN_VERSION overrides the version (used by releases).
ARG PLUGIN_VERSION=""
COPY src ./src
COPY samples ./samples
RUN ./gradlew --console=plain ${PLUGIN_VERSION:+-PpluginVersion=$PLUGIN_VERSION} test buildPlugin \
    ; status=$? \
    ; mkdir -p /out/reports \
    && cp build/distributions/*.zip /out/ 2>/dev/null \
    ; cp -r build/reports/tests /out/reports/ 2>/dev/null \
    ; cp -r build/test-results /out/reports/ 2>/dev/null \
    ; exit $status

FROM scratch AS dist
COPY --from=build /out/ /
