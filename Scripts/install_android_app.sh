#!/usr/bin/env bash
# Build and install the project's debug APK through Android Debug Bridge.
set -euo pipefail

usage() {
    cat <<'HELP'
Usage: install_android_app.sh [--serial DEVICE] [--install-only]

Build and install Midnight Land Navigation on one Android device.
Connect an authorized USB phone, or select a device from adb devices -l.

  --serial DEVICE  Target an ADB serial. Overrides ANDROID_SERIAL and the USB default.
  --install-only   Reuse app/build/outputs/apk/debug/app-debug.apk without Gradle or Java.
  -h, --help       Show this help.

An in-place update preserves the app's settings and data.
HELP
}

die() {
    printf 'Error: %s\n' "$*" >&2
    exit 1
}

# Default to a single USB device. The explicit flag also supports emulator and wireless serials.
serial="${ANDROID_SERIAL:-}"
install_only=false
while (($#)); do
    case "$1" in
        --serial)
            (($# >= 2)) && [[ -n "$2" && "$2" != -* ]] || die '--serial requires an ADB device serial.'
            serial="$2"
            shift 2
            ;;
        --install-only) install_only=true; shift ;;
        -h|--help) usage; exit 0 ;;
        *) die "Unknown option: $1. See --help." ;;
    esac
done

# Locate the wrapper and its debug output relative to this script, even when called from another directory.
android_project="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
apk="$android_project/app/build/outputs/apk/debug/app-debug.apk"
if [[ "$install_only" == true && ! -s "$apk" ]]; then
    die 'The debug APK is missing. Run this script without --install-only to build it.'
fi

# Prefer Platform-Tools from the configured SDK. Standalone Platform-Tools on PATH also work.
local_sdk=""
if [[ -f "$android_project/local.properties" ]]; then
    local_sdk="$(sed -n 's/^sdk[.]dir=//p' "$android_project/local.properties")"
fi
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${local_sdk:-$HOME/Android/Sdk}}}"
if [[ -x "$sdk/platform-tools/adb" ]]; then
    adb="$sdk/platform-tools/adb"
    export ANDROID_HOME="$sdk"
elif ! adb="$(command -v adb)"; then
    die 'adb was not found. Install Android SDK Platform-Tools and set ANDROID_HOME or add adb to PATH.'
fi

# Resolve the USB default to a serial before building. Every subsequent ADB command targets
# that serial so a different phone plugged in during the build cannot receive the APK.
if [[ -z "$serial" ]]; then
    if ! serial="$("$adb" -d get-serialno)" || [[ -z "$serial" || "$serial" == unknown ]]; then
        "$adb" devices -l >&2
        die 'Connect and authorize one USB phone, or use --serial to select a device from the list.'
    fi
fi
if ! state="$("$adb" -s "$serial" get-state)" || [[ "$state" != device ]]; then
    "$adb" devices -l >&2
    die "Device $serial is unavailable. Unlock it and approve the USB debugging prompt if shown."
fi

if [[ "$install_only" == false ]]; then
    # Respect the caller's Java selection. When it is unset, look for an installed Studio JBR
    # before the wrapper falls back to Java on PATH. Gradle selects its own JDK 25 daemon.
    if [[ -z "${JAVA_HOME:-}" ]]; then
        for studio_java in \
            /snap/android-studio/current/jbr \
            /opt/android-studio/jbr \
            '/Applications/Android Studio.app/Contents/jbr/Contents/Home'; do
            if [[ -x "$studio_java/bin/java" ]]; then
                export JAVA_HOME="$studio_java"
                break
            fi
        done
    fi
    [[ -f "$android_project/gradlew" ]] || die 'The Android Gradle wrapper is missing.'
    printf 'Building the Midnight Land Navigation debug APK.\n'
    (cd -- "$android_project" && sh ./gradlew :app:assembleDebug --console=plain)
    [[ -s "$apk" ]] || die "Gradle completed without producing $apk."
fi

# Reinstall in place with the project's debug signing identity. Surface any ADB failure as-is.
printf 'Installing Midnight Land Navigation on %s.\n' "$serial"
"$adb" -s "$serial" install -r "$apk"
