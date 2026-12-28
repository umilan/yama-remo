#!/bin/sh
# Publishes a new Android version in two commits on main:
#   1. the APK, sources and changelog (version.json still announces the previous version)
#   2. version.json pointing at the APK by that commit's id on jsDelivr
# A jsDelivr URL with a commit id never goes stale, unlike @main, which jsDelivr caches for hours.
# Usage: android/release.sh "commit message"   (after bumping the version and adding a changelog entry)
set -e
cd "$(dirname "$0")/.."
MSG=${1:?commit message}
TRAILER="Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01RXigPz8r7sVFLM8zd2ph79"

android/run-tests.sh || { echo "Tests failed: nothing released."; exit 1; }
android/build-apk.sh >/dev/null
# every Android call must exist on the tablet's Android 4.2 (else it crashes with NoSuchMethodError)
A17="$HOME/.cache/yamaremo/android-all-4.2.2_r1.2-robolectric-r1.jar"
if [ ! -f "$A17" ]; then
    mkdir -p "$(dirname "$A17")"
    curl -sfL -o "$A17" https://repo1.maven.org/maven2/org/robolectric/android-all/4.2.2_r1.2-robolectric-r1/android-all-4.2.2_r1.2-robolectric-r1.jar \
        || { rm -f "$A17"; echo "Could not download the Android 4.2 classes for the API check: nothing released."; exit 1; }
fi
python3 android/tools/api-check.py "$A17" android/build/obj || { echo "Calls missing on Android 4.2: nothing released."; exit 1; }
VN=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' android/AndroidManifest.xml)
VC=$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' android/AndroidManifest.xml)

# keep only the newest KEEP release APKs in the tree. Older versions stay reachable through git
# history; the tablet updates via commit-id links, which keep working.
KEEP=10
ls android/releases/yamaremo-kiosk-*.apk | sed 's/.*yamaremo-kiosk-\(.*\)\.apk/\1/' | sort -t. -k1,1n -k2,2n -k3,3n \
    | head -n -$KEEP | while read v; do git rm -q --cached "android/releases/yamaremo-kiosk-$v.apk" 2>/dev/null; rm -f "android/releases/yamaremo-kiosk-$v.apk"; done

git add -A android
git reset -q android/version.json            # announce only after the APK commit exists
git commit -q -m "$MSG

$TRAILER"
SHA=$(git rev-parse HEAD)
printf '{"versionCode": %s, "versionName": "%s", "apk": "https://cdn.jsdelivr.net/gh/umilan/yama-remo@%s/android/releases/yamaremo-kiosk-%s.apk"}\n' \
    "$VC" "$VN" "$SHA" "$VN" > android/version.json
git add android/version.json
git commit -q -m "Announce Android $VN

$TRAILER"
git push -q origin main
cat android/version.json
