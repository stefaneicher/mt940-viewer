# syntax=docker/dockerfile:1
# Reproducible build of the plugin: tests + plugin ZIP.
#   docker build --target dist --output out .
# leaves out/mt940-viewer-<version>.zip and the test reports.

# Base image pinned by digest; Renovate keeps tag and digest up to date.
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build

# Build as an unprivileged user.
RUN useradd --create-home --uid 10001 builder \
 && mkdir -p /workspace /gradle /out \
 && chown builder:builder /workspace /gradle /out
USER builder
ENV GRADLE_OPTS="-Dorg.gradle.daemon=false" \
    GRADLE_USER_HOME=/gradle
WORKDIR /workspace

# 1) Gradle wrapper, build scripts and the IntelliJ Platform SDK.
#    This layer only changes when the build configuration changes, so the
#    ~1 GB SDK download is cached by Docker (and by GitHub Actions' layer cache).
COPY --chown=builder:builder gradlew gradle.properties settings.gradle.kts build.gradle.kts ./
COPY --chown=builder:builder gradle ./gradle
COPY --chown=builder:builder config ./config
RUN ./gradlew --console=plain -q printBundledPlugins > /dev/null

# 2) Sources, tests, plugin. PLUGIN_VERSION overrides the version (used by releases).
ARG PLUGIN_VERSION=""
COPY --chown=builder:builder src ./src
COPY --chown=builder:builder samples ./samples
RUN ./gradlew --console=plain ${PLUGIN_VERSION:+-PpluginVersion=$PLUGIN_VERSION} test buildPlugin cyclonedxDirectBom \
    ; status=$? \
    ; mkdir -p /out/reports \
    && cp build/distributions/*.zip /out/ 2>/dev/null \
    ; cp build/reports/sbom/mt940-viewer.cdx.json /out/ 2>/dev/null \
    ; cp -r build/reports/tests /out/reports/ 2>/dev/null \
    ; cp -r build/test-results /out/reports/ 2>/dev/null \
    ; exit $status

FROM scratch AS dist
COPY --from=build /out/ /
