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
    // A transient first failure must keep the button and listener consistently
    // unavailable, then recover with a single explicit retry and the same identity.
    var calls=0
    val recovered=Any()
    val transient=TeacherAccountReadiness(true,{ calls++; if(calls==1)null else recovered },{true})
    val first=transient.uiState()
    check(calls==1 && first.auth==null && !first.canSignIn && first.canRetry && first.issue==Issue.AUTH_UNAVAILABLE)
    val retry=transient.uiState()
    check(calls==2 && retry.auth===recovered && retry.canSignIn && !retry.canRetry && retry.issue==null)
    val permanent=TeacherAccountReadiness<Any>(true,{null},{true})
    repeat(2){ val state=permanent.uiState();check(!state.canSignIn && state.auth==null && state.canRetry && state.issue==Issue.AUTH_UNAVAILABLE) }
    var qaCalls=0
    val qa=TeacherAccountReadiness(false,{qaCalls++; recovered},{qaCalls++;true})
    val disabled=qa.uiState();check(qaCalls==0 && !disabled.canSignIn && !disabled.canRetry && disabled.issue==Issue.RELEASE_REQUIRED)
    val cacheUnavailable=TeacherAccountReadiness(true,{recovered},{false}).uiState()
    check(cacheUnavailable.auth===recovered && cacheUnavailable.canSignIn && !cacheUnavailable.canRetry && cacheUnavailable.issue==Issue.CLOUD_UNAVAILABLE)
    println("UI SNAPSHOT PASS: transient null -> one explicit retry, steady identity for listener and button, fail-closed persistent failure and QA zero calls, cache-independent account")
    println("$tested combinations, mutable cache readiness, QA zero calls: PASS")
}
