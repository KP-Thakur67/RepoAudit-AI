package com.repoaudit.api.ai.remediation;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "repoaudit.ai.gemini")
public record GeminiProperties(
        String apiKey,
        String model,
        String baseUrl,
        Duration connectTimeout,
        Duration responseTimeout
) {
    public GeminiProperties {
        if (connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()
                || responseTimeout == null || responseTimeout.isZero() || responseTimeout.isNegative()
                || connectTimeout.compareTo(Duration.ofMinutes(5)) > 0
                || responseTimeout.compareTo(Duration.ofMinutes(5)) > 0) {
            throw new IllegalArgumentException("Gemini timeouts must be greater than zero and no more than five minutes.");
        }
    }
}
