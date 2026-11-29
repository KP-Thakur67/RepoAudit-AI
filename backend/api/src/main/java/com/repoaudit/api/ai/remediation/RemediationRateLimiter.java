package com.repoaudit.api.ai.remediation;

import com.repoaudit.api.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RemediationRateLimiter {
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int maximumRequests;
    private final long windowSeconds;

    @Autowired
    public RemediationRateLimiter(
            @Value("${repoaudit.ai.rate-limit.requests:5}") int maximumRequests,
            @Value("${repoaudit.ai.rate-limit.window-seconds:60}") long windowSeconds
    ) {
        this(maximumRequests, windowSeconds, Clock.systemUTC());
    }

    RemediationRateLimiter(int maximumRequests, long windowSeconds, Clock clock) {
        this.maximumRequests = maximumRequests;
        this.windowSeconds = windowSeconds;
        this.clock = clock;
    }

    public synchronized void check(String clientKey) {
        Instant now = clock.instant();
        windows.entrySet().removeIf(entry -> entry.getValue().startedAt().plusSeconds(windowSeconds).isBefore(now));
        Window current = windows.get(clientKey);
        if (current == null || current.startedAt().plusSeconds(windowSeconds).isBefore(now)) {
            if (current == null && windows.size() >= 10000) {
                throw new RateLimitExceededException("Remediation service is busy. Try again shortly.");
            }
            windows.put(clientKey, new Window(now, 1));
            return;
        }
        if (current.count() >= maximumRequests) {
            throw new RateLimitExceededException("Remediation request limit reached. Try again shortly.");
        }
        windows.put(clientKey, new Window(current.startedAt(), current.count() + 1));
    }

    private record Window(Instant startedAt, int count) {
    }
}
