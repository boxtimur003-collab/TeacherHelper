package ru.teacher.helper

/** Identity and the private assignment cache have different prerequisites.
 * QA never obtains FirebaseAuth. A failed memory-only cache must disable every
 * cloud-assignment operation, not an otherwise usable Google account. */
internal class TeacherAccountReadiness<T : Any>(
    private val releaseEnabled: Boolean,
    private val loadAuth: () -> T?,
    private val memoryOnly: () -> Boolean
) {
    fun auth(): T? = if (releaseEnabled) loadAuth() else null

    data class UiState<T : Any>(val auth: T?, val issue: TeacherLoginDiagnostics.Issue?) {
        val canSignIn: Boolean get() = auth != null
        val canRetry: Boolean get() = issue == TeacherLoginDiagnostics.Issue.AUTH_UNAVAILABLE
    }

    /** One identity lookup serves both the button and its auth-state listener. */
    fun uiState(): UiState<T> {
        val identity = auth()
        return UiState(identity, accountIssue(identity != null))
    }

    fun cloudReady(): Boolean = releaseEnabled && memoryOnly() && auth() != null

    fun accountIssue(authAvailable: Boolean): TeacherLoginDiagnostics.Issue? = when {
        !releaseEnabled -> TeacherLoginDiagnostics.Issue.RELEASE_REQUIRED
        !authAvailable -> TeacherLoginDiagnostics.Issue.AUTH_UNAVAILABLE
        !memoryOnly() -> TeacherLoginDiagnostics.Issue.CLOUD_UNAVAILABLE
        else -> null
    }
}
