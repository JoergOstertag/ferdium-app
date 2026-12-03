plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.ferdiumandroid"
    compileSdk = 35
    // Fest auf 35.0.0 (passend zu compileSdk): AGP 8.7 nimmt sonst 34.0.0 und
    // bricht ab, wenn nur build-tools 35 installiert ist (Ubuntu/sdkmanager-Setup).
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "io.github.ferdiumandroid"
        // API 26: java.util.Base64, Notification-Channels, adaptive Icons
        minSdk = 26
        targetSdk = 35
        // GitHub Actions setzt VERSION_CODE auf die laufende Build-Nummer, damit
        // jede neue APK als Update erkannt wird. Lokal/F-Droid: fester Wert.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "0.1.0"
    }

    // Release-Signatur (TODO 13). Der Schlüssel liegt NIE im Repository (öffentlich!),
    // sondern kommt über Umgebungsvariablen – in GitHub Actions aus Secrets:
    //   FERDIUM_KEYSTORE           Pfad zur .jks-Datei
    //   FERDIUM_KEYSTORE_PASSWORD  Passwort des Keystores
    //   FERDIUM_KEY_ALIAS          Alias des Schlüssels
    //   FERDIUM_KEY_PASSWORD       Passwort des Schlüssels (fehlt → wie Keystore)
    // Fehlt FERDIUM_KEYSTORE, wird mit dem Debug-Schlüssel signiert (lokales Bauen).
    // Ein FESTER Schlüssel ist Voraussetzung für Updates ohne Neuinstallation:
    // Android installiert nur über eine App mit gleicher Signatur drüber.
    val releaseKeystore = System.getenv("FERDIUM_KEYSTORE")?.let { file(it) }?.takeIf { it.isFile }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("FERDIUM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("FERDIUM_KEY_ALIAS")
                keyPassword = System.getenv("FERDIUM_KEY_PASSWORD")?.takeIf { it.isNotEmpty() }
                    ?: System.getenv("FERDIUM_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
    lint {
        // WebView-Feature-APIs sind per WebViewFeature.isFeatureSupported() abgesichert.
        disable += "RequiresFeature"
        abortOnError = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    // webkit: Profile (getrennte Cookies je Dienst), Document-Start-Skripte, X-Requested-With
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.google.android.material:material:1.12.0")
    // Rezept-Icons sind SVG (icon.svg); Android kann SVG-Dateien nicht selbst zeichnen.
    implementation("com.caverock:androidsvg-aar:1.4")
}
