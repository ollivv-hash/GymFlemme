// Google's mirror of Maven Central first (same artifacts, same checksums): repo.maven.apache.org answers HTTP 429 to
// CI runners and proxied downloads since December 2026; Maven Central stays as the fallback.
val centralMirror = "https://maven-central.storage-download.googleapis.com/maven2/"

pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven(centralMirror) { name = "MavenCentralMirror" }
        mavenCentral()
    }
}

rootProject.name = "Forme"
include(":app")
