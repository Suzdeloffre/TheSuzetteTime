import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.example.thesuzettetime"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.thesuzettetime"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        // Offline voice (sherpa-onnx) native libs: ARM only, to keep the APK smaller.
        // armeabi-v7a is required: the Galaxy A13 (SM-A137F) runs a 32-bit Android.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    // Personal signing key, kept OUTSIDE the repo (../../cles, next to the project folders).
    // Without the key the debug build falls back to the default Android debug key.
    val keystoreFile = rootProject.file("../../cles/keystore.properties")
    val keystore = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }
    if (!keystore.isEmpty) {
        signingConfigs {
            create("personal") {
                storeFile = file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    // Personal server address and token, prefilled at install, read from ../../cles/suzette-token.env
    // (lines "export SUZETTE_API_URL=..." and "export SUZETTE_API_TOKEN=..."). Never in the repo.
    // Without the file both are empty: the app shows the demo edition until they are typed in Settings.
    val serverFile = rootProject.file("../../cles/suzette-token.env")
    val serverValues: Map<String, String> = if (serverFile.exists()) {
        serverFile.readLines().mapNotNull { line ->
            Regex("""^\s*(?:export\s+)?([A-Z_]+)=(.*)$""").find(line)?.destructured?.let { (k, v) -> k to v.trim().trim('"') }
        }.toMap()
    } else emptyMap()
    fun quoted(v: String?) = "\"" + (v ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    defaultConfig {
        buildConfigField("String", "DEFAULT_SERVER_URL", quoted(serverValues["SUZETTE_API_URL"]))
        buildConfigField("String", "DEFAULT_API_TOKEN", quoted(serverValues["SUZETTE_API_TOKEN"]))
    }

    buildTypes {
        debug {
            if (!keystore.isEmpty) signingConfig = signingConfigs.getByName("personal")
        }
        release {
            if (!keystore.isEmpty) signingConfig = signingConfigs.getByName("personal")
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // Keep the voice model uncompressed in the APK so that it can be memory-mapped, not copied.
    androidResources { noCompress += "onnx" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Offline voice: library and model are downloaded by scripts/fetch_voice.sh (not in Git).
val voiceAar = file("libs/sherpa-onnx-1.13.8.aar")
val voiceModel = file("src/main/assets/voice/vits-piper-fr_FR-siwis-medium/fr_FR-siwis-medium.onnx")
val checkVoiceFiles by tasks.registering {
    doLast {
        if (!voiceAar.exists() || !voiceModel.exists()) {
            throw GradleException("Voix hors ligne absente (bibliothèque sherpa-onnx ou modèle Piper). Lancer : android/scripts/fetch_voice.sh")
        }
    }
}
tasks.named("preBuild") { dependsOn(checkVoiceFiles) }

dependencies {
    implementation(files("libs/sherpa-onnx-1.13.8.aar"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
