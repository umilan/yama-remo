#!/bin/sh
# Renders every screen of the app to android/screenshots/*.png (1024x600, settings pages at full length).
# Real app code and layout, drawn by the Android 14 framework under Robolectric, talking to a fake
# speaker (fake/speaker.py on 127.0.0.1:80, so it needs root). Needs Gradle, Python 3 and Maven Central.
set -e
cd "$(dirname "$0")"
(cd ../.. && ./build-apk.sh >/dev/null)            # resources (build/unsigned.apk) + R.java
J=$HOME/.m2/repository/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7
F=android-all-instrumented-14-robolectric-10818077-i7
if [ ! -f "$J/$F.jar" ]; then                       # Robolectric's own download is flaky behind proxies
    mkdir -p "$J"
    curl -sfL --retry 6 --retry-delay 30 -o "$J/$F.jar" "https://repo1.maven.org/maven2/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7/$F.jar"
    curl -sfL --retry 6 -o "$J/$F.pom" "https://repo1.maven.org/maven2/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7/$F.pom"
fi
echo '{}' > fake/state.json
python3 fake/speaker.py & SPK=$!
trap 'kill $SPK 2>/dev/null' EXIT
rm -f ../../screenshots/*.png
${GRADLE:-gradle} test --no-daemon -q
ls ../../screenshots
