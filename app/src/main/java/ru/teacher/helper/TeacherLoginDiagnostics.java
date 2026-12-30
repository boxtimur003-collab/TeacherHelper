package ru.teacher.helper;

public final class TeacherLoginDiagnostics {
    private TeacherLoginDiagnostics() {}
    public enum Issue {
        CLOUD_UNAVAILABLE("Облачные работы временно недоступны. Вход в аккаунт и локальные функции работают независимо. [TH-A01]"),
        AUTH_UNAVAILABLE("Не удалось подготовить сервис аккаунтов. [TH-A02]"),
        RELEASE_REQUIRED("Google-вход доступен только в подписанном релизе."),
        NO_CREDENTIAL("Google не предложил аккаунт. Проверьте Google-аккаунт и настройки входа на устройстве. [TH-G01]"),
        PROVIDER_CONFIG("Не удалось подключить службу входа Google. Проверьте сервисы Google Play; если ошибка повторяется, сообщите код [TH-G02]."),
        UNSUPPORTED("Устройство не поддерживает этот способ Google-входа. [TH-G03]"),
        INTERRUPTED("Выбор аккаунта прерван. Повторите вход. [TH-G04]"),
        GOOGLE_RESPONSE("Google не вернул данные для входа. Повторите попытку. [TH-G05]"),
        GOOGLE_OTHER("Не удалось завершить выбор Google-аккаунта. [TH-G06]"),
        NETWORK("Нет связи с сервисом входа. Проверьте интернет. [TH-F01]"),
        PROVIDER_DISABLED("Google-вход не настроен на сервере приложения. [TH-F02]"),
        CREDENTIAL_REJECTED("Сервис аккаунтов отклонил данные Google-входа. [TH-F03]"),
        ACCOUNT_CONFLICT("Этот адрес связан с другим способом входа. [TH-F04]"),
        UNVERIFIED("Не удалось подтвердить адрес Google. [TH-F05]"),
        RATE_LIMIT("Слишком много попыток. Повторите позже. [TH-F06]"),
        FIREBASE_OTHER("Не удалось завершить вход в TeacherHelper. [TH-F07]"),
        UNEXPECTED("Не удалось выполнить вход. [TH-A03]");
        private final String text;
        Issue(String text) { this.text = text; }
        public String userMessage() { return text; }
    }
    public static Issue firebase(String code) {
        if (code == null) return Issue.FIREBASE_OTHER;
        switch (code) {
            case "ERROR_OPERATION_NOT_ALLOWED": return Issue.PROVIDER_DISABLED;
            case "ERROR_INVALID_CREDENTIAL": case "ERROR_INVALID_IDP_RESPONSE": return Issue.CREDENTIAL_REJECTED;
            case "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL": case "ERROR_CREDENTIAL_ALREADY_IN_USE": return Issue.ACCOUNT_CONFLICT;
            case "ERROR_TOO_MANY_REQUESTS": return Issue.RATE_LIMIT;
            default: return Issue.FIREBASE_OTHER;
        }
    }
}
