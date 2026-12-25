#!/usr/bin/env bash
# Build the debug APK for installing by hand (no USB or wireless debugging)
# and put it in dist/, named after its version and commit. The version shows on
# the app's main screen. Commit first, or the name ends in "-dirty".
#
# Each version is one build: a local tag marks the commit it was built from, and
# building another commit under the same version is refused.
set -eu

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"

VERSION="$(sed -n 's/^val appVersion = "\([0-9]*\.[0-9]*\.[0-9]*\)".*/\1/p' "$PROJECT_DIR/android-app/app/build.gradle.kts")"
[ -n "$VERSION" ] || { echo "No x.y.z appVersion in app/build.gradle.kts" >&2; exit 1; }
COMMIT="$(git -C "$PROJECT_DIR" describe --always --dirty)"
TAG="v$VERSION"
if BUILT="$(git -C "$PROJECT_DIR" rev-parse -q --verify "refs/tags/$TAG")"; then
    if [ "$BUILT" != "$(git -C "$PROJECT_DIR" rev-parse HEAD)" ] || [[ "$COMMIT" == *-dirty ]]; then
        echo "$VERSION was already built from ${BUILT:0:7}. Raise appVersion in app/build.gradle.kts." >&2
        exit 1
    fi
fi

( cd "$PROJECT_DIR/android-app" && ./gradlew.bat assembleDebug )

mkdir -p "$PROJECT_DIR/dist"
rm -f "$PROJECT_DIR"/dist/PhoneAgent-*.apk
cp "$PROJECT_DIR/android-app/app/build/outputs/apk/debug/app-debug.apk" "$PROJECT_DIR/dist/PhoneAgent-$VERSION-$COMMIT.apk"
[[ "$COMMIT" == *-dirty ]] || git -C "$PROJECT_DIR" tag -f "$TAG" > /dev/null
echo "Built dist/PhoneAgent-$VERSION-$COMMIT.apk"
