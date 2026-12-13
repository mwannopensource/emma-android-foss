#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -d "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home" ]; then
  export JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
fi

if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Library/Android/sdk" ]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi

export PATH="${JAVA_HOME:+${JAVA_HOME}/bin:}${ANDROID_HOME}/platform-tools:${PATH}"

KEYSTORE="app/emma-release.keystore"
if [ -n "${EMMA_KEYSTORE_PASSWORD:-}" ] && [ ! -f "$KEYSTORE" ]; then
  echo "Generating release signing keystore..."
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "${EMMA_KEYSTORE_PASSWORD}" \
    -alias "${EMMA_KEY_ALIAS:-emma-release}" \
    -keypass "${EMMA_KEY_PASSWORD:-${EMMA_KEYSTORE_PASSWORD}}" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "${EMMA_CERT_DNAME:-CN=Wannlabs Emma, OU=Mobile, O=Wannlabs, C=CA}"
fi

VERSION_NAME="1.19.0"
VERSION_CODE=30

echo "Running unit tests (directDebug & fdroidDebug)..."
./gradlew testDirectDebugUnitTest testFdroidDebugUnitTest --no-daemon

echo "Building direct release APK + F-Droid release APK..."
./gradlew assembleDirectRelease assembleFdroidRelease --no-daemon

if [ -f "$ROOT/app/build/outputs/apk/direct/release/app-direct-release.apk" ]; then
  DIRECT_SRC="$ROOT/app/build/outputs/apk/direct/release/app-direct-release.apk"
else
  DIRECT_SRC="$ROOT/app/build/outputs/apk/direct/release/app-direct-release-unsigned.apk"
fi
if [ -f "$ROOT/app/build/outputs/apk/fdroid/release/app-fdroid-release.apk" ]; then
  FDROID_SRC="$ROOT/app/build/outputs/apk/fdroid/release/app-fdroid-release.apk"
else
  FDROID_SRC="$ROOT/app/build/outputs/apk/fdroid/release/app-fdroid-release-unsigned.apk"
fi
if [ ! -f "$DIRECT_SRC" ]; then
  echo "ERROR: Direct APK not found at $DIRECT_SRC" >&2
  exit 1
fi
if [ ! -f "$FDROID_SRC" ]; then
  echo "ERROR: F-Droid APK not found at $FDROID_SRC" >&2
  exit 1
fi

mkdir -p "$ROOT/releases"
APK_DEST="$ROOT/releases/Wannlabs-Olvie-${VERSION_NAME}.apk"
FDROID_DEST="$ROOT/releases/Wannlabs-Olvie-${VERSION_NAME}-fdroid.apk"
cp "$DIRECT_SRC" "$APK_DEST"
cp "$DIRECT_SRC" "$ROOT/releases/Wannlabs-Olvie.apk"
cp "$FDROID_SRC" "$FDROID_DEST"
cp "$FDROID_SRC" "$ROOT/releases/Wannlabs-Olvie-fdroid.apk"

SHA256="$(shasum -a 256 "$APK_DEST" | awk '{print $1}')"
cat > "$ROOT/releases/emma-android-update.json" <<EOF
{
  "versionCode": ${VERSION_CODE},
  "versionName": "${VERSION_NAME}",
  "apkUrl": "https://wannlabs.com/downloads/Wannlabs-Olvie-${VERSION_NAME}.apk",
  "sha256": "${SHA256}",
  "notes": "Rebranded Emma to Olvie across the full Android suite plus Olvie AR Platform for Android XR Glasses & Phone Simulator: Power Scouter (live power level scanner + Over-9000 overload visor), MonsterDex AR (creature/item/card scanner + catchable Dex collection), Olvie Live Vision, Live OCR & Translate spatial pins, installable starter lenses (T.A.C.S., A.E.G.I.S., Card Forge, NutriScan), AI Custom Lens Builder, IMU head-tilt parallax, optical waveguide simulator, and real Jetpack XR Projected eyewear support."
}
EOF

echo ""
echo "APKs built successfully:"
ls -lh "$APK_DEST" "$FDROID_DEST"
