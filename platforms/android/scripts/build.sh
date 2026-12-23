#!/usr/bin/env bash
# Tests and builds the Android bridge into the addon. Needs JDK 17 and an Android SDK with platform 36.
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew --quiet testReleaseUnitTest assembleRelease
out=../godot_editor/addons/appsflyer/android
mkdir -p "$out"
cp build/outputs/aar/AppsFlyerGodotPlugin-release.aar "$out/AppsFlyerGodotPlugin.aar"
ls -l "$out/AppsFlyerGodotPlugin.aar"
