# Midnight Land Navigation code flow

Midnight Land Navigation is an offline Android app. The activity receives compass and satellite location updates, holds the current readings in memory, and passes them to the Jetpack Compose tabs. A tab can display the same reading in several formats without asking Android for a new one.

## Project map

| File | Role |
| --- | --- |
| [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) | Registers the launcher activity and declares foreground location permissions and optional hardware. |
| [MainActivity.kt](../app/src/main/java/com/example/midnightlandnavigation/MainActivity.kt) | Owns live readings, Android listeners, permission handling, and saved settings. |
| [NavigationScreen.kt](../app/src/main/java/com/example/midnightlandnavigation/NavigationScreen.kt) | Renders the Compass and GPS tabs, including the declination dialog and GPS status. |
| [CompassSensor.kt](../app/src/main/java/com/example/midnightlandnavigation/CompassSensor.kt) | Converts phone orientation into a magnetic heading relative to the top edge of the screen. |
| [CompassDial.kt](../app/src/main/java/com/example/midnightlandnavigation/CompassDial.kt) | Draws the moving compass card and the fixed heading and back-azimuth pointers. |
| [PaceTracker.kt](../app/src/main/java/com/example/midnightlandnavigation/PaceTracker.kt) | Combines timestamped steps with distance from the GPS starting point and completes a 100 m trial. |
| [PacePage.kt](../app/src/main/java/com/example/midnightlandnavigation/PacePage.kt) | Displays live distance, steps, and finish notices, and accepts a manually entered count. |
| [NavigationReadings.kt](../app/src/main/java/com/example/midnightlandnavigation/NavigationReadings.kt) | Converts headings, manual declination, and coordinates into their display forms. |
| [Wmm2025.java](../app/src/main/java/com/example/midnightlandnavigation/Wmm2025.java) | Evaluates the bundled World Magnetic Model from position, altitude, and date. |
| [Theme.kt](../app/src/main/java/com/example/midnightlandnavigation/ui/theme/Theme.kt) | Defines the black-on-white and white-on-black palettes. |
| [strings.xml](../app/src/main/res/values/strings.xml) | Holds the labels, messages, and display formats used by the screens. |

## Startup and lifecycle

1. Android launches `MainActivity`. In `onCreate()`, it restores the active tab from saved instance state when available. It reads the declination mode and manual value, coordinate format, accuracy units, and inverted colors setting from the `navigation` preferences file.
2. The activity sets the system bar icon colors and creates `NavigationScreen` under `MidnightLandNavigationTheme`. Compose observes the activity's state. The screen calls back into the activity when the user changes tabs or a saved setting.
3. On resume, the activity starts the compass listener when the Compass tab is active. It requests GPS updates for the GPS tab, Pace Count tab, or automatic declination when precise location is available. Tab changes reevaluate both subscriptions. Saving a declination mode reevaluates the GPS subscription.
4. On pause, the activity unregisters the active listeners and ends any ongoing pace trial. The foreground compass waits for a fresh reading when restarted. The last GPS fix can remain in memory in the same activity and is cleared if precise permission is lost. A new activity starts without a GPS fix.

```mermaid
flowchart TD
    Launcher["Android launcher"] --> Activity["MainActivity"]
    Settings["Saved preferences"] <-->|"Load and save settings"| Activity
    Sensors["Orientation sensors"] --> CompassSensor["CompassSensor"]
    CompassSensor -->|"Magnetic azimuth and status"| Activity
    GPS["Android satellite location provider"] -->|"Location fix"| Activity
    Activity -->|"Observable readings and preferences"| Screen["NavigationScreen"]
    Screen -->|"Tab changes, settings, and permission actions"| Activity
    Screen --> Compass["Compass tab and dial"]
    Screen --> Coordinates["GPS tab"]
    Screen --> Pace["Pace Count tab"]
    GPS -->|"Fixes via MainActivity"| Tracker["PaceTracker"]
    Steps["Android step detector"] --> Tracker
    Tracker -->|"Meters and steps"| Pace
    Screen -->|"Fresh fix for automatic declination"| Model["Wmm2025"]
    Model -->|"Signed correction when available"| Compass
```

## Compass reading

1. `CompassSensor.start()` requests Android's rotation-vector sensor. If that registration is unavailable, the listener uses the latest accelerometer and magnetometer samples to construct a rotation matrix. The axes are remapped to the current screen orientation so the heading follows the screen's top edge.
2. When that edge points almost straight up or down, the sensor reports a leveling status in place of a heading. Low sensor accuracy can prompt the user to recalibrate. For a usable orientation, the sensor sends magnetic azimuth in degrees to the activity.
3. `CompassPage` selects a correction. **Magnetic north** uses the sensor reading directly. **Manual declination** uses the saved signed decimal angle. **Declination from GPS** uses the model only if a usable result is available from a fresh fix. While a correction is unavailable, the screen continues to show magnetic north.
4. `heading()` adds the signed correction and wraps the angle after crossing north. For example, 100° magnetic with 12° east declination produces 112° true. The forward readout rounds to a whole degree, and the back azimuth is 180° opposite the forward bearing, wrapped into 0°–359°.
5. `CompassDial` places ticks and labels using the unrounded heading. It keeps the solid forward pointer at the top and the hollow back-azimuth pointer at the bottom. Major tick labels are 20° apart and minor ticks are 5° apart. The dial uses the available width and accounts for vertical space for the heading and controls.

In the manual dialog, the user chooses **+ East** or **− West** and enters degrees and minutes. `DeclinationParts` validates the fields and converts them to one angle for storage. Minutes can include a decimal and must be less than 60. At 180°, minutes must be zero. The draft stays in the dialog until **Save**. Opening and saving an unchanged value preserves its stored precision.

**Invert colors** updates the Compose palette and the system bar icon styles. The choice persists and applies to both tabs.

## GPS and automatic declination

1. The GPS tab requests precise access through the activity. The runtime prompt includes both coarse and fine location so Android can present the user's choices. If the user grants approximate access only, the app offers a way to enable precise access. The GPS status also covers a disabled location provider and unavailable hardware.
2. `MainActivity` subscribes to `LocationManager.GPS_PROVIDER` with a requested one-second update interval. The callback accepts fixes while subscribed and ignores timestamps older than the current fix. This uses satellite positioning and does not require a network connection for the app.
3. `fixAgeSeconds()` compares the fix with Android's monotonic elapsed-time clock. A fix is fresh while the provider is enabled and the fix is under 15 seconds old. The GPS tab can display an older position with its age while awaiting a fresh one.
4. `CoordinateFormat.format()` displays the same WGS 84 latitude and longitude in decimal degrees, degrees and decimal minutes, degrees/minutes/seconds, MGRS, or UTM. The grid formats use the NGA library and are offered for positions from 80° S through 84° N. Horizontal accuracy comes from the Android fix and can be displayed in meters or feet.
5. In automatic declination mode, the Compass tab passes a fresh fix's coordinates, altitude when available, and timestamp to `gpsDeclination()`. The bundled WMM2025 model estimates the signed correction offline. The wrapper checks the model dates (2025–2029), altitude range, and the horizontal field strength before accepting that correction.

## Pace Count

The Pace Count tab uses the existing GPS listener and requests Physical activity access on Android 10 and newer. Starting a trial requires a fix less than five seconds old and a working step detector. The starting fix becomes the origin. Each new fix updates the straight-line distance from that point, and step events update the running count independently.

At 95 m the page warns that the finish is near. The first fix at or beyond 100 m freezes the distance, displays the finish notice, and saves the step count. The tracker briefly accepts delayed step events whose timestamps are at or before the finish fix. Leaving the tab or putting the app in the background stops the trial. The previous saved result remains available if an unfinished trial is canceled. Manual entry writes the same saved 100 m count without needing either sensor.

## Build, install, and verify

[The installer](../Scripts/install_android_app.sh) resolves the repository from its own location and finds ADB in the configured Android SDK or on `PATH`. By default, it selects a single authorized USB phone and pins that device's ADB serial before starting Gradle. Use `--serial DEVICE` or `ANDROID_SERIAL` to select a different target. The explicit flag takes precedence.

The normal path runs the project's wrapper with `:app:assembleDebug`. Gradle uses the Android build settings in [app/build.gradle.kts](../app/build.gradle.kts), including SDK Platform 37, a minimum device API of 24, and the NGA conversion library dependency. The project requests a [JDK 25 Gradle daemon](../gradle/gradle-daemon-jvm.properties). The installer respects `JAVA_HOME` when set and can use a bundled Android Studio runtime to start the wrapper.

Gradle packages the launcher artwork from the Android resources. The editable drawing is [assets/white-lotus.svg](../assets/white-lotus.svg). Android uses a vector foreground and a separate background for adaptive launcher icons, with WebP resources for older devices.

The installer sends `app/build/outputs/apk/debug/app-debug.apk` to the selected device with `adb install -r`. This replaces a compatible debug build in place and preserves the app's data. With `--install-only`, it uses the existing APK and skips Gradle and Java.

From the repository root:

```bash
bash Scripts/install_android_app.sh
./gradlew :app:testDebugUnitTest :app:lintDebug
```

[NavigationReadingsTest.kt](../app/src/test/java/com/example/midnightlandnavigation/NavigationReadingsTest.kt) covers heading wraparound and reciprocal bearings, manual declination conversion and boundaries, coordinate formatting and carry, and WMM2025 reference values. To exercise the Android integration, open the installed app, turn the phone while holding it flat, save a manual correction, switch the color palette, and check the GPS tab with precise location enabled and a clear view of the sky.
