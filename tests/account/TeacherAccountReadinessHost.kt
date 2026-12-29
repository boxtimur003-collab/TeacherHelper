package ru.teacher.helper

import ru.teacher.helper.TeacherLoginDiagnostics.Issue

fun main() {
    var tested = 0
    for (enabled in listOf(false, true)) {
        for (authAvailable in listOf(false, true)) {
            for (cacheReady in listOf(false, true)) {
                val identity = Any()
                var authRequests = 0
                var cacheRequests = 0
                val readiness = TeacherAccountReadiness(enabled, {
                    authRequests++
                    identity.takeIf { authAvailable }
                }, {
                    cacheRequests++
                    cacheReady
                })
                val auth = readiness.auth()
                check((auth === identity) == (enabled && authAvailable)) {
                    "Cloud-cache failure must not prevent a production Google account"
                }
                check(readiness.cloudReady() == (enabled && authAvailable && cacheReady)) {
                    "Cloud assignments must fail closed without every prerequisite"
                }
                val issue = when {
                    !enabled -> Issue.RELEASE_REQUIRED
                    !authAvailable -> Issue.AUTH_UNAVAILABLE
                    !cacheReady -> Issue.CLOUD_UNAVAILABLE
                    else -> null
                }
                check(readiness.accountIssue(auth != null) == issue)
                if (!enabled) check(authRequests == 0 && cacheRequests == 0) {
                    "QA must not call FirebaseAuth or the cloud cache"
                }
                tested++
            }
        }
    }
    var cacheReady = false
    val identity = Any()
    val readiness = TeacherAccountReadiness(true, { identity }, { cacheReady })
    check(readiness.auth() === identity && !readiness.cloudReady())
    cacheReady = true
    check(readiness.auth() === identity && readiness.cloudReady())
    println("$tested combinations, mutable cache readiness, QA zero calls: PASS")
}
