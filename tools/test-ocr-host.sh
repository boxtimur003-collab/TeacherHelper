#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
compiler="${KOTLINC:-kotlinc}"
src=app/src/main/java/ru/teacher/helper
args=()
if [[ -n "${KOTLIN_HOST_CLASSPATH:-}" ]]; then args+=(-no-stdlib -no-reflect -classpath "$KOTLIN_HOST_CLASSPATH"); fi
"$compiler" "${args[@]}" "$src/OcrSelection.kt" "$src/OcrSkew.kt" "$src/OcrPageOutline.kt" "$src/OcrFix.kt" tests/reference/OcrSelectionHost.kt -d "$work/ocr.jar"
cp="${KOTLIN_HOST_CLASSPATH:+$KOTLIN_HOST_CLASSPATH:}$work/ocr.jar"
if [[ -z "${KOTLIN_HOST_CLASSPATH:-}" ]]; then
  command -v kotlin >/dev/null
  runner=(kotlin -classpath "$work/ocr.jar" ru.teacher.helper.OcrSelectionHostKt)
else
  runner=(java -cp "$cp" ru.teacher.helper.OcrSelectionHostKt)
fi
"${runner[@]}"
python3 tools/test-ocr-model.py --work "$work" --model app/src/main/assets/tessdata -- "${runner[@]}"

python3 tools/test-ocr-lighting.py --work "$work" --model app/src/main/assets/tessdata -- "${runner[@]}"

python3 tools/test-ocr-skew.py --work "$work" --model app/src/main/assets/tessdata -- "${runner[@]}"

python3 tools/test-ocr-perspective.py --work "$work" --model app/src/main/assets/tessdata -- "${runner[@]}"
