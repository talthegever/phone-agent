#!/usr/bin/env bash
# Build the debug APK for installing by hand (no USB or wireless debugging)
# and put it in dist/, named after the commit it came from. The same commit
# shows in the app's log. Commit first, or the name ends in "-dirty".
set -eu

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"

( cd "$PROJECT_DIR/android-app" && ./gradlew.bat assembleDebug )

COMMIT="$(git -C "$PROJECT_DIR" describe --always --dirty)"
mkdir -p "$PROJECT_DIR/dist"
rm -f "$PROJECT_DIR"/dist/PhoneAgent-*.apk
cp "$PROJECT_DIR/android-app/app/build/outputs/apk/debug/app-debug.apk" "$PROJECT_DIR/dist/PhoneAgent-$COMMIT.apk"
echo "Built dist/PhoneAgent-$COMMIT.apk"
