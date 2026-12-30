import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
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

// Qualcomm's Hexagon SDK, for the voice on the NPU. Without it the app is CPU-only.
val hexagonSdk = secret("HEXAGON_SDK_ROOT")
val htpLibs = layout.buildDirectory.dir("htp").get().asFile

val keystorePath = secret("BAYBOOK_KEYSTORE")
val hasReleaseKey = keystorePath != null && file(keystorePath).exists()

android {
    namespace = "app.baybook"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "app.baybook"
        // 12 brings the CPU features the voice needs to every phone fast enough to run it.
        minSdk = 31
        targetSdk = 36
        versionCode = commitCount
        versionName = "3.6.2-beta.1 ($commitHash)"

        // The voice and the translator run on 64-bit ARM with dot-product and i8mm
        // instructions; nothing else could keep up with speech in real time.
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release")
                if (hexagonSdk != null) {
                    arguments += listOf(
                        "-DHEXAGON_SDK_ROOT=$hexagonSdk",
                        "-DHEXAGON_TOOLS_ROOT=$hexagonSdk/tools/HEXAGON_Tools/19.0.04",
                        "-DHTP_LIB_DIR=${htpLibs.invariantSeparatorsPath}",
                    )
                }
                // Only the app's two libraries: the plugin otherwise builds every target it
                // can see, ggml's tools included.
                targets += listOf("baybook_tts", "baybook_mt")
            }
        }
    }

    ndkVersion = "30.0.16248370"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }

    if (hexagonSdk != null) {
        sourceSets["main"].jniLibs.srcDir(htpLibs)
        packaging.jniLibs {
            // The NPU's loader wants files, not entries inside the APK, and Android's strip
            // tool does not know the NPU's format.
            useLegacyPackaging = true
            keepDebugSymbols += "**/libggml-htp-*.so"
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = secret("BAYBOOK_KEYSTORE_PASSWORD")
                // The alias inside the existing key file, which predates the name Baybook.
                keyAlias = secret("BAYBOOK_KEY_ALIAS") ?: "readio"
                keyPassword = secret("BAYBOOK_KEY_PASSWORD") ?: secret("BAYBOOK_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
        release {
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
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
                test.systemProperty("baybook.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
            }
        }
    }
}

// The NPU libraries come out of the native build, so packing waits for it.
tasks.matching { it.name.matches(Regex("merge(Debug|Release)JniLibFolders")) }.configureEach {
    dependsOn(name.replace(Regex("merge(.*)JniLibFolders"), "externalNativeBuild$1"))
}

dependencies {
    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // AndroidX core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // Lifecycle + ViewModel
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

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

    // DataStore
    implementation(libs.datastore.preferences)

    // Media3
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    // Epub parsing
    implementation(libs.jsoup)

    // Test
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
