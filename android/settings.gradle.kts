pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ferdium-android"

// core: reine Kotlin/JVM-Logik (API, Rezepte, JS-Shim) – ohne Android testbar
// app:  die eigentliche Android-App
include(":core", ":app")
