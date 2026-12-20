pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "MyFormAI"

include(":core:domain")
include(":backend")

// The Android app needs the Android SDK. Machines without one (for example a server
// that only runs the backend, or a quick domain test run) can skip it with
// -PskipAndroid=true.
if (providers.gradleProperty("skipAndroid").orNull != "true") {
    include(":app")
}
