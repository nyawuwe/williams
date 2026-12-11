#!/bin/bash
# Vérifie que les sources compilent, sans construire l'APK.
#   bash verifier.sh                  : ressources (aapt2) + toutes les sources de src/
#   bash verifier.sh A.java B.java    : ces fichiers seulement (chemins absolus), sans ressources ni R
set -euo pipefail
ICI="$(cd "$(dirname "$0")" && pwd -W)"
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"
BT="$SDK/build-tools/36.1.0"
JAR="$SDK/platforms/android-36/android.jar"
T="$ICI/build-verif/$$"
rm -rf "$T"; mkdir -p "$T/gen" "$T/classes"
if [ $# -eq 0 ]; then
  "$BT/aapt2" compile --dir "$ICI/res" -o "$T/res.zip"
  "$BT/aapt2" link -o "$T/base.apk" -I "$JAR" --manifest "$ICI/AndroidManifest.xml" \
    --min-sdk-version 26 --target-sdk-version 36 --java "$T/gen" "$T/res.zip"
  SOURCES="$(find "$ICI/src" "$T/gen" -name '*.java')"
else
  SOURCES="$*"
fi
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR;$BT/core-lambda-stubs.jar" -Xlint:-options \
  -Xlint:unchecked -d "$T/classes" $SOURCES $(find "$ICI/bouchon" -name '*.java')
rm -rf "$T"
echo "compilation : ok"
