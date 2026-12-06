import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.meta.spatial.plugin)
}

val gitHash = providers.exec {
    commandLine("git", "rev-parse", "--short=7", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }.getOrElse("unknown")

val baseVersionName = "1.12"
val baseVersionCode = 50013
val versionSegment = baseVersionCode / 10_000 * 10_000
val versionCodeBase = baseVersionCode - versionSegment
val ciRunNumber = providers.environmentVariable("CI_RUN_NUMBER")
    .map { it.trim().toIntOrNull() ?: 0 }
    .getOrElse(0)
val ciBuild = ciRunNumber > 0

val autoVersionCode = if (ciBuild) {
    val releaseTagCount = providers.exec {
        commandLine("git", "tag", "--list", "v*")
        isIgnoreExitValue = true
    }.standardOutput.asText.getOrElse("").trim().lineSequence().count { it.isNotEmpty() }
    versionSegment + versionCodeBase + (releaseTagCount + 1)
} else baseVersionCode

val ciVersionNameOverride = if (ciBuild) {
    providers.environmentVariable("CI_VERSION_NAME").map { it.trim() }.getOrElse("")
} else ""

val autoVersionName = if (ciBuild) {
    ciVersionNameOverride.ifEmpty {
        val commitCount = providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.getOrElse("0").trim()
        val buildDate = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE)
        "v1.0.$buildDate.$commitCount-$gitHash"
    }
} else baseVersionName

if (ciBuild) {
    println(":${project.name} versionName=$autoVersionName versionCode=$autoVersionCode (CI run #$ciRunNumber)")
}

val ciSignStoreFile = providers.gradleProperty("android.injected.signing.store.file").orNull

// Compose compiler mapping augmentation is optional R8 metadata, not required by the Horizon UI.
// Keep minification enabled without depending on a separate mapping artifact.
composeCompiler {
    includeComposeMappingFile = false
}

android {
    signingConfigs {
        if (ciSignStoreFile != null) {
            create("ciRelease") {
                storeFile = file(ciSignStoreFile)
                storePassword = providers.gradleProperty("android.injected.signing.store.password").orNull
                keyAlias = providers.gradleProperty("android.injected.signing.key.alias").orNull
                keyPassword = providers.gradleProperty("android.injected.signing.key.password").orNull
            }
        }
    }

    namespace = "app.fjj.stun.xr.horizon"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "app.fjj.stun"
        minSdk = 34
        // Meta Horizon Store requires API 34 for apps that include an immersive entry point.
        // API 35–37 is only accepted for 2D-only panel apps.
        targetSdk = 34
        versionCode = autoVersionCode
        versionName = autoVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf(
            "META-INF/INDEX.LIST",
            "META-INF/io.netty.versions.properties",
            "META-INF/DEPENDENCIES",
            "META-INF/LICENSE",
            "META-INF/LICENSE.txt",
            "META-INF/license.txt",
            "META-INF/NOTICE",
            "META-INF/NOTICE.txt",
            "META-INF/notice.txt",
            "META-INF/ASL2.0",
            "META-INF/*.kotlin_module",
            "META-INF/AL2.0",
            "META-INF/LGPL2.1"
        )
    }

    buildTypes {
        release {
            versionNameSuffix = if (ciBuild) "" else "-release+$gitHash"
            signingConfig = ciSignStoreFile?.let { signingConfigs.getByName("ciRelease") }
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isProfileable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            versionNameSuffix = if (ciBuild) "" else "-debug+$gitHash"
            packaging.jniLibs.keepDebugSymbols.add("**/*.so")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    implementation(files("../core/libs/myssh-classes.jar"))
    debugImplementation(files("../core/libs/myssh.debug-slim.aar"))
    releaseImplementation(files("../core/libs/myssh.release-slim.aar"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.meta.spatial.sdk.base)
    implementation(libs.meta.spatial.sdk.compose)
    implementation(libs.meta.spatial.sdk.toolkit)
    implementation(libs.meta.spatial.sdk.vr)

    debugImplementation(libs.debugoverlay)
    debugImplementation(libs.debugoverlay.okhttp)
    debugImplementation(libs.debugoverlay.timber)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

spatial {
    // Spatial UI does not require analytics; keep SDK usage-data collection disabled.
    allowUsageDataCollection.set(false)
}
