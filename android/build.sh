#!/bin/bash
# Builds Shuddhi's APK.
#   ANDROID_HOME   Android SDK (platform 34 + build-tools 34)   [default: ../../tools/android-sdk]
#   SHUDDHI_SIGNING  optional path to keystore.properties for a release-signed APK
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
TOOLS="${TOOLS:-$HERE/../../tools}"
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
export ANDROID_HOME="${ANDROID_HOME:-$TOOLS/android-sdk}"
export ANDROID_USER_HOME="${ANDROID_USER_HOME:-$TOOLS/android-user}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$TOOLS/gradle-home}"
GRADLE="${GRADLE:-$TOOLS/gradle-8.7/bin/gradle}"
echo "sdk.dir=$ANDROID_HOME" > "$HERE/local.properties"
cd "$HERE"
"$GRADLE" -q --no-daemon assembleRelease
VERSION=$(grep -m1 "versionName" app/build.gradle | sed -E "s/.*'(.*)'.*/\1/")
mkdir -p "$HERE/../dist"
cp app/build/outputs/apk/release/app-release.apk "$HERE/../dist/Shuddhi-$VERSION.apk"
echo "APK ready: $(cd "$HERE/../dist" && pwd)/Shuddhi-$VERSION.apk"
