plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.quackify.backend.player"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 24
        externalNativeBuild {
            cmake {
                arguments("-DCMAKE_BUILD_TYPE=Release")
            }
        }
        ndk {
            // arm64 carries the NEON kernels; armeabi-v7a keeps the scalar
            // halves for the low-end devices still on it. The host harness
            // compiles the same sources straight with g++, so no device ABI
            // is owed an x86_64 build.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(project(":krespot-connect"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.dash)
    implementation(libs.okhttp)
}
