#!/bin/sh
# Renders every screen of the app to android/screenshots/*.png (1024x600, settings pages at full length).
# Real app code and layout, drawn by the Android 14 framework under Robolectric, talking to a fake
# speaker (fake/speaker.py on 127.0.0.1:80, so it needs root). Needs Gradle, Python 3 and Maven Central.
set -e
cd "$(dirname "$0")"
# resources (build/unsigned.apk) + R.java. build-apk.sh also rewrites version.json and the APKs:
# put back the released ones, or a commit of the screenshots could break the tablet's update.
(cd ../.. && cp version.json build-version.json.keep && ./build-apk.sh >/dev/null \
    && mv build-version.json.keep version.json && git checkout -q -- yamaremo-kiosk.apk releases 2>/dev/null; true)
# Robolectric's own download is flaky behind proxies, and Maven Central often refuses the
# pre-instrumented jar (HTTP 429): use the plain android-all jar, instrumented while running
# (robolectric.usePreinstrumentedJars=false in build.gradle).
J=$HOME/.m2/repository/org/robolectric/android-all/14-robolectric-10818077
F=android-all-14-robolectric-10818077
if [ ! -s "$J/$F.jar" ]; then
    mkdir -p "$J"
    curl -sfL --retry 6 --retry-delay 30 -o "$J/$F.jar" "https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/$F.jar"
    curl -sfL --retry 6 -o "$J/$F.pom" "https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/$F.pom"
fi
echo '{}' > fake/state.json
python3 fake/speaker.py & SPK=$!
trap 'kill $SPK 2>/dev/null' EXIT
rm -f ../../screenshots/*.png
${GRADLE:-gradle} test --no-daemon -q
ls ../../screenshots
