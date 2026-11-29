package com.repoaudit.api.ai.remediation;

import com.repoaudit.api.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertThrows;

class RemediationRateLimiterTest {
    @Test
    void rejectsRequestsOverConfiguredWindowLimit() {
        RemediationRateLimiter limiter = new RemediationRateLimiter(
                2,
                60,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)
        );

        limiter.check("client");
        limiter.check("client");

        assertThrows(RateLimitExceededException.class, () -> limiter.check("client"));
    }
}

