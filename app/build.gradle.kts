plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.strada.game"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.strada.game"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"

        // Vulkan probe library (app/src/main/cpp). arm64 for real devices,
        // x86_64 for emulators.
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    // NDK used by CI (see .github/workflows/android-build.yml).
    ndkVersion = "27.0.12077973"
}

dependencies {
    // WebRTC data channel for the private two-driver drive (duo.js port).
    // The STUN-only, unreliable 'strada1' channel needs no audio/video code.
    implementation("io.getstream:stream-webrtc-android:1.3.10")
}

// The simulation core is plain Java; run its golden-vector checks as part of
// the JVM test task once JUnit is available. Here they run via tools/run-tests.sh.
