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
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Für Sideloading ohne eigenen Keystore mit dem Debug-Schlüssel signieren.
            // Für eine Veröffentlichung durch eine eigene signingConfig ersetzen!
            signingConfig = signingConfigs.getByName("debug")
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
