#!/bin/bash
# Baut die APK nur mit Ubuntu-Paketen (24.04):
#   sudo apt install openjdk-21-jdk-headless aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
# Aufruf: KEYSTORE=/pfad/schluessel.jks KEYSTORE_PASS=... ./build.sh [muenchen]
# Ohne Zusatz entsteht "Bahn mit D-Ticket", mit "muenchen" die zweite App "München mit D-Ticket". Beide lassen sich nebeneinander installieren.
set -euo pipefail
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
: "${KEYSTORE:?KEYSTORE fehlt}" "${KEYSTORE_PASS:?KEYSTORE_PASS fehlt}"
export KEYSTORE_PASS
OUT=release/BahnMitDTicket.apk; FLAVOR=()
if [ "${1:-}" = muenchen ]; then
  OUT=release/MuenchenMitDTicket.apk
  FLAVOR=(-S muenchen/res --auto-add-overlay --rename-manifest-package de.dticket.muenchen --version-code 1 --version-name 1.0 --replace-version)
fi
rm -rf build && mkdir -p build/gen build/classes release
aapt package -f -m -J build/gen -M AndroidManifest.xml "${FLAVOR[@]}" -S res -A assets -I "$JAR" -F build/raw.apk
javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR" -d build/classes $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
(cd build && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 build/raw.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --min-sdk-version 26 --out "$OUT" build/aligned.apk
rm -f release/*.idsig
apksigner verify --verbose --min-sdk-version 26 "$OUT"
