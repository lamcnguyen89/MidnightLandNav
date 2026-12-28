# Midnight Land Navigation

Midnight Land Navigation is an offline compass and GPS app built with Kotlin and Jetpack Compose.

- **Compass** shows degrees and one of eight directions. Open **Declination** to choose magnetic north, enter a manual correction in degrees and minutes with **+ East** or **− West**, or calculate the correction from a fresh GPS fix using the bundled WMM2025 model. GPS mode displays magnetic north while a correction is unavailable.
- **GPS** shows satellite coordinates in decimal degrees, degrees and decimal minutes, degrees, minutes and seconds, MGRS, or UTM. The screen shows how old the fix is and lets you view estimated horizontal accuracy in meters or feet. MGRS and UTM are available between 80° S and 84° N.
- **Pace Count** uses GPS and the phone’s step detector for a straight 100 m trial. It displays live meters and steps, warns at 95 m, and saves the count at 100 m. The saved count can also be entered manually.

The GPS tab and GPS-based declination use Android’s **Precise location** permission while the app is open. The compass and manual correction work without location access.

## Set up the project

1. Open the repository root in Android Studio.
2. Install Android SDK Platform 37 through SDK Manager. Install Android SDK Platform-Tools if you plan to use `adb`.
3. Sync the project with Gradle. The Gradle wrapper pins Gradle 9.6.0, and the project requests JDK 25 for the Gradle daemon. For command-line builds, make JDK 25 available and set `JAVA_HOME` to its installation directory if needed.

The app supports Android API 24 and later. Android Studio configures the SDK path in `local.properties`. For a command-line setup, set `ANDROID_HOME` to your Android SDK directory.

## Build and test

From the repository root on Linux or macOS, run:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On Windows, run:

```bat
gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Run `:app:connectedDebugAndroidTest` with the Gradle wrapper to run instrumented tests on a connected phone or emulator.

## Install on a phone

Use Android Studio's Run action or enable USB debugging, connect and authorize the phone, and run the installer from the repository root in Bash:

```sh
bash Scripts/install_android_app.sh
```

Use `--serial DEVICE` to select a device from `adb devices -l` or `--install-only` to reuse the existing debug APK.

[Code flow and project map](Documents/Code_Flow.md)
