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

rootProject.name = "Retrieve"
include(":app")
include(":gemma_pack")

// Recite: the open-source synced-transcript library. It knows nothing about Retrieve.
include(":recite-core", ":recite-media3", ":recite-compose", ":recite-sample")

// Retrieve's on-device speech model.
include(":speech")
