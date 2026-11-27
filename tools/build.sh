#!/usr/bin/env bash
# Build the APK with the Android SDK tools directly, as tools/build.ps1 does on Windows:
# aapt2 -> javac -> d8 -> zipalign -> apksigner. Used by the GitHub release workflow too.
#
#   tools/build.sh [versionCode] [versionName]
#
# Needs ANDROID_HOME (build-tools and a platform installed) and a JDK 11+.
# Signing: KEYSTORE (path), KEYSTORE_PASS, KEY_ALIAS, KEY_PASS from the environment; without them a
# local keystore (launcher/app.keystore) is made once. Keep that file: every update must be signed
# with the same key, or Android refuses to install it over the old one.
set -euo pipefail
VERSION_CODE="${1:-1}"
VERSION_NAME="${2:-1.0}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROJ="$ROOT/launcher"
SRC="$PROJ/src/main"
OUT="$PROJ/build"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
# BUILD_TOOLS / ANDROID_PLATFORM pick exact versions (36.0.0, android-36); otherwise the newest installed
if [ -n "${BUILD_TOOLS:-}" ]; then BT="$SDK/build-tools/$BUILD_TOOLS"; else BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"; fi
if [ -n "${ANDROID_PLATFORM:-}" ]; then JAR="$SDK/platforms/$ANDROID_PLATFORM/android.jar"
else JAR="$(ls -d "$SDK"/platforms/android-[0-9]* | sort -V | tail -1)/android.jar"; fi
[ -f "$JAR" ] || { echo "No android.jar at $JAR"; exit 1; }
PKG="$(sed -n 's/.*package="\([^"]*\)".*/\1/p' "$SRC/AndroidManifest.xml" | head -1)"
NAME="$(sed -n 's/.*NAME = "\([^"]*\)".*/\1/p' "$(find "$SRC/java" -name Brand.java)" | head -1 | tr -d ' ')"
APK="$PROJ/$NAME.apk"
echo "== $NAME $VERSION_NAME ($VERSION_CODE), $PKG, build-tools $(basename "$BT"), $(basename "$(dirname "$JAR")")"

rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/libres"
# the libraries (the player, ExoPlayer): fetched once into launcher/libs by tools/deps.py
LIBS="$PROJ/libs"
if [ -z "$(ls "$LIBS"/*.jar 2>/dev/null)" ]; then python3 "$ROOT/tools/deps.py"; fi
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"
# the libraries' own resources, built in with the app's, and an R class made for each of them
LIBRES=()
for d in "$LIBS"/res/*/res; do
    [ -d "$d" ] || continue
    n="$(basename "$(dirname "$d")")"
    "$BT/aapt2" compile --dir "$d" -o "$OUT/libres/$n.zip"
    LIBRES+=("$OUT/libres/$n.zip")
done
EXTRA="$(cat "$LIBS/packages.txt" 2>/dev/null || true)"
EXTRA_ARGS=()
[ -n "$EXTRA" ] && EXTRA_ARGS=(--extra-packages "$EXTRA")
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest "$SRC/AndroidManifest.xml" \
    --java "$OUT/gen" --min-sdk-version 22 --target-sdk-version 28 \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --auto-add-overlay "${EXTRA_ARGS[@]}" \
    -A "$SRC/assets" -0 jpg -0 jpeg -0 webp -0 png -0 gif -0 webm -0 mp4 "${LIBRES[@]}" "$OUT/res.zip"

# the TMDB key for Watch, from AURA_TMDB_KEY or tmdb.key beside the README (never committed)
TMDB="${AURA_TMDB_KEY:-}"
[ -z "$TMDB" ] && [ -f "$ROOT/tmdb.key" ] && TMDB="$(head -1 "$ROOT/tmdb.key" | tr -d '[:space:]')"
[[ "$TMDB" =~ ^[A-Za-z0-9._-]*$ ]] || { echo "The TMDB key has characters a key never has"; exit 1; }
PKG_DIR="$OUT/gen/$(echo "$PKG" | tr . /)"
mkdir -p "$PKG_DIR"
printf 'package %s;\n\n/** Made by tools/build.sh at build time; never committed. */\nfinal class Keys {\n    static final String TMDB = "%s";\n\n    private Keys() { }\n}\n' "$PKG" "$TMDB" > "$PKG_DIR/Keys.java"

LIBCP="$(ls "$LIBS"/*.jar | tr '\n' ':')"
find "$SRC/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 \
    -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -classpath "$JAR:$LIBCP" -d "$OUT/classes" @"$OUT/sources.txt"
(cd "$OUT/classes" && jar --create --file "$OUT/classes.jar" .)
# the app and its libraries in one go; past 64K methods d8 writes classes2.dex and on (Android 5 reads them all)
"$BT/d8" --release --min-api 22 --lib "$JAR" --output "$OUT/dex" "$OUT/classes.jar" "$LIBS"/*.jar
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes*.dex)
"$BT/zipalign" -p -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS="${KEYSTORE:-$PROJ/app.keystore}"
KS_PASS="${KEYSTORE_PASS:-changeit}"
ALIAS="${KEY_ALIAS:-app}"
K_PASS="${KEY_PASS:-$KS_PASS}"
if [ ! -f "$KS" ]; then
    echo "== new keystore $KS (keep it: updates must be signed with it)"
    keytool -genkeypair -keystore "$KS" -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$KS_PASS" -keypass "$K_PASS" -dname "CN=$NAME"
fi
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$ALIAS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$K_PASS" \
    --out "$APK" "$OUT/aligned.apk"
echo "Built $APK ($(du -k "$APK" | cut -f1) KB)"

# what was built, checked: signed, and the player and its parts inside it
"$BT/apksigner" verify "$APK"
unzip -l "$APK" | grep -E ' classes[0-9]*\.dex$'
CLASSES="$OUT/dexclasses.txt"
: > "$CLASSES"
for d in "$OUT"/dex/classes*.dex; do "$BT/dexdump" "$d" 2>/dev/null | sed -n "s/^  Class descriptor  : 'L\(.*\);'/\1/p" >> "$CLASSES"; done
for c in "$(echo "$PKG" | tr . /)/PlayVideo" androidx/media3/exoplayer/ExoPlayerImpl androidx/media3/exoplayer/hls/HlsMediaSource \
    androidx/media3/extractor/ts/TsExtractor androidx/media3/exoplayer/R androidx/core/R com/google/common/collect/ImmutableList; do
    grep -qx "$c" "$CLASSES" || { echo "Missing from the APK: $c"; exit 1; }
done
echo "Checked: $(wc -l < "$CLASSES") classes, the player and its parts present"
