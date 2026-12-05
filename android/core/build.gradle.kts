plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    // Kein jvmToolchain(): das würde eine automatische JDK-Bereitstellung erfordern.
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    // Nur die Laufzeit (JsonElement-API) – kein Compiler-Plugin nötig.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // QR-Codes im Bildschirmfoto erkennen (QrCodes). Reines Java, Apache-2.0.
    api("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
}
