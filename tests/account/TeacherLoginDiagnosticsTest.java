package ru.teacher.helper;
import java.util.HashSet;
import java.util.Set;
import static ru.teacher.helper.TeacherLoginDiagnostics.Issue;
public final class TeacherLoginDiagnosticsTest {
    static void same(String code, Issue expected) {
        if (TeacherLoginDiagnostics.firebase(code) != expected) throw new AssertionError("wrong diagnosis");
    }
    public static void main(String[] args) {
        same("ERROR_OPERATION_NOT_ALLOWED", Issue.PROVIDER_DISABLED);
        same("ERROR_INVALID_CREDENTIAL", Issue.CREDENTIAL_REJECTED);
        same("ERROR_INVALID_IDP_RESPONSE", Issue.CREDENTIAL_REJECTED);
        same("ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL", Issue.ACCOUNT_CONFLICT);
        same("ERROR_CREDENTIAL_ALREADY_IN_USE", Issue.ACCOUNT_CONFLICT);
        same("ERROR_TOO_MANY_REQUESTS", Issue.RATE_LIMIT);
        same(null, Issue.FIREBASE_OTHER);
        same("synthetic-email@example.invalid token=secret-placeholder", Issue.FIREBASE_OTHER);
        Set<String> seen = new HashSet<>();
        for (Issue issue : Issue.values()) {
            if (issue.userMessage().isBlank() || !seen.add(issue.userMessage())) throw new AssertionError("empty or duplicate diagnostic");
            if (issue.userMessage().contains("secret-placeholder") || issue.userMessage().contains("@example.invalid")) throw new AssertionError("raw value");
        }
        System.out.println("8 mappings + " + Issue.values().length + " fixed safe messages PASS");
    }
}
