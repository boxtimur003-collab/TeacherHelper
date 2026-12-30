#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
KOTLINC="${KOTLINC:-kotlinc}"
D=app/src/main/java/ru/teacher/helper
TEMP="$(mktemp -d)"
trap 'rm -rf "$TEMP"' EXIT
SRC=("$D/TrainingBank.kt" "$D/ExamBank.kt" "$D/StudyCorpus.kt" "$D/ExamSnapshot.kt" "$D"/Exam*Corpus.kt "$D/LanguageReference.kt" "$D/ExamTheory.kt" "$D/ExamTheoryDetails.kt" "$D/AiEssay.kt" "$D/AiPracticeDraft.kt")
# Normal kotlinc uses the bundled runtime. An explicitly supplied host-only
# classpath also supports the same pinned embeddable compiler without an SDK.
if [[ -n "${KOTLIN_HOST_CLASSPATH:-}" ]]; then
  "$KOTLINC" -no-stdlib -no-reflect -classpath "$KOTLIN_HOST_CLASSPATH" "${SRC[@]}" tests/exams/ExamBankHost.kt tests/exams/AfterCStudyHost.kt tests/exams/Oge4ExtendedHost.kt tests/exams/EgeMainExtendedHost.kt tests/exams/EgeMainSupplementHost.kt tests/exams/EgeMainFurtherHost.kt tests/exams/EgeMainTextHost.kt tests/exams/EgeIntroTextHost.kt tests/exams/EgeIntroTextEditorialHost.kt tests/exams/EgeIntroExtendedHost.kt tests/exams/EgeIntroSupplementHost.kt tests/exams/EgeIntroFurtherHost.kt tests/exams/OgeEditorialReviewHost.kt tests/exams/OgeLinkedTextHost.kt tests/exams/OgeLinkedExtendedHost.kt tests/exams/OgeLinkedV4Host.kt tests/exams/OgeLinkedV5Host.kt tests/exams/Ege21ExtendedHost.kt tests/exams/Ege21EditorialReviewHost.kt tests/exams/Ege21MatchingHost.kt tests/exams/LegacyEge21ColonHost.kt tests/reference/ExamTheoryHost.kt tests/ai-practice/AiPracticeDraftSmoke.kt tests/ai-practice/AiPracticeRoutingHost.kt tools/GenerateExamSnapshot.kt -d "$TEMP/exams.jar"
  RUN_CP="$TEMP/exams.jar:$KOTLIN_HOST_CLASSPATH"
else
  "$KOTLINC" "${SRC[@]}" tests/exams/ExamBankHost.kt tests/exams/AfterCStudyHost.kt tests/exams/Oge4ExtendedHost.kt tests/exams/EgeMainExtendedHost.kt tests/exams/EgeMainSupplementHost.kt tests/exams/EgeMainFurtherHost.kt tests/exams/EgeMainTextHost.kt tests/exams/EgeIntroTextHost.kt tests/exams/EgeIntroTextEditorialHost.kt tests/exams/EgeIntroExtendedHost.kt tests/exams/EgeIntroSupplementHost.kt tests/exams/EgeIntroFurtherHost.kt tests/exams/OgeEditorialReviewHost.kt tests/exams/OgeLinkedTextHost.kt tests/exams/OgeLinkedExtendedHost.kt tests/exams/OgeLinkedV4Host.kt tests/exams/OgeLinkedV5Host.kt tests/exams/Ege21ExtendedHost.kt tests/exams/Ege21EditorialReviewHost.kt tests/exams/Ege21MatchingHost.kt tests/exams/LegacyEge21ColonHost.kt tests/reference/ExamTheoryHost.kt tests/ai-practice/AiPracticeDraftSmoke.kt tests/ai-practice/AiPracticeRoutingHost.kt tools/GenerateExamSnapshot.kt -include-runtime -d "$TEMP/exams.jar"
  RUN_CP="$TEMP/exams.jar"
fi
java -cp "$RUN_CP" ru.teacher.helper.ExamBankHostKt
java -cp "$RUN_CP" ru.teacher.helper.AfterCStudyHostKt
java -cp "$RUN_CP" ru.teacher.helper.Oge4ExtendedHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeMainExtendedHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeMainSupplementHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeMainFurtherHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeMainTextHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroTextHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroTextEditorialHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroExtendedHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroSupplementHostKt
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroFurtherHostKt
java -cp "$RUN_CP" ru.teacher.helper.OgeEditorialReviewHostKt
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedTextHostKt
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedExtendedHostKt
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedV4HostKt
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedV5HostKt
java -cp "$RUN_CP" ru.teacher.helper.Ege21ExtendedHostKt
java -cp "$RUN_CP" ru.teacher.helper.Ege21EditorialReviewHostKt
java -cp "$RUN_CP" ru.teacher.helper.Ege21MatchingHostKt
java -cp "$RUN_CP" ru.teacher.helper.LegacyEge21ColonHostKt
java -cp "$RUN_CP" ru.teacher.helper.ExamTheoryHostKt
java -cp "$RUN_CP" ru.teacher.helper.AiPracticeDraftSmokeKt
java -cp "$RUN_CP" ru.teacher.helper.AiPracticeRoutingHostKt
java -cp "$RUN_CP" ru.teacher.helper.GenerateExamSnapshotKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.ExamBankHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeMainExtendedHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeMainSupplementHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeMainFurtherHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeMainTextHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroTextHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroTextEditorialHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroExtendedHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroSupplementHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.EgeIntroFurtherHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.OgeEditorialReviewHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.Ege21EditorialReviewHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedTextHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedExtendedHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedV4HostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.OgeLinkedV5HostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.AiPracticeRoutingHostKt "$TEMP/exam-bank-v1.snapshot"
java -cp "$RUN_CP" ru.teacher.helper.ExamTheoryHostKt "$TEMP/exam-bank-v1.snapshot"
if [[ "${1:-}" == "--prepare" ]]; then cp "$TEMP/exam-bank-v1.snapshot" app/src/main/assets/exam-bank-v1.snapshot; fi
if [[ -f app/src/main/assets/exam-bank-v1.snapshot ]]; then
 cmp "$TEMP/exam-bank-v1.snapshot" app/src/main/assets/exam-bank-v1.snapshot || { echo "Prepared snapshot stale; rerun --prepare" >&2; exit 1; }
fi
