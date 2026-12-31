// Google's own copy of Maven Central comes first: the original often turns away the test machines with "too many requests".
pluginManagement { repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral(); maven("https://jitpack.io") }
}
rootProject.name = "1-wave"
// The desktop app alone needs no Android SDK: -Pdesktop
include(":desktop")
if (providers.gradleProperty("desktop").orNull == null) include(":android")
