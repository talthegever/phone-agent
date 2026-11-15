#!/usr/bin/env bash
# Build the debug APK with JDK 17 (not Android Studio's bundled JBR - see
# CLAUDE.md section 6), install it over any existing install, restore the
# USB reverse tunnel so the phone can reach the brain server at
# 127.0.0.1:8787 regardless of wifi, and relaunch the app.
#
# Uses `adb install -r`, never `adb shell am force-stop`: a force-stop
# cancels the app's scheduled reminder alarms (standard Android behaviour),
# and - if CloseApp's accessibility service ever comes back - MIUI flips the
# device's global accessibility toggle off without self-healing. A plain
# reinstall does neither.

set -eu

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
ANDROID_DIR="$PROJECT_DIR/android-app"
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
APK="$ANDROID_DIR/app/build/outputs/apk/debug/app-debug.apk"

export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"

echo "PhoneAgent: building debug APK..."
( cd "$ANDROID_DIR" && ./gradlew.bat assembleDebug )

echo "PhoneAgent: installing (adb install -r, never force-stop)..."
"$ADB" install -r "$APK"

echo "PhoneAgent: restoring reverse tunnel (phone's 127.0.0.1:8787 -> this PC)..."
"$ADB" reverse tcp:8787 tcp:8787

echo "PhoneAgent: relaunching app..."
"$ADB" shell am start -n com.phoneagent.app/.ui.MainActivity

echo "PhoneAgent: done. In the app's Settings screen, server address should be 127.0.0.1:8787."
