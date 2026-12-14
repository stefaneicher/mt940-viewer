import io.gitlab.arturbosch.detekt.Detekt
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask.FailureLevel

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.2.20"
    id("org.jetbrains.intellij.platform") version "2.20.1"
    id("io.gitlab.arturbosch.detekt") version "1.23.8"
    id("org.jetbrains.kotlinx.kover") version "0.9.11"
    id("org.cyclonedx.bom") version "3.6.1"
}

group = "io.github.stefaneicher.mt940"
version = providers.gradleProperty("pluginVersion").getOrElse("0.2.1")

repositories {
    intellijPlatform {
        defaultRepositories()
    }
    mavenCentral()
}

dependencies {
    intellijPlatform {
        intellijIdeaCommunity("2025.2.6.5")
        testFramework(TestFrameworkType.Platform)
        pluginVerifier()
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
}

kotlin {
    jvmToolchain(21)
}

intellijPlatform {
    buildSearchableOptions = false
    instrumentCode = false
    // Plugin signing (Marketplace ZIP signer). The values come from the environment,
    // only the release job sets them: see SECURITY.md.
    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }
    pluginConfiguration {
        // "What's New" in the Marketplace: the newest section of CHANGELOG.md as HTML.
        changeNotes = providers.fileContents(layout.projectDirectory.file("CHANGELOG.md")).asText.map { changelog ->
            val section = changelog.split(Regex("(?m)^## ")).drop(1).firstOrNull().orEmpty()
            section.lines().drop(1).filter { it.startsWith("- ") }
                .map { it.removePrefix("- ").trim().replace("&", "&amp;").replace("<", "&lt;") }
                .joinToString("", "<ul>", "</ul>") { "<li>$it</li>" }
        }
        ideaVersion {
            sinceBuild = "252"
            untilBuild = provider { null }
        }
    }
    // Checks binary compatibility against real IDE builds: the oldest supported and the newest release.
    pluginVerification {
        failureLevel = listOf(
            FailureLevel.COMPATIBILITY_PROBLEMS,
            FailureLevel.INVALID_PLUGIN,
            FailureLevel.MISSING_DEPENDENCIES,
            FailureLevel.SCHEDULED_FOR_REMOVAL_API_USAGES,
            FailureLevel.INTERNAL_API_USAGES,
            FailureLevel.NON_EXTENDABLE_API_USAGES,
            FailureLevel.OVERRIDE_ONLY_API_USAGES,
            FailureLevel.PLUGIN_STRUCTURE_WARNINGS,
        )
        ides {
            create("IC", "2025.2.6.5")
            create("IU", providers.gradleProperty("verifierLatestIde").getOrElse("2026.3.1"))
        }
    }
}

// Static analysis: detekt with the default rule set plus config/detekt.yml; SARIF for GitHub code scanning.
detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("config/detekt.yml"))
    parallel = true
}

tasks.withType<Detekt>().configureEach {
    jvmTarget = "21"
    reports {
        html.required = true
        sarif.required = true
        xml.required = false
        txt.required = false
        md.required = false
    }
}

// detekt 1.23 ships its own Kotlin compiler; keep its classpath on the version it was built with.
configurations.matching { it.name == "detekt" }.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin") useVersion("2.0.21")
    }
}

// Coverage: the parser and model are the core logic and must stay well tested.
kover {
    reports {
        filters {
            excludes {
                // Swing UI is exercised manually and through the platform tests only.
                packages("dev.mt940viewer.editor")
            }
        }
        verify {
            rule("Line coverage of the plugin logic") {
                minBound(70)
            }
        }
    }
}

// SBOM of what ships in the plugin ZIP (runtime classpath).
tasks.cyclonedxDirectBom {
    includeConfigs = listOf("runtimeClasspath")
    jsonOutput = file("build/reports/sbom/mt940-viewer.cdx.json")
    xmlOutput.unsetConvention()
}


// The release job signs the ZIP that CI built and tested: ./gradlew signPlugin -PsignInput=<zip>.
// Without the property, signPlugin signs this project's own buildPlugin output.
tasks.signPlugin {
    archiveFile = layout.file(providers.gradleProperty("signInput").map { File(it).absoluteFile })
        .orElse(tasks.buildPlugin.flatMap { it.archiveFile })
}

tasks.verifyPluginSignature {
    inputArchiveFile = tasks.signPlugin.flatMap { it.signedArchiveFile }
}
