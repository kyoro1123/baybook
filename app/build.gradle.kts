import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// local.properties is not exposed as project properties by default —
// load it explicitly so secrets never end up in gradle.properties (which may be committed).
val localProperties = Properties().also { props ->
    rootProject.file("local.properties").takeIf { it.exists() }
        ?.inputStream()?.use { props.load(it) }
}

/**
 * Which build is on the phone, readable at a glance.
 *
 * The version code counts commits, so every build from a newer commit installs over an
 * older one without anybody bumping a number; the commit hash goes into the version name
 * and onto the settings screen, so acceptance testing can name exactly what it tested.
 * Falls back to fixed values outside a git checkout (a source archive, say).
 */
fun git(vararg args: String): String? = runCatching {
    providers.exec { commandLine("git", *args) }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() }

val commitCount = git("rev-list", "--count", "HEAD")?.toIntOrNull() ?: 1
val commitHash = git("rev-parse", "--short=7", "HEAD") ?: "unknown"

/**
 * One signing key for every build, local and CI alike.
 *
 * Android refuses to install an update signed by a different key, and the default debug
 * key is generated per machine — so a debug build from this laptop and one from CI could
 * never replace each other without uninstalling, which takes the reader's books with it.
 * Read from local.properties or the environment, never from the repository. When absent
 * (a fresh clone), builds fall back to the machine's debug key and still work.
 */
fun secret(name: String): String? =
    localProperties.getProperty(name)?.takeIf { it.isNotBlank() }
        ?: System.getenv(name)?.takeIf { it.isNotBlank() }

val keystorePath = secret("READIO_KEYSTORE")
val hasReleaseKey = keystorePath != null && file(keystorePath).exists()

android {
    namespace = "com.example.readio"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.readio"
        minSdk = 24
        targetSdk = 36
        versionCode = commitCount
        versionName = "2.1 ($commitHash)"
        buildConfigField("String", "COMMIT", "\"$commitHash\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // TTS credentials are user-provided via Settings, not baked into the build.
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("readio") {
                storeFile = file(keystorePath!!)
                storePassword = secret("READIO_KEYSTORE_PASSWORD")
                keyAlias = secret("READIO_KEY_ALIAS") ?: "readio"
                keyPassword = secret("READIO_KEY_PASSWORD") ?: secret("READIO_KEYSTORE_PASSWORD")
            }
        }
    }

    // ML Kit ships a 15 MB native translation library per ABI. Bundling all four puts
    // 60 MB of native code in one APK, of which a device uses a quarter.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug {
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("readio")
        }
        release {
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("readio")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    testOptions {
        unitTests {
            // Robolectric renders Compose on the JVM for the screenshot tests.
            isIncludeAndroidResources = true
            all { test ->
                // Robolectric downloads its Android images at run time, outside Gradle's
                // repositories. A machine that cannot reach Maven Central names a
                // mirror in local.properties (ROBOLECTRIC_REPO); CI uses the default.
                secret("ROBOLECTRIC_REPO")?.let {
                    test.systemProperty("robolectric.dependency.repo.url", it)
                }
                test.systemProperty("readio.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
            }
        }
    }
}

dependencies {
    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    // AndroidX core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // Lifecycle + ViewModel
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)

    // Navigation
    implementation(libs.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Background work
    implementation(libs.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.hilt.work.compiler)

    // Network
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // DataStore
    implementation(libs.datastore.preferences)

    // Media3
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    // Epub parsing
    implementation(libs.jsoup)

    // Frosted glass: backdrop blur over the content behind bars and cards
    implementation(libs.haze)

    // ML Kit Translation (offline, ~15 MB per language pair, downloaded on demand)
    implementation("com.google.mlkit:translate:17.0.3")

    // Test
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
