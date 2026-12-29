#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# org.json is built into Android. For this host-only test provide the pinned
# Maven Central org.json:json:20240303 JAR (not added to APK dependencies).
: "${JSON_JAR:?Provide the verified org.json:json:20240303 host jar}"
JSON_JAR="$(realpath "$JSON_JAR")"
printf '%s  %s\n' 3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed "$JSON_JAR" | sha256sum -c -
D=app/src/main/java/ru/teacher/helper
TEMP="$(mktemp -d)"
trap 'rm -rf "$TEMP"' EXIT
KOTLINC="${KOTLINC:-kotlinc}"
if [[ -n "${KOTLIN_HOST_CLASSPATH:-}" ]]; then
  CP="$KOTLIN_HOST_CLASSPATH:$JSON_JAR"
  "$KOTLINC" -no-stdlib -no-reflect -classpath "$CP" "$D/Wiktionary.kt" tests/wiktionary/WiktionaryHost.kt -d "$TEMP/tests.jar"
  java -cp "$TEMP/tests.jar:$CP" ru.teacher.helper.WiktionaryHostKt "$@"
else
  "$KOTLINC" -classpath "$JSON_JAR" "$D/Wiktionary.kt" tests/wiktionary/WiktionaryHost.kt -include-runtime -d "$TEMP/tests.jar"
  java -cp "$TEMP/tests.jar:$JSON_JAR" ru.teacher.helper.WiktionaryHostKt "$@"
fi
