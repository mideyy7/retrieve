plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "io.github.mideyy7.recite.media3"
    // Apps must compile against at least this, so don't ask for a minor release.
    compileSdk = 37
    defaultConfig { minSdk = 23 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    // FakePlayer, used by the tests of both Android modules.
    sourceSets.getByName("test").kotlin.directories.add("src/testShared/kotlin")
}

kotlin {
    explicitApi()
}

dependencies {
    // Part of the public API: apps pass in a Player and read words and flows.
    api(project(":recite-core"))
    api(libs.media3.common)
    api(libs.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
