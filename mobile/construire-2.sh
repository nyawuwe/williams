#!/bin/bash
# Construit Faucon 2.x : le cœur Go (gomobile bind, coeur/) et l'interface Java (android/), sans Gradle.
#   bash construire-2.sh <code de version> <nom de version>          APK livrée : arm64-v8a, signée par cle/
#        sans cle/ (jamais dans le dépôt), le script s'arrête à la signature : build-2/livree/aligne.apk, non signée
#   bash construire-2.sh <code> <nom> essai                          APK d'essai pour l'émulateur : x86_64,
#        débogable, signée d'une clé jetable ; ne s'installe jamais sur le téléphone (clé différente).
#        CLE_ESSAI=<dossier> pour prendre la clé jetable ailleurs que dans build-2/cle-jetable.
#   bash construire-2.sh <code> <nom> nonsignee                      APK livrable non signée : arm64-v8a, s'arrête
#        à build-2/nonsignee/aligne.apk ; la clé de l'auteur (cle/) n'est jamais lue
set -euo pipefail
ICI="$(cd "$(dirname "$0")" && pwd -W)"
CODE="${1:?code de version, par exemple 2}"
NOM="${2:?nom de version, par exemple 2.0}"
ESSAI="${3:-}"
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"
BT="$SDK/build-tools/36.1.0"
JAR="$SDK/platforms/android-36/android.jar"
AN="$ICI/android"
AAR="$ICI/build-coeur/faucon-coeur.aar"
B="$ICI/build-2/${ESSAI:-livree}"
rm -rf "$B"; mkdir -p "$B/gen" "$B/classes" "$B/dex" "$B/aar" "$B/natif/lib"

# 1. cœur Go : refait si une source est plus récente que l'archive
if [ ! -f "$AAR" ] || [ -n "$(find "$ICI/coeur" \( -name '*.go' -o -name 'go.mod' -o -name 'go.sum' \) -newer "$AAR")" ]; then
  mkdir -p "$(dirname "$AAR")"
  (cd "$ICI/coeur" && go test -count=1 ./... >/dev/null && \
    ANDROID_HOME="$SDK" ANDROID_NDK_HOME="$SDK/ndk/27.0.12077973" PATH="$(cygpath -u "$USERPROFILE")/go/bin:$PATH" \
    gomobile bind -target=android/arm64,android/amd64 -androidapi 26 -javapkg=pc.faucon -trimpath -ldflags="-s -w" -o "$AAR" .)
  echo "cœur refait : $AAR"
fi
unzip -q -o "$AAR" -d "$B/aar"

# 2. manifeste, ressources et interface Williams embarquée
rm -rf "$AN/assets/williams"; mkdir -p "$AN/assets/williams"
cp "$ICI"/../index.html "$ICI"/../*.js "$AN/assets/williams/"   # l'interface web de la racine du dépôt ; la page de renvoi n'y entre pas
if [ "$ESSAI" = essai ]; then
  ABI=x86_64; DEBUG=--debug-mode      # android:debuggable="true", posé par aapt2
else
  ABI=arm64-v8a; DEBUG=
fi
"$BT/aapt2" compile --dir "$AN/res" -o "$B/res.zip"
"$BT/aapt2" link -o "$B/base.apk" -I "$JAR" --manifest "$AN/AndroidManifest.xml" $DEBUG \
  --min-sdk-version 26 --target-sdk-version 36 --version-code "$CODE" --version-name "$NOM" \
  --java "$B/gen" "$B/res.zip"
# Sous Windows, aapt2 -A écrit des barres obliques inverses dans les noms d'assets. aapt add les normalise.
(cd "$AN" && "$BT/aapt" add "$B/base.apk" assets/williams/*.html assets/williams/*.js >/dev/null)

# 3. Java : interface + classes générées par gomobile (le bouchon n'entre jamais ici)
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR;$BT/core-lambda-stubs.jar" -Xlint:-options -nowarn \
  -cp "$B/aar/classes.jar" -d "$B/classes" $(find "$AN/src" "$B/gen" -name '*.java')
jar cf "$B/app.jar" -C "$B/classes" .
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$JAR" --output "$B/dex" \
  "$B/app.jar" "$B/aar/classes.jar"
(cd "$B/dex" && "$BT/aapt" add "$B/base.apk" classes.dex >/dev/null)

# 4. bibliothèque native du cœur, pour la seule architecture visée
mkdir -p "$B/natif/lib/$ABI"
cp "$B/aar/jni/$ABI/libgojni.so" "$B/natif/lib/$ABI/"
(cd "$B/natif" && "$BT/aapt" add "$B/base.apk" "lib/$ABI/libgojni.so" >/dev/null)
"$BT/zipalign" -f -p 4 "$B/base.apk" "$B/aligne.apk"
if [ "$ESSAI" = nonsignee ]; then
  echo "alignée, non signée : $B/aligne.apk ($(stat -c %s "$B/aligne.apk") octets)"
  exit 0
fi

# 5. signature
if [ "$ESSAI" = essai ]; then
  CLE="${CLE_ESSAI:-$ICI/build-2/cle-jetable}"; mkdir -p "$CLE"   # gardée d'une construction d'essai à l'autre
  [ -f "$CLE/essai.jks" ] || keytool -genkeypair -keystore "$CLE/essai.jks" -storetype PKCS12 -alias essai -keyalg RSA \
    -keysize 2048 -validity 30 -dname "CN=Faucon essai" -storepass essai-jetable >/dev/null 2>&1
  SORTIE="$ICI/build-2/Williams-$NOM-essai.apk"
  java -jar "$BT/lib/apksigner.jar" sign --ks "$CLE/essai.jks" --ks-key-alias essai --ks-pass pass:essai-jetable \
    --out "$SORTIE" "$B/aligne.apk"
else
  CLE="$ICI/cle"
  [ -f "$CLE/faucon.jks" ] || { echo "clé de signature absente : $CLE/faucon.jks ; APK non signée : $B/aligne.apk" >&2; exit 1; }
  SORTIE="$ICI/Williams-$NOM.apk"
  java -jar "$BT/lib/apksigner.jar" sign --ks "$CLE/faucon.jks" --ks-key-alias faucon \
    --ks-pass "file:$CLE/mdp.txt" --out "$SORTIE" "$B/aligne.apk"
fi
rm -f "$SORTIE.idsig"
echo "construite : $SORTIE ($(stat -c %s "$SORTIE") octets)"
