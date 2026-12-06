pluginManagement {
    // Resolve KSP directly to its implementation artifact. Some CI repository mirrors
    // intermittently fail to serve the Gradle plugin marker even when the implementation
    // artifact is available from Maven Central.
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "com.google.devtools.ksp") {
                useModule("com.google.devtools.ksp:symbol-processing-gradle-plugin:${requested.version}")
            }
        }
    }
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Scoped mirror fallback for the Foojay settings-plugin marker and implementation.
        // Keep the content filter narrow: an unrestricted mirror here previously made
        // unrelated plugin markers (notably KSP) resolve inconsistently on CI.
        maven("https://maven.aliyun.com/repository/gradle-plugin") {
            content {
                includeGroup("org.gradle.toolchains.foojay-resolver-convention")
                includeGroup("org.gradle.toolchains.foojay-resolver")
                // Foojay resolver implementation artifact is published under this group.
                includeGroup("org.gradle.toolchains")
            }
        }
        // Foojay implementation is hosted on Maven Central (group org.gradle.toolchains).
        // Use the Google-hosted Central mirror first to avoid shared-runner HTTP 429s.
        maven("https://maven-central.storage-download.googleapis.com/maven2") {
            content {
                includeGroup("org.gradle.toolchains")
                // KSP's implementation artifact is published to Maven Central, not the
                // Gradle Plugin Portal. Keep the direct-module fallback reachable on CI.
                includeGroup("com.google.devtools.ksp")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Google's CDN mirror of Maven Central, ahead of the default endpoint:
        // GitHub runner shared IPs get HTTP 429 from repo.maven.apache.org.
        // Kept separate from pluginManagement so plugin markers keep using the
        // official plugin repositories (a mirror there broke KSP resolution).
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "Stun"
include(":core")
include(":app")
include(":dbwebui")
include(":tv")
include(":car")
include(":wear")
include(":xr")
include(":xr-horizon")
