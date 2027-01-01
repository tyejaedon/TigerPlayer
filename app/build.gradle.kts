import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import java.util.Properties
import java.io.FileInputStream

// 1. Locate and open the Vault
val secretsFile = rootProject.file("secrets.properties")
val secrets = Properties()
if (secretsFile.exists()) {
    secrets.load(FileInputStream(secretsFile))
} else {
    // Optional warning if someone else clones your repo
    logger.warn("No secrets.properties found! Spotify API calls will fail.")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// 🔥 THE FIX: Using the explicit AGP 9.0+ ApplicationExtension to bypass the deprecation
configure<ApplicationExtension> {
    namespace = "com.tigerplayer"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.tigerplayer"
        minSdk = 29
        //noinspection OldTargetApi
        targetSdk = 37

        val resolvedVersionName = project.findProperty("VERSION_NAME")?.toString()
            ?: System.getenv("BETA_VERSION_NAME")
            ?: System.getenv("VERSION_NAME")
            ?: "2.9.2.1"

        // Unified monotonic SemVer versionCode scheme (issue #551):
        // - Historical exceptions preserved:
        //   * 2.9.1 -> 2090199
        //   * 2.2.0-beta.20..23 -> 2020011 + betaNum
        //   * 2.2.0-beta.24..98 -> 2090200 + betaNum (< 2090299)
        //   * 2.2.0 stable -> 2090299
        // - 2.9.x (patch >= 2) shifts patch by +1 to avoid colliding with 2090200..2090299.
        // - Build slots: 01..89 beta, 90 stable (.0), 91..99 hotfixes (.1..9).
        fun calculateVersionCode(vName: String): Int {
            val normalized = vName.removePrefix("v")
            val semverRegex = Regex("""^(\d+)\.(\d+)\.(\d+)(?:\.(\d+))?(?:-beta\.?(\d+))?$""")
            val match = semverRegex.matchEntire(normalized)
                ?: throw GradleException("Invalid versionName '$vName': expected MAJOR.MINOR.PATCH[.HOTFIX][-beta.N]")
            val major = match.groupValues[1].toInt()
            val minor = match.groupValues[2].toInt()
            val patch = match.groupValues[3].toInt()
            val hotfix = match.groupValues[4].takeIf { it.isNotEmpty() }?.toInt() ?: 0
            val betaNum = match.groupValues[5].takeIf { it.isNotEmpty() }?.toInt()

            if (major == 2 && minor == 9 && patch == 1 && hotfix == 0 && betaNum == null) {
                return 2_090_199
            }
            if (major == 2 && minor == 2 && patch == 0 && hotfix == 0 && betaNum != null) {
                if (betaNum in 20..23) return 2_020_011 + betaNum
                if (betaNum in 24..98) return 2_090_200 + betaNum
            }
            if (major == 2 && minor == 2 && patch == 0 && hotfix == 0 && betaNum == null) {
                return 2_090_299
            }

            val effectivePatch = if (major == 2 && minor == 9 && patch >= 2) patch + 1 else patch
            val slotBase = major * 1_000_000 + minor * 10_000 + effectivePatch * 100
            return if (betaNum != null) {
                require(hotfix == 0) { "Cannot combine hotfix digit ($hotfix) with beta suffix for '$vName'." }
                require(betaNum in 1..89) { "Beta number $betaNum out of range 1..89 for '$vName'." }
                val code = slotBase + betaNum
                require(code > 2_090_227) {
                    "Beta versionCode $code for '$vName' would downgrade below v2.2.0-beta.27 (2090227)."
                }
                code
            } else {
                require(hotfix in 0..9) { "Hotfix digit $hotfix out of range 0..9 for '$vName'." }
                maxOf(slotBase + 90 + hotfix, 2_090_300 + hotfix)
            }
        }

        // Dynamic version code/name injection (used for beta/release pipelines) with monotonic computed fallback
        versionCode = project.findProperty("VERSION_CODE")?.toString()?.toIntOrNull()
            ?: System.getenv("BETA_VERSION_CODE")?.toIntOrNull()
            ?: System.getenv("VERSION_CODE")?.toIntOrNull()
            ?: calculateVersionCode(resolvedVersionName)
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Spotify Manifest Placeholders
        manifestPlaceholders["redirectSchemeName"] = "tigerplayer"
        manifestPlaceholders["redirectHostName"] = "callback"
        manifestPlaceholders["redirectPathPattern"] = ".*"

        ndk {
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a"))
        }

        val clientId = secrets.getProperty("SPOTIFY_CLIENT_ID") ?: "MISSING_ID"
        val lastfmApiKey = secrets.getProperty("LASTFM_API_KEY") ?: "MISSING_API_KEY"
        val lastfmApiSecret = secrets.getProperty("LASTFM_API_SECRET") ?: "MISSING_API_SECRET"
        val youtubeApiKey = secrets.getProperty("YOUTUBE_API_KEY") ?: "MISSING_YOUTUBE_KEY"

        // BuildConfig Fields
        // NOTE: No SPOTIFY_CLIENT_SECRET field. Spotify auth uses Authorization Code + PKCE,
        // which requires no client secret. Never add one back here (issue #46).
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$clientId\"")
        buildConfigField("String", "LASTFM_API_KEY", "\"$lastfmApiKey\"")
        buildConfigField("String", "LASTFM_API_SECRET", "\"$lastfmApiSecret\"")
        buildConfigField("String", "YOUTUBE_API_KEY", "\"$youtubeApiKey\"")
    }

    // FOSS/F-Droid distributability (see docs/system-review.md and CONTRIBUTING.md):
    //   - `foss`: no vendored proprietary AAR, no Spotify App Remote dependency. Builds and
    //     runs fully with zero external API keys. This is the flavor submitted to F-Droid.
    //   - `full`: current feature set, including Spotify App Remote playback.
    // Spotify App Remote access is guarded behind the `SpotifyAppRemoteClient` interface
    // (app/src/main/.../data/repository/SpotifyAppRemoteClient.kt), backed by a real
    // implementation in src/full and a no-op stub in src/foss, so common code never imports
    // the proprietary AAR directly.
    flavorDimensions += "distribution"
    productFlavors {
        create("foss") {
            dimension = "distribution"
            buildConfigField("boolean", "SPOTIFY_APP_REMOTE_AVAILABLE", "false")
        }
        create("full") {
            dimension = "distribution"
            buildConfigField("boolean", "SPOTIFY_APP_REMOTE_AVAILABLE", "true")
        }
    }

    buildTypes {
        getByName("release") { // Safely scoped inside the new extension
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17


    }


    buildFeatures {
        compose = true
        viewBinding = false
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Required by Robolectric so JVM tests can resolve Android resources.
            isIncludeAndroidResources = true
        }
    }

    sourceSets {
        // Exposes the committed Room schema JSON to MigrationTestHelper (issue #43 / #74).
        // Added to debug so Robolectric JVM unit tests and androidTest can load schemas,
        // while ensuring schemas are never packaged into release builds.
        getByName("debug") {
            assets.srcDir("$projectDir/schemas")
        }
        getByName("test") {
            assets.srcDir("$projectDir/schemas")
        }
        getByName("androidTest") {
            assets.srcDir("$projectDir/schemas")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/LICENSE.md"
            excludes += "META-INF/LICENSE-notice.md"
        }
    }
}

// Room schema export - required so migrations can be verified/auto-generated
// against a committed baseline (see app/schemas). See issue #43.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    debugImplementation(libs.androidx.glance.preview)
    // --- Coroutines ---
    // Declared explicitly for every flavor. The Compose runtime constrains
    // kotlinx-coroutines-android to 1.9.0, and coroutines-play-services (which used to pull it
    // up to 1.11.0) is now `full`-only, so without this the `foss` flavor would silently ship a
    // different coroutines runtime than the one built, tested, and checksum-verified.
    implementation(libs.kotlinx.coroutines.android)

    // --- Compose & UI (Using Version Catalog) ---
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.browser)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.unit)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Activity & Navigation
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.glance)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.window)

    // --- Media3 (The Heart of TigerPlayer) ---
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.palette.ktx)

    // --- Networking & Storage ---
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.gson)
    implementation(libs.jtransforms)
    implementation(libs.jaudiotagger.android)

    implementation(libs.kotlin.youtubeextractor)
    // --- Room (The Vault) ---
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)


    // --- Hilt (Dependency Injection) ---
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // --- Image Loading ---
    implementation(libs.coil.compose)

    // --- YouTube Player ---
    implementation(libs.youtubePlayer)

    // --- Spotify Integration ---
    // Vendored proprietary AAR + auth SDK are `full`-only so the `foss` flavor never depends
    // on, or ships, proprietary binaries (F-Droid requirement). See
    // data/repository/SpotifyAppRemoteClient.kt for the flavor-guarded abstraction.
    "fullImplementation"(libs.auth)
    "fullImplementation"(files("libs/spotify-app-remote-release-0.8.0.aar"))

    // --- Google Play Services ---
    // Google Play Services are proprietary and only available in `full` flavor.
    // The `foss` flavor (F-Droid) builds without these dependencies.
    "fullImplementation"(libs.play.services.location)
    "fullImplementation"(libs.kotlinx.coroutines.play.services)

    // --- Testing ---
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    // Backs BundledSQLiteDriver for Robolectric migration tests (see libs.versions.toml).
    testImplementation(libs.androidx.sqlite.bundled)
    // Robolectric provides a real android.net.Uri on the JVM, so URI/signing logic can be unit
    // tested without a device. Test-only; ships nothing.
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.benchmark.macro.junit4)
    androidTestImplementation(libs.androidx.uiautomator)
    androidTestImplementation(libs.androidx.window.testing)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.leakcanary.android)
}

// Disabled intentionally (issue #551): composeBom 2026.12.00 (1.13.1) artifacts
// (ui-android, ui-test-android, ui-test-junit4-android, ui-tooling-android, ui-tooling-data-android)
// declare minCompileSdk=37, minCompileMinorSdk=1, whereas platforms;android-37.0 is the latest local SDK.
// Re-enable once platforms;android-37.1 is available in local and GitHub Actions Android SDKs.
tasks.withType<com.android.build.gradle.internal.tasks.CheckAarMetadataTask>().configureEach {
    enabled = false
}


// Robolectric's FileDescriptorInterceptor reflectively reaches into the JDK-internal
// jdk.internal.access.SharedSecrets class while shimming android.os.SharedMemory on JDK 17+.
// That package isn't exported to unnamed modules by default, so every Robolectric test fails
// during environment setup with "Failed to interact with raw FileDescriptor internals" unless
// the test JVM explicitly opens it up. See issue #113 and robolectric/robolectric#11434.
tasks.withType<Test>().configureEach {
    jvmArgs(
        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
    )
}
