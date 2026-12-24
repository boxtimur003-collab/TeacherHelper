#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
KOTLINC="${KOTLINC:-kotlinc}"
D=app/src/main/java/ru/teacher/helper
TEMP="$(mktemp -d)"
trap 'rm -rf "$TEMP"' EXIT
SRC=("$D/TrainingBank.kt" "$D/ExamBank.kt" "$D/StudyCorpus.kt" "$D/ExamSnapshot.kt" "$D"/Exam*Corpus.kt)
"$KOTLINC" "${SRC[@]}" tests/exams/ExamBankHost.kt tools/GenerateExamSnapshot.kt -include-runtime -d "$TEMP/exams.jar"
java -cp "$TEMP/exams.jar" ru.teacher.helper.ExamBankHostKt
java -cp "$TEMP/exams.jar" ru.teacher.helper.GenerateExamSnapshotKt "$TEMP/exam-bank-v1.snapshot"
if [[ "${1:-}" == "--prepare" ]]; then cp "$TEMP/exam-bank-v1.snapshot" app/src/main/assets/exam-bank-v1.snapshot; fi
if [[ -f app/src/main/assets/exam-bank-v1.snapshot ]]; then
 cmp "$TEMP/exam-bank-v1.snapshot" app/src/main/assets/exam-bank-v1.snapshot || { echo "Prepared snapshot stale; rerun --prepare" >&2; exit 1; }
fi
