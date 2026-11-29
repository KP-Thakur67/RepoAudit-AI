package com.repoaudit.api.dto.remediation;

import jakarta.validation.constraints.NotNull;

public record RemediationRequest(@NotNull Boolean regenerate) {
    public boolean shouldRegenerate() {
        return Boolean.TRUE.equals(regenerate);
    }
}

