#!/bin/sh
# Installs the sample app, starts it, waits, and fails if it crashed. Used by .github/workflows/ci.yml.
set -e
APK="$1"
adb install -r "$APK"
PKG=com.retainwise.sample
echo "package: $PKG"
adb logcat -c
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1
sleep 15
adb logcat -d | grep -E "AndroidRuntime|Retainwise" | tail -40 || true
if adb logcat -d | grep -q "FATAL EXCEPTION"; then echo "The sample app crashed."; exit 1; fi
adb shell pidof "$PKG" > /dev/null || { echo "The sample app is not running."; exit 1; }
echo "The sample app started and is still running."
