#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
src=app/src/main/java/ru/teacher/helper
mkdir -p "$work/classes"
if command -v javac >/dev/null; then
  javaCompiler=(javac)
else
  javaCompiler=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
"${javaCompiler[@]}" -d "$work/classes" "$src/TeacherLoginDiagnostics.java" tests/account/TeacherLoginDiagnosticsTest.java
java -cp "$work/classes" ru.teacher.helper.TeacherLoginDiagnosticsTest
compiler="${KOTLINC:-kotlinc}"
args=()
if [[ -n "${KOTLIN_HOST_CLASSPATH:-}" ]]; then args+=(-no-stdlib -no-reflect); fi
cp="$work/classes${KOTLIN_HOST_CLASSPATH:+:$KOTLIN_HOST_CLASSPATH}"
"$compiler" "${args[@]}" -classpath "$cp" "$src/TeacherAccountReadiness.kt" tests/account/TeacherAccountReadinessHost.kt -d "$work/account.jar"
if [[ -z "${KOTLIN_HOST_CLASSPATH:-}" ]]; then
  kotlin -classpath "$work/classes:$work/account.jar" ru.teacher.helper.TeacherAccountReadinessHostKt
else
  java -cp "$cp:$work/account.jar" ru.teacher.helper.TeacherAccountReadinessHostKt
fi
python3 - <<'PY'
from pathlib import Path
src = Path('app/src/main/java/ru/teacher/helper')
account = (src / 'TeacherAccount.kt').read_text()
cloud = (src / 'CloudAssignments.kt').read_text()
gradle = Path('app/build.gradle.kts').read_text()
assert 'fun auth(): FirebaseAuth? = readiness.auth()' in account
assert 'fun cloudReady(): Boolean = readiness.cloudReady()' in account
assert 'if (!BuildConfig.AUTH_ENABLED) { initialized = true; return }' in account
assert 'setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())' in account
assert 'TeacherAccount.cloudReady() &&' in cloud
assert 'check(TeacherAccount.cloudReady())' in cloud
assert 'private fun user():com.google.firebase.auth.FirebaseUser {\n        requirePrivateCache()' in cloud
assert 'private fun db():com.google.firebase.firestore.CollectionReference {\n        requirePrivateCache()' in cloud
assert cloud.count('FirebaseFirestore.getInstance()') == 1
assert 'buildConfigField("boolean", "AUTH_ENABLED", (!qa).toString())' in gradle
assert 'applicationIdSuffix = ".qa"' in gradle
# Compose uses exactly the tested snapshot for listener and both account actions;
# keyed state and DisposableEffect dispose stale listener on replacement.
assert 'var account by remember { mutableStateOf(TeacherAccount.accountUiState()) }' in account
assert 'val auth = account.auth' in account
assert 'val user = accountUser(auth)' in account
assert 'var user by remember(auth)' in account and 'DisposableEffect(auth)' in account
assert 'onDispose { auth?.removeAuthStateListener(listener) }' in account
assert 'TeacherAccount.signIn(context, auth)' in account and 'TeacherAccount.signOut(context, active)' in account
assert 'if (account.canRetry)' in account and 'account=TeacherAccount.accountUiState()' in account
assert 'fun accountUiState() = readiness.uiState()' in account

print('Production bindings, memory-only Firestore and QA separation guards: PASS (static source checks)')
PY
