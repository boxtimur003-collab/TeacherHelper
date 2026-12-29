#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# != 3 ]]; then echo 'Usage: test-morphology-host.sh dict.whl pymorphy3.whl dawg.whl (absolute paths)'; exit 2; fi
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
D=app/src/main/java/ru/teacher/helper
mkdir -p "$TMP/assets" "$TMP/home" "$TMP/home-missing" "$TMP/home-corrupt"
for f in words stress morph freq; do gzip -dc "app/src/main/assets/$f.txt.gz" > "$TMP/assets/$f.txt"; done
python3 tools/prepare-morphology-dictionary.py "$1" "$TMP/reproduced.morph"
cmp "$TMP/reproduced.morph" app/src/main/assets/morphology-v1.morph
python3 tests/morphology-host/reference-fixture.py "$1" "$2" "$3" app/src/main/assets/words.txt.gz "$TMP/reference.tsv"
KOTLINC=${KOTLINC:-kotlinc}
FILES=("$D/Dict.kt" "$D/Morphology.kt" "$D/Suggester.kt" "$D/NativeCore.kt" "$D/ReferenceLookup.kt" tests/host/AndroidContextStub.kt tests/morphology-host/MorphologyHost.kt)
if [[ -n ${KOTLIN_HOST_CLASSPATH:-} ]]; then
    "$KOTLINC" -no-stdlib -no-reflect -classpath "$KOTLIN_HOST_CLASSPATH" -jvm-target 17 -d "$TMP/classes" "${FILES[@]}"
    CP="$TMP/classes:$KOTLIN_HOST_CLASSPATH"
else
    "$KOTLINC" -jvm-target 17 -include-runtime -d "$TMP/test.jar" "${FILES[@]}"
    CP="$TMP/test.jar"
fi
java -cp "$CP" ru.teacher.helper.MorphologyHostKt "$TMP/assets" "$TMP/home-missing" "$TMP/fallback"
cp "$TMP/reproduced.morph" "$TMP/assets/morphology-v1.morph"
java -cp "$CP" ru.teacher.helper.MorphologyHostKt "$TMP/assets" "$TMP/home" "$TMP/reference.tsv"
python3 - "$TMP/assets/morphology-v1.morph" <<'PY'
import sys
with open(sys.argv[1],'r+b') as f:
    f.seek(100); b=f.read(1); f.seek(100); f.write(bytes([b[0]^1]))
PY
java -cp "$CP" ru.teacher.helper.MorphologyHostKt "$TMP/assets" "$TMP/home-corrupt" "$TMP/fallback"
