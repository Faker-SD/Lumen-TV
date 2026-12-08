#!/bin/bash
# Compile-check the TV launcher's Java without Gradle (no aapt2: R.java is a stand-in built from res/).
# Needs: javac (JDK 17), an Android platform android.jar (API 34-36) in $ANDROID_JAR.
#   ANDROID_JAR=/path/to/android.jar bash tools/dev/check.sh
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
ROOT="$REPO/launcher/src/main"
OUT="${OUT:-/tmp/lumen-check}"
JAR="${ANDROID_JAR:?set ANDROID_JAR to an Android platform android.jar}"
rm -rf "$OUT" && mkdir -p "$OUT/gen/app/lumen/tv" "$OUT/classes"
python3 -I "$HERE/gen_r.py" "$ROOT/res" "$OUT/gen/app/lumen/tv/R.java"
printf 'package app.lumen.tv;\nfinal class Keys {\n    static final String TMDB = "";\n    private Keys() { }\n}\n' > "$OUT/gen/app/lumen/tv/Keys.java"
find "$ROOT/java" "$OUT/gen" -name '*.java' > "$OUT/files.txt"
javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR:$HERE/stubcls" -classpath "$JAR:$HERE/m3stub/cls" -d "$OUT/classes" @"$OUT/files.txt" 2>&1 | grep -v "^Picked up" | grep -v "warning: \[options\]" | head -80
echo "classes: $(find "$OUT/classes" -name '*.class' | wc -l)"
