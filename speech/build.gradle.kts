// On-device speech recognition for Retrieve. Kept out of Recite (which takes a transcript from any
// source) and out of the search engine's native library.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.mideyy7.retrieve.speech"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    ndkVersion = "30.0.16248370"
    defaultConfig {
        minSdk = 29
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                // Optimised in debug builds too: unoptimised, the model is far slower than real time.
                arguments += "-DCMAKE_BUILD_TYPE=Release"
                targets += "retrieve_speech"
            }
        }
        consumerProguardFiles("consumer-rules.pro")
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":recite-core"))
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}
