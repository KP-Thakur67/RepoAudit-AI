package com.repoaudit.api.ai.remediation;

import java.util.regex.Pattern;

final class SensitiveTextSanitizer {
    private static final Pattern PRIVATE_KEY = Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----");
    private static final Pattern ASSIGNED_SECRET = Pattern.compile("(?i)(api[_-]?key|access[_-]?token|token|password|secret|authorization)\\s*[:=]\\s*[^\\s,;]+");
    private static final Pattern GITHUB_TOKEN = Pattern.compile("\\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,})\\b");
    private static final Pattern GOOGLE_KEY = Pattern.compile("\\bAIza[0-9A-Za-z_-]{30,}\\b");
    private static final Pattern AWS_KEY = Pattern.compile("\\bAKIA[0-9A-Z]{16}\\b");

    private SensitiveTextSanitizer() {
    }

    static String sanitize(String value, int maximumLength) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String safe = PRIVATE_KEY.matcher(value).replaceAll("[REDACTED PRIVATE KEY]");
        safe = ASSIGNED_SECRET.matcher(safe).replaceAll("$1=[REDACTED]");
        safe = GITHUB_TOKEN.matcher(safe).replaceAll("[REDACTED TOKEN]");
        safe = GOOGLE_KEY.matcher(safe).replaceAll("[REDACTED API KEY]");
        safe = AWS_KEY.matcher(safe).replaceAll("[REDACTED ACCESS KEY]");
        return safe.length() <= maximumLength ? safe : safe.substring(0, maximumLength);
    }
}
