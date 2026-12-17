# BUILD.md

## Requirements

- Android Studio (Ladybug / 2024.2 or newer recommended)
- JDK 17 or newer (the project targets Java 17)
- Android SDK Platform 35 and Build-Tools (installed by Android Studio)
- A device or emulator with OpenGL ES 3.0
- Node.js (only for regenerating golden vectors, not for the game)

## Open and build in Android Studio

1. Open the repository root in Android Studio (`File → Open`).
2. Let Gradle sync (the project pins AGP 8.7.3, Kotlin 2.0.21 and Gradle 8.9
   through the wrapper).
3. Select the `app` run configuration and a device.
4. Run.

## Command line

With an Android SDK configured (`ANDROID_HOME` or `local.properties`):

```sh
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug
```

A release build:

```sh
./gradlew :app:assembleRelease
```

The release build needs a signing configuration before it is installable;
none is committed to this repository.

## Assets

The native build reads the original vehicle meshes and music from
`app/src/main/assets/` (`models/*.car`, `audio/*.mp3`). They are copied
unmodified from `strada-source/Strada-main/public/`. Further world models are
added as their loaders are ported.

## What is in this environment

The development environment used to write this project has Node.js, a JDK and
Gradle, but **no Android SDK**, so the APK cannot be built or installed here.
The simulation core is compiled and tested with `tools/run-tests.sh`; the
Android project must be built on an SDK-equipped machine or CI.
