#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: JDK 17 is required." >&2
  exit 10
fi
JAVA_MAJOR="$(java -version 2>&1 | awk -F '[".]' '/version/ {print $2; exit}')"
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 17 ]]; then
  echo "ERROR: JDK 17 or newer is required; detected Java ${JAVA_MAJOR:-unknown}." >&2
  exit 11
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" || ! -d "$SDK_ROOT/platforms/android-35" || ! -d "$SDK_ROOT/build-tools/35.0.0" ]]; then
  echo "ERROR: Android SDK Platform 35 and Build Tools 35.0.0 are required. Set ANDROID_HOME or ANDROID_SDK_ROOT and install platforms;android-35 and build-tools;35.0.0." >&2
  exit 12
fi

if [[ -x "$ROOT/gradlew" ]]; then
  "$ROOT/gradlew" --no-daemon :app:assembleDebug
elif command -v gradle >/dev/null 2>&1; then
  GRADLE_VERSION="$(gradle --version | awk '/^Gradle / {print $2; exit}')"
  if [[ "$GRADLE_VERSION" != "8.9" ]]; then
    echo "ERROR: Gradle 8.9 is required; detected ${GRADLE_VERSION:-unknown}." >&2
    exit 13
  fi
  gradle --no-daemon :app:assembleDebug
else
  echo "ERROR: Gradle 8.9 is not installed and this source archive does not bundle the Gradle wrapper JAR." >&2
  echo "Install Gradle 8.9, or use the included GitHub Actions workflow to build the APK on a hosted runner." >&2
  exit 14
fi

APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -s "$APK" ]]; then
  echo "ERROR: Gradle completed but the expected APK is missing: $APK" >&2
  exit 15
fi
sha256sum "$APK"
echo "APK_READY=$APK"
